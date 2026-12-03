package de.kindermaenner.monatsblitz.ui.crosstable

import android.util.Log
import de.kindermaenner.monatsblitz.domain.model.Game
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.PlayerWithdrawRule
import de.kindermaenner.monatsblitz.domain.model.SyncStatus
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService
import de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CalculatePlayerPointsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentRankingsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SetGameResultUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase
import de.kindermaenner.monatsblitz.domain.usecase.UpdatePlayerUseCase
import de.kindermaenner.monatsblitz.util.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class CrosstableViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = mockk<TournamentRepository>()
    private val setGameResultUseCase = mockk<SetGameResultUseCase>(relaxed = true)
    private val createTournamentRankingsUseCase = mockk<CreateTournamentRankingsUseCase>(relaxed = true)
    private val calculatePlayerPointsUseCase = CalculatePlayerPointsUseCase()

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
    }

    @Test
    fun `initial state loads tournament from repository`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 2, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )
        
        // Wait for the state to be populated
        val state = viewModel.uiState.first { it.tournament != null }

        assertEquals(tournament, state.tournament)
    }

    @Test
    fun `initial state calculates player points correctly`() = runTest {
        val p1 = Player(1, "A", "A")
        val p2 = Player(2, "B", "B")
        val games = mapOf(
            1L to Game(1, 1, 2, 1, GameResult.Win),
            2L to Game(2, 2, 1, 1, GameResult.Loss)
        )
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2), games)
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        assertEquals(1.0, state.playerPoints[1L] ?: 0.0, 0.0)
        assertEquals(0.0, state.playerPoints[2L] ?: 0.0, 0.0)
        assertEquals(2, state.rows.size)
        assertEquals(listOf("x", "1"), state.rows[0].results)
        assertEquals(listOf("0", "x"), state.rows[1].results)
    }

    @Test
    fun `selectLeg updates leg state if within bounds`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 2, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )
        
        // Ensure VM is active and has loaded the tournament
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.selectLeg(2)
        assertEquals(2, viewModel.selectedLeg.value)

        viewModel.selectLeg(3) // Out of bounds
        assertEquals(2, viewModel.selectedLeg.value)
    }

    @Test
    fun `setResult calls usecase and triggers auto sync`() = runTest {
        val p1 = Player(10, "A", "A")
        val p2 = Player(20, "B", "B")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val syncService = mockk<de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.SYNCED)
        
        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L,
            syncService
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()
        
        viewModel.setResult(0, 1, 1, GameResult.Win)
        advanceUntilIdle()

        coVerify { setGameResultUseCase(1, 10, 20, 1, GameResult.Win) }
        coVerify { syncService.triggerSync(1L) }
    }

    @Test
    fun `triggerManualSync triggers syncService`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val syncService = mockk<de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.FAILED)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L,
            syncService
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.triggerManualSync()
        advanceUntilIdle()

        coVerify { syncService.triggerSync(1L) }
    }

    @Test
    fun `triggerManualSync does nothing when status is SYNCING or FINALIZED`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val syncService = mockk<de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService>(relaxed = true)
        val statusFlow = kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.SYNCING)
        every { syncService.syncStatus } returns statusFlow

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L,
            syncService
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.triggerManualSync()
        advanceUntilIdle()
        coVerify(exactly = 0) { syncService.triggerSync(any()) }

        statusFlow.value = de.kindermaenner.monatsblitz.domain.model.SyncStatus.FINALIZED
        advanceUntilIdle()

        viewModel.triggerManualSync()
        advanceUntilIdle()
        coVerify(exactly = 0) { syncService.triggerSync(any()) }
    }

    @Test
    fun `setResult does not call usecase when syncStatus is FINALIZED`() = runTest {
        val p1 = Player(10, "A", "A")
        val p2 = Player(20, "B", "B")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val syncService = mockk<de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.FINALIZED)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L,
            syncService
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.setResult(0, 1, 1, GameResult.Win)
        advanceUntilIdle()

        coVerify(exactly = 0) { setGameResultUseCase(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `prepareRankingsAndNavigate invokes usecase and callback`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        var navigated = false
        viewModel.prepareRankingsAndNavigate { navigated = true }
        advanceUntilIdle()

        coVerify { createTournamentRankingsUseCase(tournament) }
        org.junit.Assert.assertTrue("Callback should be invoked", navigated)
    }

    @Test
    fun `resetTournament calls repository reset`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        coEvery { repository.resetTournament() } returns Unit

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        viewModel.resetTournament()
        advanceUntilIdle()

        coVerify { repository.resetTournament() }
    }

    @Test
    fun `triggerManualSync emits syncMessageEvent on failure with error reason`() = runTest {
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        val syncService = mockk<de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService>()
        val statusFlow = kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.FAILED)
        val errorFlow = kotlinx.coroutines.flow.MutableStateFlow<String?>("Server nicht erreichbar")
        coEvery { syncService.checkInitialStatus(any()) } returns Unit
        coEvery { syncService.triggerSync(any()) } returns Unit
        every { syncService.syncStatus } returns statusFlow
        every { syncService.lastSyncError } returns errorFlow

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L,
            syncService
        )
        val messages = mutableListOf<String>()
        backgroundScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            viewModel.syncMessageEvent.collect { messages.add(it) }
        }
        viewModel.uiState.first { it.tournament != null }

        viewModel.triggerManualSync()
        advanceUntilIdle()

        org.junit.Assert.assertEquals(listOf("Server nicht erreichbar"), messages)
    }

    @Test
    fun `uiState sorts players alphabetically in crosstable`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val p2 = Player(2, "Meier", "Alice")
        val p3 = Player(3, "Adams", "Charlie")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2, p3))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        assertEquals(listOf("Alice", "Bob", "Charlie"), state.rows.map { it.playerName })
        assertEquals(listOf(2L, 1L, 3L), state.tournament?.playerIds)
    }

    @Test
    fun `uiState sorts players alphabetically with umlauts and case insensitivity`() = runTest {
        val p1 = Player(1, "Zimmermann", "Zoe")
        val p2 = Player(2, "Arzt", "Änne")
        val p3 = Player(3, "Bauer", "Berta")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2, p3))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        assertEquals(listOf("Änne", "Berta", "Zoe"), state.rows.map { it.playerName })
        assertEquals(listOf(2L, 3L, 1L), state.tournament?.playerIds)
    }

    @Test
    fun `uiState sets isWithdrawn on row data correctly`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val p2 = Player(2, "Meier", "Alice")
        val tournament = Tournament(
            id = 1,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = listOf(p1, p2),
            withdrawnPlayerIds = setOf(1L)
        )
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        val aliceRow = state.rows.first { it.playerId == 2L }
        val bobRow = state.rows.first { it.playerId == 1L }

        org.junit.Assert.assertFalse(aliceRow.isWithdrawn)
        org.junit.Assert.assertTrue(bobRow.isWithdrawn)
    }

    @Test
    fun `withdrawPlayer delegates to repository`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1))
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        coEvery { repository.withdrawPlayer(1L, 1L, PlayerWithdrawRule.YOUTH_DRAW) } returns Unit

        val viewModel = CrosstableViewModel(
            repository,
            setGameResultUseCase,
            createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase,
            1L
        )

        viewModel.uiState.first { it.tournament != null }
        viewModel.withdrawPlayer(1L, PlayerWithdrawRule.YOUTH_DRAW)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.withdrawPlayer(1L, 1L, PlayerWithdrawRule.YOUTH_DRAW) }
    }

    @Test
    fun `availablePlayers in uiState filters out players already in the tournament`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val p2 = Player(2, "Meier", "Alice")
        val p3 = Player(3, "Müller", "Charlie")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1))
        val playerRepo = mockk<PlayerRepository>()
        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        every { playerRepo.observePlayers() } returns flowOf(listOf(p1, p2, p3))

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            playerRepository = playerRepo
        )

        val state = viewModel.uiState.first { it.tournament != null && it.availablePlayers.isNotEmpty() }
        assertEquals(2, state.availablePlayers.size)
        assertEquals(listOf(2L, 3L), state.availablePlayers.map { it.id })
    }

    @Test
    fun `addExistingPlayer delegates to repository and triggers sync`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1))
        val syncService = mockk<TournamentSyncService>()
        every { syncService.syncStatus } returns kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.SYNCED)
        coEvery { syncService.checkInitialStatus(any()) } returns Unit
        coEvery { syncService.triggerSync(any()) } returns Unit

        val syncPlayersUseCase = mockk<SyncPlayersUseCase>()
        coEvery { syncPlayersUseCase.invoke() } returns Unit

        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        coEvery { repository.addPlayerToTournament(1L, 2L) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService,
            syncPlayersUseCase = syncPlayersUseCase
        )

        viewModel.uiState.first { it.tournament != null }
        viewModel.addExistingPlayer(2L)
        advanceUntilIdle()

        coVerify(exactly = 1) { syncPlayersUseCase.invoke() }
        coVerify(exactly = 1) { repository.addPlayerToTournament(1L, 2L) }
        coVerify(exactly = 1) { syncService.triggerSync(1L) }
    }

    @Test
    fun `addNewPlayer calls addPlayerUseCase, syncs, adds to tournament and triggers sync`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1))
        val syncService = mockk<TournamentSyncService>()
        every { syncService.syncStatus } returns kotlinx.coroutines.flow.MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.SyncStatus.SYNCED)
        coEvery { syncService.checkInitialStatus(any()) } returns Unit
        coEvery { syncService.triggerSync(any()) } returns Unit

        val addPlayerUseCase = mockk<AddPlayerUseCase>()
        val syncPlayersUseCase = mockk<SyncPlayersUseCase>()
        coEvery { syncPlayersUseCase.invoke() } returns Unit

        val createdPlayer = Player(99L, "Neu", "Spieler")

        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        coEvery { addPlayerUseCase.invoke("Spieler", "Neu", isLocal = false) } returns createdPlayer
        coEvery { repository.addPlayerToTournament(1L, 99L) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )

        viewModel.uiState.first { it.tournament != null }
        var successCalled = false
        viewModel.addNewPlayer(
            vorname = "Spieler",
            name = "Neu",
            isLocal = false,
            onSuccess = { successCalled = true }
        )
        advanceUntilIdle()

        org.junit.Assert.assertTrue(successCalled)
        coVerify(exactly = 1) { addPlayerUseCase.invoke("Spieler", "Neu", isLocal = false) }
        coVerify(exactly = 1) { syncPlayersUseCase.invoke() }
        coVerify(exactly = 1) { repository.addPlayerToTournament(1L, 99L) }
        coVerify(exactly = 1) { syncService.triggerSync(1L) }
    }

    @Test
    fun `updateTournamentRounds updates repository and triggers sync`() = runTest {
        val testTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        val syncService = mockk<TournamentSyncService>(relaxed = true)
        coEvery { syncService.syncStatus } returns MutableStateFlow(SyncStatus.SYNCED)
        coEvery { syncService.triggerSync(any()) } returns Unit
        coEvery { repository.observeTournament(1) } returns flowOf(testTournament)
        coEvery { repository.updateTournamentRounds(1L, 2) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService
        )

        viewModel.uiState.first { it.tournament != null }
        viewModel.updateTournamentRounds(2)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.updateTournamentRounds(1L, 2) }
        coVerify(exactly = 1) { syncService.triggerSync(1L) }
    }

    @Test
    fun `triggerManualSync handles SYNCED and FAILED status events`() = runTest {
        val testTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        val syncStatusFlow = MutableStateFlow<SyncStatus>(SyncStatus.SYNCED)
        val errorFlow = MutableStateFlow<String?>("Verbindungsfehler")
        val syncService = mockk<TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns syncStatusFlow
        every { syncService.lastSyncError } returns errorFlow
        coEvery { repository.observeTournament(1) } returns flowOf(testTournament)

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService
        )

        val collectJob = launch { viewModel.uiState.collect() }
        val messages = mutableListOf<String>()
        val job = launch {
            viewModel.syncMessageEvent.collect { messages.add(it) }
        }
        advanceUntilIdle()

        // 1. Sync fails
        coEvery { syncService.triggerSync(1L) } coAnswers {
            syncStatusFlow.value = SyncStatus.FAILED
        }
        viewModel.triggerManualSync()
        advanceUntilIdle()

        assertTrue(messages.contains("Verbindungsfehler"))

        // 2. Sync succeeds
        coEvery { syncService.triggerSync(1L) } coAnswers {
            syncStatusFlow.value = SyncStatus.SYNCED
        }
        viewModel.triggerManualSync()
        advanceUntilIdle()

        assertTrue(messages.contains("Erfolgreich synchronisiert!"))

        // 3. Status SYNCING ignores trigger
        syncStatusFlow.value = SyncStatus.SYNCING
        viewModel.triggerManualSync()
        advanceUntilIdle()
        // Should not have triggered again
        coVerify(exactly = 2) { syncService.triggerSync(1L) }

        job.cancel()
        collectJob.cancel()
    }

    @Test
    fun `updateTournamentRounds resets selectedLeg when decreasing rounds and ignores finalized`() = runTest {
        val testTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 2, listOf(Player(1, "A", "A")))
        val syncStatusFlow = MutableStateFlow<SyncStatus>(SyncStatus.SYNCED)
        val syncService = mockk<TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns syncStatusFlow
        coEvery { repository.observeTournament(1) } returns flowOf(testTournament)
        coEvery { repository.updateTournamentRounds(1L, any()) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService
        )
        viewModel.uiState.first { it.tournament != null }

        viewModel.selectLeg(2)
        assertEquals(2, viewModel.selectedLeg.value)

        // Reduce to 1 round -> selectedLeg resets to 1
        viewModel.updateTournamentRounds(1)
        advanceUntilIdle()
        assertEquals(1, viewModel.selectedLeg.value)

        // When finalized, update is ignored
        syncStatusFlow.value = SyncStatus.FINALIZED
        viewModel.updateTournamentRounds(2)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.updateTournamentRounds(1L, any()) }
    }

    @Test
    fun `addNewPlayer calls onError on failure or when useCase is missing`() = runTest {
        val testTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(Player(1, "A", "A")))
        coEvery { repository.observeTournament(1) } returns flowOf(testTournament)

        // 1. Missing addPlayerUseCase
        val viewModelNoUseCase = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            addPlayerUseCase = null
        )
        viewModelNoUseCase.uiState.first { it.tournament != null }
        var errorMessage: String? = null
        viewModelNoUseCase.addNewPlayer("Max", "Mustermann", onError = { errorMessage = it })
        assertEquals("Spieler anlegen nicht verfügbar", errorMessage)

        // 2. addPlayerUseCase throws exception
        val addPlayerUseCase = mockk<AddPlayerUseCase>()
        coEvery { addPlayerUseCase.invoke(any(), any(), any(), any()) } throws RuntimeException("Datenbankfehler")

        val viewModelWithUseCase = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            addPlayerUseCase = addPlayerUseCase
        )
        viewModelWithUseCase.uiState.first { it.tournament != null }
        var caughtError: String? = null
        viewModelWithUseCase.addNewPlayer("Max", "Mustermann", onError = { caughtError = it })
        advanceUntilIdle()
        assertEquals("Datenbankfehler", caughtError)
    }

    @Test
    fun `uiState breaks ties consistently when players have identical full names`() = runTest {
        val p1 = Player(10L, "Mustermann", "Max")
        val p2 = Player(2L, "Mustermann", "Max")
        val testTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1, p2))
        coEvery { repository.observeTournament(1) } returns flowOf(testTournament)

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        val playerIds = state.tournament!!.players.map { it.id }

        // When display names, surnames and forenames are identical, tie is broken by ID (2L before 10L)
        assertEquals(listOf(2L, 10L), playerIds)
    }

    @Test
    fun `uiState sorts colliding forenames, nicknames, and umlauts consistently and maps results accurately`() = runTest {
        val andreas = Player(10L, "Berger", "Andreas", rufname = "Andy")
        val jonas = Player(20L, "Weber", "Jonas")
        val thomasW = Player(30L, "Weber", "Thomas")
        val thomasB = Player(40L, "Bauer", "Thomas")
        val anton = Player(50L, "Krüger", "Anton")

        val games = mapOf(
            1L to Game(1L, 30L, 40L, leg = 1, result = GameResult.Win), // Thomas Weber beats Thomas Bauer
            2L to Game(2L, 10L, 30L, leg = 1, result = GameResult.Remis) // Andy draws Thomas Weber
        )
        val tournament = Tournament(
            id = 5L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = listOf(thomasW, anton, thomasB, jonas, andreas),
            games = games,
            withdrawnPlayerIds = setOf(40L)
        )
        coEvery { repository.observeTournament(5L) } returns flowOf(tournament)

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 5L
        )

        val state = viewModel.uiState.first { it.tournament != null }
        assertEquals(
            listOf("Andy", "Anton", "Jonas", "Thomas B.", "Thomas W."),
            state.rows.map { it.playerName }
        )

        val thomasBRow = state.rows.first { it.playerId == 40L }
        val thomasWRow = state.rows.first { it.playerId == 30L }
        assertEquals(true, thomasBRow.isWithdrawn)
        assertEquals(false, thomasWRow.isWithdrawn)
        assertEquals(0.0, thomasBRow.totalPoints, 0.001)
        assertEquals(1.5, thomasWRow.totalPoints, 0.001)
        // Thomas B. (index 3) vs Thomas W. (index 4) = "0"; Thomas W. vs Thomas B. = "1"
        assertEquals("0", thomasBRow.results[4])
        assertEquals("1", thomasWRow.results[3])
    }

    @Test
    fun `addNewPlayer in local-only tournament forces isLocal true and never syncs`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob", isLocal = true)
        val localTournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1), isLocalOnly = true)
        val syncService = mockk<TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns MutableStateFlow(SyncStatus.SYNCED)
        val addPlayerUseCase = mockk<AddPlayerUseCase>()
        val syncPlayersUseCase = mockk<SyncPlayersUseCase>(relaxed = true)
        val createdPlayer = Player(99L, "Neu", "Spieler", isLocal = true)

        coEvery { repository.observeTournament(1) } returns flowOf(localTournament)
        coEvery { addPlayerUseCase.invoke("Spieler", "Neu", rufname = null, isLocal = true) } returns createdPlayer
        coEvery { repository.addPlayerToTournament(1L, 99L) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )

        viewModel.uiState.first { it.tournament != null }
        var successCalled = false
        viewModel.addNewPlayer(
            vorname = "Spieler",
            name = "Neu",
            isLocal = false,
            onSuccess = { successCalled = true }
        )
        advanceUntilIdle()

        assertTrue(successCalled)
        coVerify(exactly = 1) { addPlayerUseCase.invoke("Spieler", "Neu", rufname = null, isLocal = true) }
        coVerify(exactly = 0) { syncPlayersUseCase.invoke() }
        coVerify(exactly = 1) { repository.addPlayerToTournament(1L, 99L) }
        coVerify(exactly = 0) { syncService.triggerSync(any()) }
    }

    @Test
    fun `addNewPlayer and addExistingPlayer in standalone offline mode never sync even when server credentials exist`() = runTest {
        val p1 = Player(1, "Schmidt", "Bob")
        val tournament = Tournament(1, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1), isLocalOnly = false)
        val syncService = mockk<TournamentSyncService>(relaxed = true)
        every { syncService.syncStatus } returns MutableStateFlow(SyncStatus.SYNCED)
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>(relaxed = true)
        every { settingsRepo.standaloneOfflineMode } returns flowOf(true)
        every { settingsRepo.isServerConfigured } returns flowOf(true)
        every { settingsRepo.showDetailedSyncIndicators } returns flowOf(true)
        every { settingsRepo.useShortPlayerNames } returns flowOf(true)
        every { settingsRepo.preferRufnameAsShortName } returns flowOf(true)

        val addPlayerUseCase = mockk<AddPlayerUseCase>()
        val syncPlayersUseCase = mockk<SyncPlayersUseCase>(relaxed = true)
        val createdPlayer = Player(99L, "Lokal", "Gast", isLocal = true)

        coEvery { repository.observeTournament(1) } returns flowOf(tournament)
        coEvery { addPlayerUseCase.invoke("Gast", "Lokal", rufname = null, isLocal = true) } returns createdPlayer
        coEvery { repository.addPlayerToTournament(1L, any()) } returns Unit

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            tournamentSyncService = syncService,
            settingsRepository = settingsRepo,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )

        val state = viewModel.uiState.first { it.tournament != null }
        assertTrue(state.isStandaloneOffline)

        viewModel.addNewPlayer(vorname = "Gast", name = "Lokal", isLocal = false)
        viewModel.addExistingPlayer(2L)
        advanceUntilIdle()

        coVerify(exactly = 0) { syncService.checkInitialStatus(any()) }
        coVerify(exactly = 1) { addPlayerUseCase.invoke("Gast", "Lokal", rufname = null, isLocal = true) }
        coVerify(exactly = 0) { syncPlayersUseCase.invoke() }
        coVerify(exactly = 0) { syncService.triggerSync(any()) }
    }

    @Test
    fun `updatePlayer delegates to UpdatePlayerUseCase and invokes onSuccess`() = runTest {
        val p1 = Player(1L, "Alt", "Max", isLocal = false, remoteId = 11L)
        val tournament = Tournament(1L, GameMode.BLITZ_3_2, LocalDate.now(), 1, listOf(p1))
        val updatePlayerUseCase = mockk<UpdatePlayerUseCase>()
        coEvery { repository.observeTournament(1L) } returns flowOf(tournament)
        coEvery { updatePlayerUseCase.invoke(1L, "Maximilian", "Neu", "Max") } returns p1.copy(vorname = "Maximilian", name = "Neu", rufname = "Max", dirty = false)

        val viewModel = CrosstableViewModel(
            repository = repository,
            setGameResultUseCase = setGameResultUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            calculatePlayerPointsUseCase = calculatePlayerPointsUseCase,
            tournamentId = 1L,
            updatePlayerUseCase = updatePlayerUseCase
        )
        viewModel.uiState.first { it.tournament != null }

        var succeeded = false
        viewModel.updatePlayer(
            playerId = 1L,
            vorname = "Maximilian",
            name = "Neu",
            rufname = "Max",
            onSuccess = { succeeded = true }
        )
        advanceUntilIdle()

        assertTrue(succeeded)
        coVerify { updatePlayerUseCase.invoke(1L, "Maximilian", "Neu", "Max") }
    }
}
