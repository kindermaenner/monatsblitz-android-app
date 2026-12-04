package de.kindermaenner.monatsblitz.ui.ranking

import de.kindermaenner.monatsblitz.domain.model.Game
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.SyncStatus
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.TournamentRankingItem
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService
import de.kindermaenner.monatsblitz.domain.usecase.FinalizeTournamentUseCase
import de.kindermaenner.monatsblitz.util.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class RankingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tournamentRepository = mockk<TournamentRepository>()

    @Before
    fun setup() {
        mockkStatic(android.util.Log::class)
        every { android.util.Log.i(any(), any()) } returns 0
        every { android.util.Log.e(any(), any()) } returns 0
        every { android.util.Log.e(any(), any(), any()) } returns 0
        every { tournamentRepository.observeTournament(any()) } returns flowOf(null)
    }

    @Test
    fun `init should load and map ranking data correctly`() = runTest {
        val tournamentId = 100L
        val rankingItems = listOf(
            TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 2.5, rank = 1),
            TournamentRankingItem(playerId = 2, name = "Bob Mueller", points = 1.0, rank = 2)
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository)

        val state = viewModel.uiState.value
        assertTrue(state is RankingUiState.Ready)
        val rows = (state as RankingUiState.Ready).rows
        assertEquals(2, rows.size)

        assertEquals(1L, rows[0].playerId)
        assertEquals("Alice Meier", rows[0].name)
        assertEquals(2.5, rows[0].points, 0.0)
        assertEquals(1, rows[0].rank)

        assertEquals(2L, rows[1].playerId)
        assertEquals("Bob Mueller", rows[1].name)
        assertEquals(1.0, rows[1].points, 0.0)
        assertEquals(2, rows[1].rank)
    }

    @Test
    fun `finalizeTournament should update state to isFinalized when successful`() = runTest {
        val tournamentId = 100L
        val finalizeTournamentUseCase = mockk<FinalizeTournamentUseCase>()
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 2.5, rank = 1))

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        coEvery { finalizeTournamentUseCase(tournamentId) } returns Unit

        val viewModel = RankingViewModel(tournamentId, tournamentRepository, finalizeTournamentUseCase)

        viewModel.finalizeTournament()

        val state = viewModel.uiState.value
        assertTrue(state is RankingUiState.Ready)
        val ready = state as RankingUiState.Ready
        assertTrue("isFinalized should be true", ready.isFinalized)
        assertEquals(false, ready.isFinalizing)
        assertEquals(null, ready.finalizeError)
    }

    @Test
    fun `finalizeTournament should update state with error message when failed`() = runTest {
        val tournamentId = 100L
        val finalizeTournamentUseCase = mockk<FinalizeTournamentUseCase>()
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 2.5, rank = 1))

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        coEvery { finalizeTournamentUseCase(tournamentId) } throws RuntimeException("Verbindungsfehler")

        val viewModel = RankingViewModel(tournamentId, tournamentRepository, finalizeTournamentUseCase)

        viewModel.finalizeTournament()

        val state = viewModel.uiState.value
        assertTrue(state is RankingUiState.Ready)
        val ready = state as RankingUiState.Ready
        assertEquals(false, ready.isFinalized)
        assertEquals(false, ready.isFinalizing)
        assertEquals("Verbindungsfehler", ready.finalizeError)

        viewModel.clearFinalizeError()
        val cleared = viewModel.uiState.value as RankingUiState.Ready
        assertEquals(null, cleared.finalizeError)
    }

    @Test
    fun `finalizeTournament should set error when finalizeTournamentUseCase is null`() = runTest {
        val tournamentId = 100L
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 2.5, rank = 1))

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository, finalizeTournamentUseCase = null)

        viewModel.finalizeTournament()

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertEquals("Finalisierung nicht konfiguriert", state.finalizeError)
    }

    @Test
    fun `observeTournament calculates openGamesCount correctly`() = runTest {
        val tournamentId = 100L
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 1.0, rank = 1))
        val p1 = Player(1, "A", "A")
        val p2 = Player(2, "B", "B")
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.now(),
            rounds = 1,
            players = listOf(p1, p2),
            games = mapOf(
                1L to Game(1L, 1L, 2L, 1, GameResult.Open)
            )
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository)

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertEquals(1, state.openGamesCount)
    }

    @Test
    fun `isReadOnly is true when syncStatus is FINALIZED`() = runTest {
        val tournamentId = 100L
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 1.0, rank = 1))
        val syncService = mockk<TournamentSyncService>(relaxed = true)

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { syncService.syncStatus } returns MutableStateFlow(SyncStatus.FINALIZED)

        val viewModel = RankingViewModel(
            tournamentId = tournamentId,
            tournamentRepository = tournamentRepository,
            tournamentSyncService = syncService
        )

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertTrue(state.isReadOnly)
    }

    @Test
    fun `ranking rows append (z) suffix to withdrawn players`() = runTest {
        val tournamentId = 100L
        val rankingItems = listOf(
            TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 1.0, rank = 1),
            TournamentRankingItem(playerId = 2, name = "Bob Mueller", points = 0.5, rank = 2)
        )
        val p1 = Player(1, "Meier", "Alice")
        val p2 = Player(2, "Mueller", "Bob")
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.now(),
            rounds = 1,
            players = listOf(p1, p2),
            withdrawnPlayerIds = setOf(2L)
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository)

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertEquals("Alice", state.rows[0].name)
        assertEquals("Bob (z)", state.rows[1].name)
    }

    @Test
    fun `finalizeTournament should do nothing when openGamesCount is greater than 0`() = runTest {
        val tournamentId = 100L
        val finalizeTournamentUseCase = mockk<FinalizeTournamentUseCase>()
        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 2.5, rank = 1))
        val p1 = Player(1, "A", "A")
        val p2 = Player(2, "B", "B")
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.now(),
            rounds = 1,
            players = listOf(p1, p2),
            games = mapOf(
                1L to Game(1L, 1L, 2L, 1, GameResult.Open)
            )
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository, finalizeTournamentUseCase)

        viewModel.finalizeTournament()

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertEquals(false, state.isFinalized)
        assertEquals(false, state.isFinalizing)
        io.mockk.coVerify(exactly = 0) { finalizeTournamentUseCase(any()) }
    }

    @Test
    fun `openGamesCount ignores open games with leg exceeding tournament rounds`() = runTest {
        val tournamentId = 200L
        val rankingItems = listOf(
            TournamentRankingItem(playerId = 1L, name = "Anna Berg", points = 1.0, rank = 1),
            TournamentRankingItem(playerId = 2L, name = "Lukas Wolf", points = 0.0, rank = 2)
        )
        val p1 = Player(1L, "Berg", "Anna")
        val p2 = Player(2L, "Wolf", "Lukas")
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = listOf(p1, p2),
            games = mapOf(
                1L to Game(1L, 1L, 2L, leg = 1, result = GameResult.Win),
                2L to Game(2L, 1L, 2L, leg = 2, result = GameResult.Open)
            )
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository)

        val state = viewModel.uiState.value as RankingUiState.Ready
        assertEquals(0, state.openGamesCount)
    }

    @Test
    fun `ranking rows disambiguate colliding forenames, preserve nicknames, and keep (z) on withdrawn players`() = runTest {
        val tournamentId = 201L
        val p1 = Player(10L, "Berger", "Andreas", rufname = "Andy")
        val p2 = Player(20L, "Weber", "Thomas")
        val p3 = Player(30L, "Bauer", "Thomas")
        val rankingItems = listOf(
            TournamentRankingItem(playerId = 10L, name = "Andreas Berger", points = 2.0, rank = 1),
            TournamentRankingItem(playerId = 20L, name = "Thomas Weber", points = 1.0, rank = 2),
            TournamentRankingItem(playerId = 30L, name = "Thomas Bauer (z)", points = 0.0, rank = 3)
        )
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = listOf(p1, p2, p3),
            withdrawnPlayerIds = setOf(30L)
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository)

        val rows = (viewModel.uiState.value as RankingUiState.Ready).rows
        assertEquals(listOf(10L, 20L, 30L), rows.map { it.playerId })
        assertEquals(listOf("Andy", "Thomas W.", "Thomas B. (z)"), rows.map { it.name })
    }

    @Test
    fun `rapid double-tap on finalizeTournament executes finalizeTournamentUseCase only once`() = runTest {
        val tournamentId = 300L
        val finalizeTournamentUseCase = mockk<FinalizeTournamentUseCase>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        io.mockk.coEvery { finalizeTournamentUseCase(tournamentId) } coAnswers { gate.await() }

        val rankingItems = listOf(TournamentRankingItem(playerId = 1, name = "Alice Meier", points = 1.0, rank = 1))
        val p1 = Player(1, "Meier", "Alice")
        val p2 = Player(2, "Mueller", "Bob")
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = listOf(p1, p2),
            games = mapOf(1L to Game(1L, 1L, 2L, 1, GameResult.Win))
        )

        every { tournamentRepository.observeTournamentRanking(tournamentId) } returns flowOf(rankingItems)
        every { tournamentRepository.observeTournament(tournamentId) } returns flowOf(tournament)

        val viewModel = RankingViewModel(tournamentId, tournamentRepository, finalizeTournamentUseCase)

        // Rapid double-tap while first finalization is still in flight
        viewModel.finalizeTournament()
        viewModel.finalizeTournament()

        assertTrue((viewModel.uiState.value as RankingUiState.Ready).isFinalizing)

        gate.complete(Unit)

        val finalState = viewModel.uiState.value as RankingUiState.Ready
        assertEquals(false, finalState.isFinalizing)
        assertTrue(finalState.isFinalized)
        io.mockk.coVerify(exactly = 1) { finalizeTournamentUseCase(tournamentId) }
    }
}

