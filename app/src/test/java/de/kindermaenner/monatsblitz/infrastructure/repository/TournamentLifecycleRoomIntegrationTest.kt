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
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
class TournamentLifecycleRoomIntegrationTest {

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
}
