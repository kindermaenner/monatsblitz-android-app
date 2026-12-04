package de.kindermaenner.monatsblitz.infrastructure.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.NewGame
import de.kindermaenner.monatsblitz.domain.model.NewTournament
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.PlayerWithdrawRule
import de.kindermaenner.monatsblitz.domain.usecase.CreateNewGamesUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentRankingsUseCase
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import de.kindermaenner.monatsblitz.infrastructure.api.MonatsblitzApi
import de.kindermaenner.monatsblitz.infrastructure.api.PlayerRemoteDataSource
import de.kindermaenner.monatsblitz.infrastructure.api.dto.BatchResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.FinalizeResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.TournamentDto
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.AppDatabase
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.PlayerEntity
import de.kindermaenner.monatsblitz.util.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.concurrent.Executor

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TournamentLifecycleRoomIntegrationTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var tournamentStorage: TournamentStorage
    private lateinit var api: MonatsblitzApi
    private lateinit var repository: TournamentRepositoryImpl

    private val directExecutor = Executor { command -> command.run() }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        tournamentStorage = mockk(relaxed = true)
        api = mockk(relaxed = true)
        repository = TournamentRepositoryImpl(
            tournamentDao = db.tournamentDao(),
            tournamentPlayerDao = db.tournamentPlayerDao(),
            gameDao = db.gameDao(),
            database = db,
            tournamentStorage = tournamentStorage,
            playerDao = db.playerDao(),
            monatsblitzApi = api,
            createNewGamesUseCase = CreateNewGamesUseCase()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insertPlayer(
        vorname: String,
        name: String,
        rufname: String = "",
        remoteId: Long? = null,
        dirty: Boolean = false
    ): Player {
        val id = db.playerDao().insert(
            PlayerEntity(
                vorname = vorname,
                name = name,
                rufname = rufname,
                remoteId = remoteId,
                dirty = dirty
            )
        )
        return Player(id = id, name = name, vorname = vorname, rufname = rufname.ifBlank { null })
    }

    @Test
    fun `withdrawPlayer followed by saveRankings preserves hasLeft in Room and sends withdrawnPlayerIds on finalize`() = runTest {
        val p1 = insertPlayer("Jonas", "Weber", remoteId = 101L)
        val p2 = insertPlayer("Thomas", "Weber", remoteId = 102L)
        val p3 = insertPlayer("Thomas", "Bauer", remoteId = 103L)
        val players = listOf(p1, p2, p3)
        val initialGames = CreateNewGamesUseCase()(players, rounds = 1)

        val created = repository.createTournament(
            NewTournament(
                mode = GameMode.BLITZ_5_0,
                date = LocalDate.of(2026, 12, 2),
                rounds = 1,
                players = players,
                games = initialGames
            )
        )
        db.tournamentDao().updateTournamentRemoteId(created.id, 500)

        // Play 1 game, then withdraw Thomas Bauer (p3) with YOUTH_DRAW
        repository.updateGameResult(created.id, p1.id, p2.id, leg = 1, result = GameResult.Win)
        repository.withdrawPlayer(created.id, p3.id, PlayerWithdrawRule.YOUTH_DRAW)

        // Calculate & save rankings (this previously wiped hasLeft back to false via Room @Upsert!)
        val loadedBeforeRanking = repository.getTournamentById(created.id)!!
        CreateTournamentRankingsUseCase(repository)(loadedBeforeRanking)

        // Verify hasLeft survived in Room
        val loadedAfterRanking = repository.getTournamentById(created.id)!!
        assertEquals(setOf(p3.id), loadedAfterRanking.withdrawnPlayerIds)

        val rankingItems = repository.observeTournamentRanking(created.id).first()
        val withdrawnRankingItem = rankingItems.first { it.playerId == p3.id }
        assertTrue(
            "Expected withdrawn marker '(z)' in ranking, got: ${withdrawnRankingItem.name}",
            withdrawnRankingItem.name.endsWith("(z)")
        )

        // Verify submitResultsAndFinalize sends withdrawnPlayerIds = [103] to WordPress
        coEvery { api.createResults(any()) } returns BatchResponseDto(success = true, count = 3, items = emptyList())
        coEvery { api.finalize(any()) } returns FinalizeResponseDto(success = true, tournamentId = 500)

        repository.submitResultsAndFinalize(created.id)

        coVerify(exactly = 1) {
            api.finalize(
                match { it.tournamentId == 500 && it.withdrawnPlayerIds == listOf(103) }
            )
        }
    }

    @Test
    fun `adoptRemoteTournament preserves withdrawnPlayerIds after saveTournamentRankings in Room`() = runTest {
        val p1 = insertPlayer("Anna", "Berg", remoteId = 201L)
        val p2 = insertPlayer("Lukas", "Wolf", remoteId = 202L)

        coEvery { api.getPlayers() } returns listOf(
            PlayerDto(id = 201L, forename = "Anna", surname = "Berg"),
            PlayerDto(id = 202L, forename = "Lukas", surname = "Wolf")
        )
        coEvery { api.getTournament(600) } returns TournamentDto(
            id = 600,
            date = "2026-12-02",
            mode = "3+2",
            roundCount = 1,
            status = "open",
            playerIds = listOf(201L, 202L),
            withdrawnPlayerIds = listOf(202L)
        )
        coEvery { api.getGames(600) } returns emptyList()

        val localTournamentId = repository.adoptRemoteTournament(600)

        val adopted = repository.getTournamentById(localTournamentId)!!
        assertEquals(setOf(p2.id), adopted.withdrawnPlayerIds)

        val ranking = repository.observeTournamentRanking(localTournamentId).first()
        val withdrawnRow = ranking.first { it.playerId == p2.id }
        assertTrue(
            "Expected '(z)' after adoptRemoteTournament, got: ${withdrawnRow.name}",
            withdrawnRow.name.endsWith("(z)")
        )
        assertFalse(ranking.first { it.playerId == p1.id }.name.endsWith("(z)"))
    }

    @Test
    fun `updateTournamentRounds on synced online tournament never triggers POST tournament and manages leg 2 games`() = runTest {
        val p1 = insertPlayer("Anna", "Berg", remoteId = 301L)
        val p2 = insertPlayer("Lukas", "Wolf", remoteId = 302L)
        val players = listOf(p1, p2)

        val created = repository.createTournament(
            NewTournament(
                mode = GameMode.BLITZ_3_2,
                date = LocalDate.of(2026, 12, 2),
                rounds = 1,
                players = players,
                games = listOf(NewGame(p1.id, p2.id, leg = 1, result = GameResult.Open))
            )
        )
        // Simulate tournament already synced to WordPress with remoteId = 700
        db.tournamentDao().updateTournamentRemoteId(created.id, 700)

        // Switch 1 -> 2 rounds
        repository.updateTournamentRounds(created.id, 2)

        val afterUpgrade = db.tournamentDao().getTournament(created.id)!!
        assertEquals(2, afterUpgrade.tournament.rounds)
        assertEquals(700L, afterUpgrade.tournament.remoteId)
        assertFalse("Already synced tournament must not become dirty on round change", afterUpgrade.tournament.dirty)
        assertEquals(1, afterUpgrade.games.count { it.leg == 2 })
        coVerify(exactly = 0) { api.createTournament(any()) }

        // Even if syncDirtyTournaments is called explicitly, remoteId != null must never POST /tournament
        repository.syncDirtyTournaments()
        coVerify(exactly = 0) { api.createTournament(any()) }

        // Switch 2 -> 1 rounds
        repository.updateTournamentRounds(created.id, 1)

        val afterDowngrade = db.tournamentDao().getTournament(created.id)!!
        assertEquals(1, afterDowngrade.tournament.rounds)
        assertEquals(700L, afterDowngrade.tournament.remoteId)
        assertEquals(0, afterDowngrade.games.count { it.leg == 2 })
        coVerify(exactly = 0) { api.createTournament(any()) }
    }

    @Test
    fun `mixed withdrawal rules preserve each players own rule on addPlayerToTournament and round upgrade`() = runTest {
        val active = insertPlayer("Anna", "Berg")
        val youth = insertPlayer("Thomas", "Weber")
        val adult = insertPlayer("Thomas", "Bauer")
        val players = listOf(active, youth, adult)

        val created = repository.createTournament(
            NewTournament(
                mode = GameMode.BLITZ_5_0,
                date = LocalDate.of(2026, 12, 2),
                rounds = 1,
                players = players,
                games = CreateNewGamesUseCase()(players, rounds = 1),
                isLocalOnly = true
            )
        )

        // 1. Youth withdraws first -> all open games (including vs adult!) become ForfeitDraw
        repository.withdrawPlayer(created.id, youth.id, PlayerWithdrawRule.YOUTH_DRAW)
        // 2. Adult withdraws second with REGULAR_LOSS -> remaining open game vs active becomes ForfeitLoss
        //    (Note: adult now has BOTH a ForfeitDraw vs youth AND an own ForfeitLoss vs active!)
        repository.withdrawPlayer(created.id, adult.id, PlayerWithdrawRule.REGULAR_LOSS)

        // 3. New player joins mid-tournament
        val latecomer = insertPlayer("Anton", "Krüger")
        repository.addPlayerToTournament(created.id, latecomer.id)

        val afterAdd = repository.getTournamentById(created.id)!!
        // Latecomer vs youth must be ForfeitDraw (0.5 each)
        assertEquals(GameResult.ForfeitDraw, afterAdd.findGame(latecomer.id, youth.id, leg = 1)?.result)
        // Latecomer vs adult must be ForfeitWin for latecomer (0 for adult, NOT ForfeitDraw!)
        assertEquals(GameResult.ForfeitWin, afterAdd.findGame(latecomer.id, adult.id, leg = 1)?.result)

        // 4. Switch to double round (2 rounds)
        repository.updateTournamentRounds(created.id, 2)
        val afterRound2 = repository.getTournamentById(created.id)!!

        // Leg 2: active vs youth = ForfeitDraw, active vs adult = ForfeitWin for active
        assertEquals(GameResult.ForfeitDraw, afterRound2.findGame(active.id, youth.id, leg = 2)?.result)
        assertEquals(GameResult.ForfeitWin, afterRound2.findGame(active.id, adult.id, leg = 2)?.result)
    }

    @Test
    fun `PlayerRepositoryImpl syncPlayers updates existing local player with differing rufname without creating duplicate`() = runTest {
        // Local player exists without rufname and without remoteId
        val localPlayer = insertPlayer(vorname = "Andreas", name = "Berger", rufname = "", remoteId = null, dirty = false)

        val remoteDataSource = mockk<PlayerRemoteDataSource>()
        coEvery { remoteDataSource.getPlayers() } returns listOf(
            PlayerDto(
                id = 901L,
                forename = "Andreas",
                surname = "Berger",
                rufname = "Andy",
                lastParticipated = "2026-12-01"
            )
        )

        val playerRepo = PlayerRepositoryImpl(db.playerDao(), remoteDataSource)
        playerRepo.syncPlayers()

        val allPlayers = db.playerDao().observePlayers().first()
        assertEquals("Should not create duplicate player when rufname differs", 1, allPlayers.size)
        val synced = allPlayers.single()
        assertEquals(localPlayer.id, synced.id)
        assertEquals(901L, synced.remoteId)
        assertEquals("Andy", synced.rufname)
        assertEquals("2026-12-01", synced.lastParticipated)
        assertFalse(synced.dirty)
    }

    @Test
    fun `end-to-end local-only tournament never syncs tournament, games, finalize, or newly added players - even during subsequent online sync`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>(relaxed = true)
        io.mockk.every { settingsRepo.isServerConfigured } returns kotlinx.coroutines.flow.flowOf(true)
        coEvery { settingsRepo.isServerConfigured() } returns true
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns kotlinx.coroutines.flow.flowOf(false)
        io.mockk.every { settingsRepo.showDetailedSyncIndicators } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.useShortPlayerNames } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.preferRufnameAsShortName } returns kotlinx.coroutines.flow.flowOf(true)

        var currentState: de.kindermaenner.monatsblitz.infrastructure.TournamentState? = null
        coEvery { tournamentStorage.saveTournamentState(any(), any()) } coAnswers {
            currentState = de.kindermaenner.monatsblitz.infrastructure.TournamentState(firstArg(), secondArg())
        }
        coEvery { tournamentStorage.finalizeTournament() } coAnswers {
            currentState = currentState?.copy(finalized = true)
        }
        io.mockk.every { tournamentStorage.getTournamentState() } answers {
            kotlinx.coroutines.flow.flowOf(currentState)
        }

        val playerRemote = PlayerRemoteDataSource(api)
        val playerRepo = PlayerRepositoryImpl(db.playerDao(), playerRemote, settingsRepo)
        val tournamentRepo = TournamentRepositoryImpl(
            tournamentDao = db.tournamentDao(),
            tournamentPlayerDao = db.tournamentPlayerDao(),
            gameDao = db.gameDao(),
            database = db,
            tournamentStorage = tournamentStorage,
            playerDao = db.playerDao(),
            monatsblitzApi = api,
            settingsRepository = settingsRepo
        )
        val addPlayerUseCase = de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase(playerRepo)
        val createNewGamesUseCase = CreateNewGamesUseCase()
        val createTournamentUseCase = de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentUseCase(
            tournamentRepo,
            createNewGamesUseCase,
            playerRepo
        )
        val setGameResultUseCase = de.kindermaenner.monatsblitz.domain.usecase.SetGameResultUseCase(tournamentRepo)
        val calculatePointsUseCase = de.kindermaenner.monatsblitz.domain.usecase.CalculatePlayerPointsUseCase()
        val rankingsUseCase = CreateTournamentRankingsUseCase(tournamentRepo, calculatePointsUseCase)
        val syncPlayersUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase(playerRepo)
        val syncTournamentUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncTournamentUseCase(tournamentRepo)
        val syncGamesUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncGameResultsUseCase(tournamentRepo)

        val testScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler))
        val syncManager = de.kindermaenner.monatsblitz.infrastructure.sync.TournamentSyncManager(
            tournamentStorage = tournamentStorage,
            tournamentDao = db.tournamentDao(),
            gameDao = db.gameDao(),
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGamesUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            syncScope = testScope,
            settingsRepository = settingsRepo
        )
        val finalizeUseCase = de.kindermaenner.monatsblitz.domain.usecase.FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepo,
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGamesUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            createTournamentRankingsUseCase = rankingsUseCase,
            settingsRepository = settingsRepo
        )

        // 1. Existing players: 2 server players + 1 pre-existing local player
        val serverP1 = insertPlayer("Anna", "Server", remoteId = 101L, dirty = false)
        val serverP2 = insertPlayer("Bernd", "Server", remoteId = 102L, dirty = false)
        val existingLocalId = db.playerDao().insert(
            PlayerEntity(vorname = "Lukas", name = "AltLokal", remoteId = null, dirty = false, isLocal = true)
        )

        // 2. Create a new local player before starting the local-only tournament
        val newSetupLocalPlayer = addPlayerUseCase("Mia", "SetupLokal", isLocal = true)

        // 3. Start "Nur lokal austragen" tournament (isLocalOnly = true)
        val localTournament = createTournamentUseCase(
            players = listOf(serverP1, newSetupLocalPlayer),
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 12, 3),
            rounds = 1,
            isLocalOnly = true
        )

        // 4. Drive real CrosstableViewModel through ALL in-tournament operations
        val viewModel = de.kindermaenner.monatsblitz.ui.crosstable.CrosstableViewModel(
            repository = tournamentRepo,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = rankingsUseCase,
            calculatePlayerPointsUseCase = calculatePointsUseCase,
            tournamentId = localTournament.id,
            tournamentSyncService = syncManager,
            settingsRepository = settingsRepo,
            playerRepository = playerRepo,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )
        val loadedState = viewModel.uiState.first { it.tournament != null }
        assertFalse("Sync dots must be disabled in local-only tournament", loadedState.showDetailedSyncIndicators)

        // Add brand-new player mid-tournament (even passing isLocal = false!)
        var addSuccess = false
        viewModel.addNewPlayer(
            vorname = "Theo",
            name = "TurnierLokal",
            isLocal = false,
            onSuccess = { addSuccess = true }
        )
        // Add existing local player mid-tournament
        viewModel.addExistingPlayer(existingLocalId)
        advanceUntilIdle()
        assertTrue("Adding new player mid-tournament should succeed", addSuccess)

        // Play a game, expand rounds 1 -> 2, withdraw a player, trigger manual sync
        val stateWith4Players = viewModel.uiState.first { it.tournament?.players?.size == 4 }
        viewModel.setResult(0, 1, 1, GameResult.Win)
        viewModel.updateTournamentRounds(2)
        viewModel.withdrawPlayer(existingLocalId, PlayerWithdrawRule.REGULAR_LOSS)
        viewModel.triggerManualSync()
        advanceUntilIdle()

        // Play all remaining open games and finalize the local-only tournament
        val beforeFinalize = tournamentRepo.getTournamentById(localTournament.id)!!
        beforeFinalize.games.values.filter { it.result == GameResult.Open }.forEach { openGame ->
            tournamentRepo.updateGameResult(localTournament.id, openGame.player1Id, openGame.player2Id, openGame.leg, GameResult.Remis)
        }
        finalizeUseCase(localTournament.id)

        // PHASE 1 ASSERTIONS: ZERO API CALLS OF ANY KIND!
        coVerify(exactly = 0) { api.createPlayer(any()) }
        coVerify(exactly = 0) { api.createPlayers(any()) }
        coVerify(exactly = 0) { api.getPlayers() }
        coVerify(exactly = 0) { api.createTournament(any()) }
        coVerify(exactly = 0) { api.createGames(any()) }
        coVerify(exactly = 0) { api.addTournamentPlayer(any()) }
        coVerify(exactly = 0) { api.withdrawPlayer(any()) }
        coVerify(exactly = 0) { api.createResults(any()) }
        coVerify(exactly = 0) { api.finalize(any()) }

        // Verify Room DB state: local tournament & all 3 local players must remain strictly local & non-dirty!
        val savedLocalTournament = db.tournamentDao().getTournament(localTournament.id)!!.tournament
        assertTrue(savedLocalTournament.isLocalOnly)
        org.junit.Assert.assertNull(savedLocalTournament.remoteId)
        assertFalse("Local-only tournament must NEVER become dirty even after round change", savedLocalTournament.dirty)

        val allPlayersAfterLocal = db.playerDao().getAllPlayers()
        val theoEntity = allPlayersAfterLocal.single { it.vorname == "Theo" && it.name == "TurnierLokal" }
        val miaEntity = allPlayersAfterLocal.single { it.vorname == "Mia" && it.name == "SetupLokal" }
        val lukasEntity = allPlayersAfterLocal.single { it.id == existingLocalId }
        listOf(theoEntity, miaEntity, lukasEntity).forEach { p ->
            assertTrue("Player ${p.vorname} ${p.name} must remain isLocal=true", p.isLocal)
            assertFalse("Player ${p.vorname} ${p.name} must remain dirty=false", p.dirty)
            org.junit.Assert.assertNull("Player ${p.vorname} ${p.name} must have no remoteId", p.remoteId)
        }

        // PHASE 2: Start a subsequent ONLINE tournament (isLocalOnly = false) and run full sync!
        // Verify NONE of the local-only tournament, its games, or its local players leak to WordPress!
        coEvery { api.getPlayers() } returns listOf(
            PlayerDto(id = 101L, forename = "Anna", surname = "Server"),
            PlayerDto(id = 102L, forename = "Bernd", surname = "Server")
        )
        coEvery { api.createTournament(any()) } returns de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateTournamentResponseDto(
            success = true,
            tournamentId = 888
        )
        coEvery { api.createGames(any()) } returns de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesResponseDto(
            success = true,
            count = 1,
            items = listOf(de.kindermaenner.monatsblitz.infrastructure.api.dto.GameSyncResponseItemDto(success = true, gameId = 7001))
        )

        val onlineTournament = createTournamentUseCase(
            players = listOf(serverP1, serverP2),
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 10),
            rounds = 1,
            isLocalOnly = false
        )
        tournamentRepo.updateGameResult(onlineTournament.id, serverP1.id, serverP2.id, leg = 1, result = GameResult.Win)
        syncManager.triggerSync(onlineTournament.id)

        // Local players were NEVER uploaded!
        coVerify(exactly = 0) { api.createPlayer(any()) }
        coVerify(exactly = 0) { api.createPlayers(any()) }
        // ONLY the online tournament (2026-12-10, 5+0) was uploaded, NEVER the local-only tournament (2026-12-03)!
        coVerify(exactly = 1) {
            api.createTournament(match { it.date == "2026-12-10" && it.playerIds == listOf(101L, 102L) })
        }
        // ONLY the online tournament's game was uploaded!
        coVerify(exactly = 1) {
            api.createGames(match { it.tournamentId == 888 && it.games.size == 1 })
        }
        assertEquals(stateWith4Players.tournament?.players?.size, 4)
    }

    @Test
    fun `end-to-end standalone offline mode with saved WordPress credentials never accesses server across full app lifecycle`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>(relaxed = true)
        io.mockk.every { settingsRepo.serverUrl } returns kotlinx.coroutines.flow.flowOf("https://schachverein.example.de")
        io.mockk.every { settingsRepo.apiKey } returns kotlinx.coroutines.flow.flowOf("saved-secret-key")
        io.mockk.every { settingsRepo.isServerConfigured } returns kotlinx.coroutines.flow.flowOf(true)
        coEvery { settingsRepo.isServerConfigured() } returns true
        io.mockk.every { settingsRepo.isConfigured } returns kotlinx.coroutines.flow.flowOf(true)
        coEvery { settingsRepo.isConfigured() } returns true
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.autoAdoptOpenTournament } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.showDetailedSyncIndicators } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.useShortPlayerNames } returns kotlinx.coroutines.flow.flowOf(true)
        io.mockk.every { settingsRepo.preferRufnameAsShortName } returns kotlinx.coroutines.flow.flowOf(true)

        var currentState: de.kindermaenner.monatsblitz.infrastructure.TournamentState? = null
        coEvery { tournamentStorage.saveTournamentState(any(), any()) } coAnswers {
            currentState = de.kindermaenner.monatsblitz.infrastructure.TournamentState(firstArg(), secondArg())
        }
        coEvery { tournamentStorage.finalizeTournament() } coAnswers {
            currentState = currentState?.copy(finalized = true)
        }
        io.mockk.every { tournamentStorage.getTournamentState() } answers {
            kotlinx.coroutines.flow.flowOf(currentState)
        }

        val playerRemote = PlayerRemoteDataSource(api)
        val modeRemote = de.kindermaenner.monatsblitz.infrastructure.api.ModeRemoteDataSource(api)
        val playerRepo = PlayerRepositoryImpl(db.playerDao(), playerRemote, settingsRepo)
        val modeRepo = ModeRepositoryImpl(db.modeDao(), modeRemote, settingsRepo)
        val tournamentRepo = TournamentRepositoryImpl(
            tournamentDao = db.tournamentDao(),
            tournamentPlayerDao = db.tournamentPlayerDao(),
            gameDao = db.gameDao(),
            database = db,
            tournamentStorage = tournamentStorage,
            playerDao = db.playerDao(),
            monatsblitzApi = api,
            settingsRepository = settingsRepo
        )

        val addPlayerUseCase = de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase(playerRepo)
        val createNewGamesUseCase = CreateNewGamesUseCase()
        val createTournamentUseCase = de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentUseCase(
            tournamentRepo, createNewGamesUseCase, playerRepo
        )
        val setGameResultUseCase = de.kindermaenner.monatsblitz.domain.usecase.SetGameResultUseCase(tournamentRepo)
        val calculatePointsUseCase = de.kindermaenner.monatsblitz.domain.usecase.CalculatePlayerPointsUseCase()
        val rankingsUseCase = CreateTournamentRankingsUseCase(tournamentRepo, calculatePointsUseCase)
        val syncPlayersUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase(playerRepo)
        val syncModesUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase(modeRepo)
        val syncTournamentUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncTournamentUseCase(tournamentRepo)
        val syncGamesUseCase = de.kindermaenner.monatsblitz.domain.usecase.SyncGameResultsUseCase(tournamentRepo)

        val testScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler))
        val syncManager = de.kindermaenner.monatsblitz.infrastructure.sync.TournamentSyncManager(
            tournamentStorage = tournamentStorage,
            tournamentDao = db.tournamentDao(),
            gameDao = db.gameDao(),
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGamesUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            syncScope = testScope,
            settingsRepository = settingsRepo
        )
        val networkObserver = de.kindermaenner.monatsblitz.infrastructure.sync.NetworkSyncObserver(
            connectivityManager = null,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = syncManager,
            scope = testScope,
            settingsRepository = settingsRepo
        )
        val finalizeUseCase = de.kindermaenner.monatsblitz.domain.usecase.FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepo,
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGamesUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            createTournamentRankingsUseCase = rankingsUseCase,
            settingsRepository = settingsRepo
        )

        // 1. App start via RootViewModel
        val rootVm = de.kindermaenner.monatsblitz.ui.root.RootViewModel(tournamentRepo, syncPlayersUseCase, settingsRepo)
        advanceUntilIdle()
        assertEquals(de.kindermaenner.monatsblitz.ui.navigation.AppRoute.TournamentSetup, rootVm.initialRoute.value)

        // 2. Setup screen: add players & start tournament
        val setupVm = de.kindermaenner.monatsblitz.ui.tournamentsetup.TournamentSetupViewModel(
            playerRepository = playerRepo,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepo,
            tournamentRepository = tournamentRepo,
            modeRepository = modeRepo,
            syncModesUseCase = syncModesUseCase
        )
        advanceUntilIdle()
        setupVm.onNewPlayerNameChanged("Clara", "Offline")
        setupVm.addNewPlayer()
        advanceUntilIdle()
        setupVm.onNewPlayerNameChanged("David", "Offline")
        setupVm.addNewPlayer()
        advanceUntilIdle()

        var createdTournamentId: Long? = null
        val navJob = testScope.launch {
            setupVm.navigationEffect.collect { createdTournamentId = it }
        }
        setupVm.onModeChanged(GameMode.BLITZ_3_2)
        setupVm.createTournament()
        advanceUntilIdle()
        navJob.cancel()
        val tId = requireNotNull(createdTournamentId)

        // 3. Crosstable: add new player mid-tournament, play, reconnect network, finalize
        val crosstableVm = de.kindermaenner.monatsblitz.ui.crosstable.CrosstableViewModel(
            repository = tournamentRepo,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = rankingsUseCase,
            calculatePlayerPointsUseCase = calculatePointsUseCase,
            tournamentId = tId,
            tournamentSyncService = syncManager,
            settingsRepository = settingsRepo,
            playerRepository = playerRepo,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )
        crosstableVm.uiState.first { it.tournament != null }
        crosstableVm.addNewPlayer("Eva", "Nachmeldung", isLocal = false)
        advanceUntilIdle()

        networkObserver.onNetworkAvailable().join()

        val openT = tournamentRepo.getTournamentById(tId)!!
        openT.games.values.forEach { g ->
            tournamentRepo.updateGameResult(tId, g.player1Id, g.player2Id, g.leg, GameResult.Win)
        }
        finalizeUseCase(tId)

        // ZERO API CALLS ACROSS ENTIRE LIFECYCLE!
        coVerify(exactly = 0) { api.getPlayers() }
        coVerify(exactly = 0) { api.createPlayer(any()) }
        coVerify(exactly = 0) { api.createPlayers(any()) }
        coVerify(exactly = 0) { api.getModes() }
        coVerify(exactly = 0) { api.createMode(any()) }
        coVerify(exactly = 0) { api.getTournaments() }
        coVerify(exactly = 0) { api.getTournament(any()) }
        coVerify(exactly = 0) { api.createTournament(any()) }
        coVerify(exactly = 0) { api.createGames(any()) }
        coVerify(exactly = 0) { api.addTournamentPlayer(any()) }
        coVerify(exactly = 0) { api.withdrawPlayer(any()) }
        coVerify(exactly = 0) { api.createResults(any()) }
        coVerify(exactly = 0) { api.finalize(any()) }

        // All 3 players in DB must be strictly local & clean
        val playersInDb = db.playerDao().getAllPlayers()
        assertEquals(3, playersInDb.size)
        playersInDb.forEach { p ->
            assertTrue("Expected ${p.vorname} to be local", p.isLocal)
            assertFalse("Expected ${p.vorname} to be clean", p.dirty)
            org.junit.Assert.assertNull(p.remoteId)
        }
    }

    @Test
    fun `result correction on already synced game recalculates rankings and retries sync without duplicates`() = runTest {
        val p1 = insertPlayer("Anna", "Berg", remoteId = 401L)
        val p2 = insertPlayer("Bernd", "Klein", remoteId = 402L)
        val p3 = insertPlayer("Clara", "Wolf", remoteId = 403L)
        val players = listOf(p1, p2, p3)
        val initialGames = CreateNewGamesUseCase()(players, rounds = 1)

        val created = repository.createTournament(
            NewTournament(
                mode = GameMode.BLITZ_5_0,
                date = LocalDate.of(2026, 12, 5),
                rounds = 1,
                players = players,
                games = initialGames
            )
        )
        db.tournamentDao().updateTournamentRemoteId(created.id, 900)

        // 1. Enter initial results: p1 beats p2, p1 beats p3, p2 beats p3 -> p1=2.0, p2=1.0, p3=0.0
        repository.updateGameResult(created.id, p1.id, p2.id, leg = 1, result = GameResult.Win)
        repository.updateGameResult(created.id, p1.id, p3.id, leg = 1, result = GameResult.Win)
        repository.updateGameResult(created.id, p2.id, p3.id, leg = 1, result = GameResult.Win)

        coEvery { api.createGames(any()) } returns de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesResponseDto(
            success = true,
            count = 3,
            items = listOf(
                de.kindermaenner.monatsblitz.infrastructure.api.dto.GameSyncResponseItemDto(success = true, gameId = 8001),
                de.kindermaenner.monatsblitz.infrastructure.api.dto.GameSyncResponseItemDto(success = true, gameId = 8002),
                de.kindermaenner.monatsblitz.infrastructure.api.dto.GameSyncResponseItemDto(success = true, gameId = 8003)
            )
        )

        repository.syncDirtyGames()
        assertEquals(0, db.gameDao().getDirtyGamesForTournament(created.id).size)

        val rankingsUseCase = CreateTournamentRankingsUseCase(repository)
        rankingsUseCase(repository.getTournamentById(created.id)!!)
        val initialRanking = repository.observeTournamentRanking(created.id).first()
        assertEquals(listOf(p1.id, p2.id, p3.id), initialRanking.map { it.playerId })
        assertEquals(listOf(2.0, 1.0, 0.0), initialRanking.map { it.points })

        // 2. Correct already-synced game p1 vs p2 from Win to Loss -> p2=2.0, p1=1.0, p3=0.0
        repository.updateGameResult(created.id, p1.id, p2.id, leg = 1, result = GameResult.Loss)

        val dirtyAfterCorrection = db.gameDao().getDirtyGamesForTournament(created.id)
        assertEquals(1, dirtyAfterCorrection.size)
        assertEquals(GameResult.Loss, dirtyAfterCorrection.single().result)
        assertEquals(8001L, dirtyAfterCorrection.single().remoteId)

        rankingsUseCase(repository.getTournamentById(created.id)!!)
        val correctedRanking = repository.observeTournamentRanking(created.id).first()
        assertEquals(listOf(p2.id, p1.id, p3.id), correctedRanking.map { it.playerId })
        assertEquals(listOf(2.0, 1.0, 0.0), correctedRanking.map { it.points })

        // 3. First retry fails with network error -> game stays dirty, no duplicates in Room
        coEvery { api.createGames(any()) } throws java.io.IOException("Connection reset")
        val failedAttempt = runCatching { repository.syncDirtyGames() }
        assertTrue(failedAttempt.isFailure)
        assertEquals(1, db.gameDao().getDirtyGamesForTournament(created.id).size)
        assertEquals(3, db.tournamentDao().getTournament(created.id)!!.games.size)

        // 4. Second retry succeeds -> corrected result is uploaded and marked clean, still exact 3 games in Room
        coEvery { api.createGames(any()) } returns de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesResponseDto(
            success = true,
            count = 1,
            items = listOf(
                de.kindermaenner.monatsblitz.infrastructure.api.dto.GameSyncResponseItemDto(success = true, gameId = 8001)
            )
        )
        repository.syncDirtyGames()

        assertEquals(0, db.gameDao().getDirtyGamesForTournament(created.id).size)
        assertEquals(3, db.tournamentDao().getTournament(created.id)!!.games.size)
        coVerify(atLeast = 1) {
            api.createGames(
                match { req ->
                    req.tournamentId == 900 &&
                        req.games.size == 1 &&
                        req.games.single().player1Id == 401 &&
                        req.games.single().player2Id == 402 &&
                        req.games.single().result == "0:1"
                }
            )
        }
    }

    @Test
    fun `adoptRemoteTournament cancelled mid-flight leaves Room database untouched without partial data`() = runTest {
        insertPlayer("Anna", "Berg", remoteId = 501L)
        insertPlayer("Lukas", "Wolf", remoteId = 502L)

        coEvery { api.getPlayers() } returns listOf(
            PlayerDto(id = 501L, forename = "Anna", surname = "Berg"),
            PlayerDto(id = 502L, forename = "Lukas", surname = "Wolf")
        )
        coEvery { api.getTournament(777) } returns TournamentDto(
            id = 777,
            date = "2026-12-06",
            mode = "3+2",
            roundCount = 1,
            status = "open",
            playerIds = listOf(501L, 502L)
        )
        val gamesGate = kotlinx.coroutines.CompletableDeferred<List<de.kindermaenner.monatsblitz.infrastructure.api.dto.GameDto>>()
        coEvery { api.getGames(777) } coAnswers { gamesGate.await() }

        val adoptJob = launch {
            repository.adoptRemoteTournament(777)
        }
        advanceUntilIdle()
        assertTrue("adoptRemoteTournament should still be suspended on getGames", adoptJob.isActive)

        // Cancel takeover mid-flight
        adoptJob.cancel()
        adoptJob.join()

        org.junit.Assert.assertNull(
            "Cancelled takeover must not persist a partial tournament in Room",
            db.tournamentDao().getTournamentByRemoteId(777)
        )
        coVerify(exactly = 0) { tournamentStorage.saveTournamentState(any(), any()) }
    }

    @Test
    fun `adoptRemoteTournament failing on getTournament leaves existing Room tournament intact`() = runTest {
        val p1 = insertPlayer("Anna", "Berg", remoteId = 601L)
        val p2 = insertPlayer("Lukas", "Wolf", remoteId = 602L)
        val existing = repository.createTournament(
            NewTournament(
                mode = GameMode.BLITZ_5_0,
                date = LocalDate.of(2026, 12, 1),
                rounds = 1,
                players = listOf(p1, p2),
                games = CreateNewGamesUseCase()(listOf(p1, p2), rounds = 1)
            )
        )
        repository.updateGameResult(existing.id, p1.id, p2.id, leg = 1, result = GameResult.Win)

        coEvery { api.getPlayers() } returns listOf(
            PlayerDto(id = 601L, forename = "Anna", surname = "Berg"),
            PlayerDto(id = 602L, forename = "Lukas", surname = "Wolf")
        )
        coEvery { api.getTournament(888) } throws java.io.IOException("Timeout")

        val result = runCatching { repository.adoptRemoteTournament(888) }
        assertTrue(result.isFailure)

        org.junit.Assert.assertNull(db.tournamentDao().getTournamentByRemoteId(888))
        val intact = repository.getTournamentById(existing.id)!!
        assertEquals(GameResult.Win, intact.findGame(p1.id, p2.id, leg = 1)?.result)
    }

    @Test
    fun `room db preserves state across restart`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "restart.db"
        context.getDatabasePath(dbName).parentFile?.mkdirs()
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>(relaxed = true)
        io.mockk.every { settingsRepo.isConfigured } returns kotlinx.coroutines.flow.flowOf(true)
        coEvery { settingsRepo.isConfigured() } returns true
        io.mockk.every { settingsRepo.isServerConfigured } returns kotlinx.coroutines.flow.flowOf(false)
        coEvery { settingsRepo.isServerConfigured() } returns false
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns kotlinx.coroutines.flow.flowOf(true)

        var persistedState: de.kindermaenner.monatsblitz.infrastructure.TournamentState? = null
        val restartStorage = mockk<TournamentStorage>(relaxed = true)
        coEvery { restartStorage.saveTournamentState(any(), any()) } coAnswers {
            persistedState = de.kindermaenner.monatsblitz.infrastructure.TournamentState(firstArg(), secondArg())
        }
        io.mockk.every { restartStorage.getTournamentState() } answers {
            kotlinx.coroutines.flow.flowOf(persistedState)
        }

        val firstDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        var tournamentId = -1L
        var p1Id = -1L
        var p2Id = -1L
        var p3Id = -1L

        try {
            val firstRepo = TournamentRepositoryImpl(
                tournamentDao = firstDb.tournamentDao(),
                tournamentPlayerDao = firstDb.tournamentPlayerDao(),
                gameDao = firstDb.gameDao(),
                database = firstDb,
                tournamentStorage = restartStorage,
                playerDao = firstDb.playerDao(),
                monatsblitzApi = api,
                settingsRepository = settingsRepo,
                createNewGamesUseCase = CreateNewGamesUseCase()
            )

            p1Id = firstDb.playerDao().insert(PlayerEntity(vorname = "Anna", name = "Berg", isLocal = true))
            p2Id = firstDb.playerDao().insert(PlayerEntity(vorname = "Bernd", name = "Klein", isLocal = true))
            p3Id = firstDb.playerDao().insert(PlayerEntity(vorname = "Clara", name = "Wolf", isLocal = true))
            val players = listOf(
                Player(p1Id, "Berg", "Anna", isLocal = true),
                Player(p2Id, "Klein", "Bernd", isLocal = true),
                Player(p3Id, "Wolf", "Clara", isLocal = true)
            )
            val created = firstRepo.createTournament(
                NewTournament(
                    mode = GameMode.BLITZ_3_2,
                    date = LocalDate.of(2026, 12, 7),
                    rounds = 1,
                    players = players,
                    games = CreateNewGamesUseCase()(players, rounds = 1),
                    isLocalOnly = true
                )
            )
            tournamentId = created.id
            firstRepo.updateGameResult(tournamentId, p1Id, p2Id, leg = 1, result = GameResult.Win)
            firstRepo.withdrawPlayer(tournamentId, p3Id, PlayerWithdrawRule.YOUTH_DRAW)
        } finally {
            firstDb.close()
        }

        // Simulate cold app restart: reopen database from disk and initialize RootViewModel
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        try {
            val reopenedRepo = TournamentRepositoryImpl(
                tournamentDao = reopenedDb.tournamentDao(),
                tournamentPlayerDao = reopenedDb.tournamentPlayerDao(),
                gameDao = reopenedDb.gameDao(),
                database = reopenedDb,
                tournamentStorage = restartStorage,
                playerDao = reopenedDb.playerDao(),
                monatsblitzApi = api,
                settingsRepository = settingsRepo,
                createNewGamesUseCase = CreateNewGamesUseCase()
            )

            val restored = reopenedRepo.getTournamentById(tournamentId)!!
            assertEquals(GameMode.BLITZ_3_2, restored.mode)
            assertEquals(3, restored.players.size)
            assertEquals(setOf(p3Id), restored.withdrawnPlayerIds)
            assertEquals(GameResult.Win, restored.findGame(p1Id, p2Id, leg = 1)?.result)
            assertEquals(GameResult.ForfeitDraw, restored.findGame(p1Id, p3Id, leg = 1)?.result)

            val rootVm = de.kindermaenner.monatsblitz.ui.root.RootViewModel(
                tournamentRepository = reopenedRepo,
                syncPlayersUseCase = mockk(relaxed = true),
                settingsRepository = settingsRepo
            )
            advanceUntilIdle()
            assertEquals(
                de.kindermaenner.monatsblitz.ui.navigation.AppRoute.Crosstable(tournamentId),
                rootVm.initialRoute.value
            )
        } finally {
            reopenedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
