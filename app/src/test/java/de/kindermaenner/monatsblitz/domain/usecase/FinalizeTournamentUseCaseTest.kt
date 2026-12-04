package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class FinalizeTournamentUseCaseTest {

    private val tournamentRepository = mockk<TournamentRepository>(relaxed = true)
    private val syncTournamentUseCase = mockk<SyncTournamentUseCase>(relaxed = true)
    private val syncGameResultsUseCase = mockk<SyncGameResultsUseCase>(relaxed = true)
    private val syncPlayersUseCase = mockk<SyncPlayersUseCase>(relaxed = true)
    private val createTournamentRankingsUseCase = mockk<CreateTournamentRankingsUseCase>(relaxed = true)
    private val createTournamentDumpUseCase = mockk<CreateTournamentDumpUseCase>(relaxed = true)

    private val useCase = FinalizeTournamentUseCase(
        tournamentRepository = tournamentRepository,
        syncTournamentUseCase = syncTournamentUseCase,
        syncGameResultsUseCase = syncGameResultsUseCase,
        syncPlayersUseCase = syncPlayersUseCase,
        createTournamentRankingsUseCase = createTournamentRankingsUseCase,
        createTournamentDumpUseCase = createTournamentDumpUseCase
    )

    @Test
    fun `constructor with default createTournamentRankingsUseCase initializes properly`() {
        val defaultUseCase = FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepository,
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGameResultsUseCase,
            syncPlayersUseCase = syncPlayersUseCase
        )
        assertNotNull(defaultUseCase)
    }

    @Test
    fun `invoke orchestrates sync, rankings calculation, and repository finalization`() = runTest {
        val tournamentId = 1L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList()
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        useCase(tournamentId)

        coVerifyOrder {
            tournamentRepository.getTournamentById(tournamentId)
            syncPlayersUseCase()
            syncTournamentUseCase()
            syncGameResultsUseCase()
            tournamentRepository.getTournamentById(tournamentId)
            createTournamentRankingsUseCase(tournament)
            tournamentRepository.submitResultsAndFinalize(tournamentId)
        }
    }

    @Test
    fun `invoke throws exception when tournament is not found initially`() = runTest {
        coEvery { tournamentRepository.getTournamentById(999L) } returns null

        try {
            useCase(999L)
            fail("Should throw IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("nicht gefunden") == true)
        }
        coVerify(exactly = 0) { syncPlayersUseCase() }
    }

    @Test
    fun `invoke throws exception when tournament is not found on second retrieval`() = runTest {
        val tournamentId = 1L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList()
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returnsMany listOf(tournament, null)

        try {
            useCase(tournamentId)
            fail("Should throw IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("nicht gefunden") == true)
        }
        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
    }

    @Test
    fun `invoke finalizes local-only tournament without syncing`() = runTest {
        val tournamentId = 5L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = true
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        useCase(tournamentId)

        coVerify { createTournamentRankingsUseCase(tournament) }
        coVerify { tournamentRepository.finalizeLocalTournament(tournamentId) }
        coVerify(exactly = 0) { syncPlayersUseCase() }
        coVerify(exactly = 0) { syncTournamentUseCase() }
        coVerify(exactly = 0) { syncGameResultsUseCase() }
        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
    }

    @Test
    fun `invoke with null sync use cases completes without throwing`() = runTest {
        val minimalUseCase = FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepository,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase
        )
        val tournamentId = 6L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        minimalUseCase(tournamentId)

        coVerify { tournamentRepository.submitResultsAndFinalize(tournamentId) }
    }

    @Test
    fun `invoke triggers tournament dump before finalization`() = runTest {
        val tournamentId = 10L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        useCase(tournamentId)

        coVerify(exactly = 1) { createTournamentDumpUseCase.invoke(tournamentId) }
    }

    @Test
    fun `invoke throws exception and blocks finalize when unsynced games remain`() = runTest {
        val tournamentId = 11L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament
        coEvery { tournamentRepository.getUnsyncedGamesCount(tournamentId) } returns 3

        try {
            useCase(tournamentId)
            fail("Should throw IllegalStateException because unsynced games exist")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("Nicht alle Partien") == true)
        }

        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
    }

    @Test
    fun `invoke retries sync when unsynced games detected and proceeds if resolved`() = runTest {
        val tournamentId = 12L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament
        coEvery { tournamentRepository.getUnsyncedGamesCount(tournamentId) } returnsMany listOf(2, 0)

        useCase(tournamentId)

        // syncGameResultsUseCase should be called initially and once more for retry
        coVerify(exactly = 2) { syncGameResultsUseCase.invoke() }
        coVerify(exactly = 1) { tournamentRepository.submitResultsAndFinalize(tournamentId) }
    }

    @Test
    fun `invoke still finalizes when backup dump returns failure`() = runTest {
        val tournamentId = 13L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament
        coEvery { createTournamentDumpUseCase.invoke(tournamentId) } returns Result.failure(RuntimeException("Disk full"))

        useCase(tournamentId)

        coVerify(exactly = 1) { createTournamentDumpUseCase.invoke(tournamentId) }
        coVerify(exactly = 1) { tournamentRepository.submitResultsAndFinalize(tournamentId) }
    }

    @Test
    fun `invoke blocks finalization when syncGameResultsUseCase is null and unsynced games exist`() = runTest {
        val minimalUseCase = FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepository,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase
        )
        val tournamentId = 14L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament
        coEvery { tournamentRepository.getUnsyncedGamesCount(tournamentId) } returns 2

        try {
            minimalUseCase(tournamentId)
            fail("Should throw IllegalStateException when unsynced games exist")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("2 ausstehend") == true)
        }

        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
    }

    @Test
    fun `invoke finalizes locally without server calls when standaloneOfflineMode is enabled`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>()
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns kotlinx.coroutines.flow.flowOf(true)
        val offlineUseCase = FinalizeTournamentUseCase(
            tournamentRepository = tournamentRepository,
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGameResultsUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            createTournamentRankingsUseCase = createTournamentRankingsUseCase,
            createTournamentDumpUseCase = createTournamentDumpUseCase,
            settingsRepository = settingsRepo
        )
        val tournamentId = 15L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            isLocalOnly = false
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        offlineUseCase(tournamentId)

        coVerify { createTournamentRankingsUseCase(tournament) }
        coVerify { tournamentRepository.finalizeLocalTournament(tournamentId) }
        coVerify(exactly = 0) { syncPlayersUseCase() }
        coVerify(exactly = 0) { syncTournamentUseCase() }
        coVerify(exactly = 0) { syncGameResultsUseCase() }
        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
    }

    @Test
    fun `invoke throws exception and blocks finalization when open games exist`() = runTest {
        val tournamentId = 16L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            games = mapOf(
                1L to de.kindermaenner.monatsblitz.domain.model.Game(1L, 1L, 2L, leg = 1, result = de.kindermaenner.monatsblitz.domain.model.GameResult.Win),
                2L to de.kindermaenner.monatsblitz.domain.model.Game(2L, 1L, 3L, leg = 1, result = de.kindermaenner.monatsblitz.domain.model.GameResult.Open)
            )
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        try {
            useCase(tournamentId)
            fail("Should throw IllegalStateException when open games exist")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("1 Partien offen") == true)
        }

        coVerify(exactly = 0) { createTournamentDumpUseCase.invoke(any()) }
        coVerify(exactly = 0) { syncPlayersUseCase() }
        coVerify(exactly = 0) { tournamentRepository.submitResultsAndFinalize(any()) }
        coVerify(exactly = 0) { tournamentRepository.finalizeLocalTournament(any()) }
    }

    @Test
    fun `invoke ignores open games from inactive rounds exceeding tournament rounds`() = runTest {
        val tournamentId = 17L
        val tournament = Tournament(
            id = tournamentId,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            games = mapOf(
                1L to de.kindermaenner.monatsblitz.domain.model.Game(1L, 1L, 2L, leg = 1, result = de.kindermaenner.monatsblitz.domain.model.GameResult.Win),
                2L to de.kindermaenner.monatsblitz.domain.model.Game(2L, 1L, 2L, leg = 2, result = de.kindermaenner.monatsblitz.domain.model.GameResult.Open)
            )
        )
        coEvery { tournamentRepository.getTournamentById(tournamentId) } returns tournament

        useCase(tournamentId)

        coVerify(exactly = 1) { tournamentRepository.submitResultsAndFinalize(tournamentId) }
    }
}

