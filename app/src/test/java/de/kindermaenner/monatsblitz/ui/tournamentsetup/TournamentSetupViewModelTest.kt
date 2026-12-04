package de.kindermaenner.monatsblitz.ui.tournamentsetup

import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.ModePreselectionType
import de.kindermaenner.monatsblitz.domain.model.PlayerFilterMode
import de.kindermaenner.monatsblitz.domain.repository.ModeRepository
import java.time.LocalDate
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.PlayerSortField
import de.kindermaenner.monatsblitz.domain.model.PlayerSortOrder
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import de.kindermaenner.monatsblitz.domain.repository.RemoteOpenTournamentInfo
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentUseCase
import de.kindermaenner.monatsblitz.domain.usecase.DeletePlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.UpdatePlayerUseCase
import de.kindermaenner.monatsblitz.util.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@kotlinx.coroutines.ExperimentalCoroutinesApi
class TournamentSetupViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playerRepository = mockk<PlayerRepository>()
    private val createTournamentUseCase = mockk<CreateTournamentUseCase>()
    private val addPlayerUseCase = mockk<AddPlayerUseCase>()
    private val syncPlayersUseCase = mockk<SyncPlayersUseCase>(relaxed = true)
    private val settingsRepository = mockk<SettingsRepository>(relaxed = true)

    @org.junit.Before
    fun setUp() {
        coEvery { settingsRepository.isServerConfigured() } returns true
        coEvery { settingsRepository.isServerConfigured } returns flowOf(true)
        coEvery { settingsRepository.isConfigured() } returns true
        coEvery { settingsRepository.isConfigured } returns flowOf(true)
        coEvery { settingsRepository.standaloneOfflineMode } returns flowOf(false)
        coEvery { settingsRepository.showDetailedSyncIndicators } returns flowOf(true)
        coEvery { settingsRepository.playerSortField } returns flowOf(PlayerSortField.LAST_NAME)
        coEvery { settingsRepository.playerSortOrder } returns flowOf(PlayerSortOrder.ASCENDING)
    }

    @Test
    fun `initial state loads players from repository`() = runTest {
        val players = listOf(Player(1, "N", "V"))
        coEvery { playerRepository.observePlayers() } returns flowOf(players)

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        assertEquals(players, viewModel.uiState.value.players)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `togglePlayer updates selected ids`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        viewModel.togglePlayer(1L)
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(1L))

        viewModel.togglePlayer(1L)
        assertFalse(viewModel.uiState.value.selectedPlayerIds.contains(1L))
    }

    @Test
    fun `search query and filter updates state`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        viewModel.onSearchQueryChanged("Müller")
        assertEquals("Müller", viewModel.uiState.value.searchQuery)

        viewModel.onShowOnlySelectedChanged(true)
        assertTrue(viewModel.uiState.value.showOnlySelected)
        assertEquals(PlayerFilterMode.SELECTED, viewModel.uiState.value.playerFilterMode)

        viewModel.setPlayerFilterMode(PlayerFilterMode.ALL)
        assertEquals(PlayerFilterMode.ALL, viewModel.uiState.value.playerFilterMode)
        assertFalse(viewModel.uiState.value.showOnlySelected)

        viewModel.setPlayerFilterMode(PlayerFilterMode.ACTIVE)
        assertEquals(PlayerFilterMode.ACTIVE, viewModel.uiState.value.playerFilterMode)
        assertFalse(viewModel.uiState.value.showOnlySelected)

        viewModel.onPlayerChecked(1L, true)
        viewModel.onPlayerChecked(2L, true)
        assertEquals(2, viewModel.uiState.value.selectedPlayerIds.size)

        viewModel.clearSelectedPlayers()
        assertTrue(viewModel.uiState.value.selectedPlayerIds.isEmpty())
    }

    @Test
    fun `matchesPlayerSearch handles umlauts seamlessly`() {
        val player1 = Player(1, "Mühe", "Jörn")
        val player2 = Player(2, "Müller", "Anna")
        val player3 = Player(3, "Weiß", "Stefan")

        // Jörn Mühe matches with or without umlauts
        assertTrue(matchesPlayerSearch(player1, "Jörn"))
        assertTrue(matchesPlayerSearch(player1, "Joern"))
        assertTrue(matchesPlayerSearch(player1, "Jorn"))
        assertTrue(matchesPlayerSearch(player1, "Mühe"))
        assertTrue(matchesPlayerSearch(player1, "Muehe"))
        assertTrue(matchesPlayerSearch(player1, "Muhe"))

        // Müller matches
        assertTrue(matchesPlayerSearch(player2, "Müller"))
        assertTrue(matchesPlayerSearch(player2, "Mueller"))
        assertTrue(matchesPlayerSearch(player2, "Muller"))

        // Weiß matches
        assertTrue(matchesPlayerSearch(player3, "Weiß"))
        assertTrue(matchesPlayerSearch(player3, "Weiss"))
    }

    @Test
    fun `createTournament calls usecase with selected players`() = runTest {
        val p1 = Player(1, "A", "A")
        val p2 = Player(2, "B", "B")
        val mockTournament = mockk<de.kindermaenner.monatsblitz.domain.model.Tournament>()
        io.mockk.every { mockTournament.id } returns 123L
        
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))
        coEvery { createTournamentUseCase(any(), any(), any(), any()) } returns mockTournament

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.togglePlayer(1L)
        viewModel.onModeChanged(GameMode.BLITZ_5_0)
        
        viewModel.createTournament()

        coVerify { createTournamentUseCase(
            players = listOf(p1),
            mode = GameMode.BLITZ_5_0,
            date = any(),
            rounds = 1
        ) }
    }

    @Test
    fun `onDateChanged updates selectedDate and is passed to createTournament`() = runTest {
        val p1 = Player(1, "A", "A")
        val mockTournament = mockk<Tournament>()
        io.mockk.every { mockTournament.id } returns 456L

        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery { createTournamentUseCase(any(), any(), any(), any()) } returns mockTournament

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.togglePlayer(1L)
        viewModel.onModeChanged(GameMode.BLITZ_5_0)

        val customDate = LocalDate.of(2025, 11, 15)
        viewModel.onDateChanged(customDate)

        assertEquals(customDate, viewModel.uiState.value.selectedDate)

        viewModel.createTournament()

        coVerify { createTournamentUseCase(
            players = listOf(p1),
            mode = any(),
            date = customDate,
            rounds = any()
        ) }
    }

    @Test
    fun `addNewPlayer success selects new player, closes dialog, and clears fields`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val newPlayer = Player(99L, "Mustermann", "Max")
        coEvery { addPlayerUseCase("Max", "Mustermann") } returns newPlayer

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.onShowAddPlayerDialog(true)
        viewModel.onNewPlayerNameChanged("Max", "Mustermann")

        viewModel.addNewPlayer()

        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(99L))
        assertFalse(viewModel.uiState.value.showAddPlayerDialog)
        assertEquals("", viewModel.uiState.value.newPlayerVorname)
        assertEquals("", viewModel.uiState.value.newPlayerName)
        assertEquals(null, viewModel.uiState.value.addPlayerError)
    }

    @Test
    fun `addNewPlayer duplicate sets addPlayerError and leaves dialog open`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val errorMessage = "Ein Spieler mit dem Namen 'Max Mustermann' existiert bereits."
        coEvery { addPlayerUseCase("Max", "Mustermann") } throws IllegalArgumentException(errorMessage)

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.onShowAddPlayerDialog(true)
        viewModel.onNewPlayerNameChanged("Max", "Mustermann")

        viewModel.addNewPlayer()

        assertTrue(viewModel.uiState.value.showAddPlayerDialog)
        assertEquals(errorMessage, viewModel.uiState.value.addPlayerError)
        assertFalse(viewModel.uiState.value.selectedPlayerIds.contains(99L))

        // Typing again clears error
        viewModel.onNewPlayerNameChanged("Maxi", "Mustermann")
        assertEquals(null, viewModel.uiState.value.addPlayerError)
    }

    @Test
    fun `addNewPlayer with blank input does nothing`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.onNewPlayerNameChanged("", "   ")

        viewModel.addNewPlayer()

        coVerify(exactly = 0) { addPlayerUseCase(any(), any()) }
    }

    @Test
    fun `createTournament with doubleRound enables 2 rounds`() = runTest {
        val p1 = Player(1, "A", "A")
        val mockTournament = mockk<de.kindermaenner.monatsblitz.domain.model.Tournament>()
        io.mockk.every { mockTournament.id } returns 123L

        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery { createTournamentUseCase(any(), any(), any(), any()) } returns mockTournament

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.onPlayerChecked(1L, true)
        viewModel.onModeChanged(GameMode.BLITZ_3_2)
        viewModel.onDoubleRoundChanged(true)

        viewModel.createTournament()

        coVerify { createTournamentUseCase(
            players = listOf(p1),
            mode = GameMode.BLITZ_3_2,
            date = any(),
            rounds = 2
        ) }
    }

    @Test
    fun `onPlayerChecked with false removes player`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        viewModel.onPlayerChecked(1L, true)
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(1L))

        viewModel.onPlayerChecked(1L, false)
        assertFalse(viewModel.uiState.value.selectedPlayerIds.contains(1L))
    }

    @Test
    fun `aborting setup before starting tournament does not create any entries in DB`() = runTest {
        val p1 = Player(1, "A", "A")
        val p2 = Player(2, "B", "B")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        // User selects players, changes mode and rounds, then aborts/clears before pressing Start
        viewModel.onPlayerChecked(1L, true)
        viewModel.onPlayerChecked(2L, true)
        viewModel.onModeChanged(GameMode.BLITZ_5_0)
        viewModel.onDoubleRoundChanged(true)
        viewModel.clearSelectedPlayers()

        assertTrue(viewModel.uiState.value.selectedPlayerIds.isEmpty())
        coVerify(exactly = 0) { createTournamentUseCase(any(), any(), any(), any()) }
    }

    @Test
    fun `syncPlayers executes syncPlayersUseCase and resets syncing state`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepository
        )

        viewModel.syncPlayers()

        coVerify(exactly = 1) { syncPlayersUseCase.invoke() }
        assertFalse(viewModel.uiState.value.isSyncingPlayers)
    }

    @Test
    fun `addNewPlayer triggers background sync on success`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val newPlayer = Player(42L, "Mustermann", "Erika")
        coEvery { addPlayerUseCase("Erika", "Mustermann") } returns newPlayer

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepository
        )
        viewModel.onShowAddPlayerDialog(true)
        viewModel.onNewPlayerNameChanged("Erika", "Mustermann")

        viewModel.addNewPlayer()

        coVerify(exactly = 1) { syncPlayersUseCase.invoke() }
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(42L))
    }

    @Test
    fun `settingsRepository observes showDetailedSyncIndicators`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val syncIndicatorsFlow = MutableStateFlow(true)
        coEvery { settingsRepository.showDetailedSyncIndicators } returns syncIndicatorsFlow

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepository
        )

        assertTrue(viewModel.uiState.value.showDetailedSyncIndicators)

        syncIndicatorsFlow.value = false
        assertFalse(viewModel.uiState.value.showDetailedSyncIndicators)
    }

    @Test
    fun `players are sorted by first name ascending by default and can be toggled`() = runTest {
        val p1 = Player(1, "Mueller", "Alice")
        val p2 = Player(2, "Meier", "Bob")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)

        // Default: First name ascending -> Alice (p1), Bob (p2)
        assertEquals(listOf(p1, p2), viewModel.uiState.value.players)
        assertEquals(PlayerSortField.FIRST_NAME, viewModel.uiState.value.sortField)
        assertEquals(PlayerSortOrder.ASCENDING, viewModel.uiState.value.sortOrder)

        // Toggle sort order -> Descending: Bob (p2), Alice (p1)
        viewModel.toggleSortOrder()
        assertEquals(listOf(p2, p1), viewModel.uiState.value.players)
        assertEquals(PlayerSortOrder.DESCENDING, viewModel.uiState.value.sortOrder)

        // Toggle sort field -> Last name descending: Mueller (p1), Meier (p2)
        viewModel.toggleSortField()
        assertEquals(listOf(p1, p2), viewModel.uiState.value.players)
        assertEquals(PlayerSortField.LAST_NAME, viewModel.uiState.value.sortField)

        // Toggle order -> Last name ascending: Meier (p2), Mueller (p1)
        viewModel.toggleSortOrder()
        assertEquals(listOf(p2, p1), viewModel.uiState.value.players)
        assertEquals(PlayerSortOrder.ASCENDING, viewModel.uiState.value.sortOrder)
    }

    @Test
    fun `shows remote open tournament dialog when remote tournament found and autoAdopt disabled`() = runTest {
        val players = listOf(Player(1, "N", "V"))
        coEvery { playerRepository.observePlayers() } returns flowOf(players)
        val tournamentRepo = mockk<TournamentRepository>()
        val remoteInfo = RemoteOpenTournamentInfo(id = 10, date = "2026-10-21", mode = "3+2", roundCount = 1, playerCount = 6)
        coEvery { tournamentRepo.getRemoteOpenTournament() } returns remoteInfo
        coEvery { settingsRepository.autoAdoptOpenTournament } returns flowOf(false)

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase,
            settingsRepository,
            tournamentRepo
        )
        advanceUntilIdle()

        assertEquals(remoteInfo, viewModel.uiState.value.remoteOpenTournament)

        viewModel.dismissRemoteTournamentDialog()
        assertEquals(null, viewModel.uiState.value.remoteOpenTournament)
        assertEquals(false, viewModel.uiState.value.isCheckingForOpenTournament)
    }

    @Test
    fun `adoptRemoteTournament triggers repository and emits navigation`() = runTest {
        val players = listOf(Player(1, "N", "V"))
        coEvery { playerRepository.observePlayers() } returns flowOf(players)
        val tournamentRepo = mockk<TournamentRepository>()
        val remoteInfo = RemoteOpenTournamentInfo(id = 10, date = "2026-10-21", mode = "3+2", roundCount = 1, playerCount = 6)
        coEvery { tournamentRepo.getRemoteOpenTournament() } returns remoteInfo
        coEvery { tournamentRepo.adoptRemoteTournament(10) } returns 42L
        coEvery { settingsRepository.autoAdoptOpenTournament } returns flowOf(false)

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase,
            settingsRepository,
            tournamentRepo
        )
        advanceUntilIdle()

        var navigatedId: Long? = null
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            viewModel.navigationEffect.collect { navigatedId = it }
        }

        viewModel.adoptRemoteTournament()
        advanceUntilIdle()
        assertEquals(42L, navigatedId)
    }

    @Test
    fun `adoptRemoteTournament keeps loading state and message when players flow emits during adoption`() = runTest {
        val playersFlow = MutableSharedFlow<List<Player>>(replay = 1)
        playersFlow.emit(listOf(Player(1, "N", "V")))
        coEvery { playerRepository.observePlayers() } returns playersFlow

        val tournamentRepo = mockk<TournamentRepository>()
        val remoteInfo = RemoteOpenTournamentInfo(id = 10, date = "2026-10-21", mode = "3+2", roundCount = 1, playerCount = 6)
        coEvery { tournamentRepo.getRemoteOpenTournament() } returns remoteInfo
        coEvery { settingsRepository.autoAdoptOpenTournament } returns flowOf(false)

        val adoptStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val canCompleteAdopt = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { tournamentRepo.adoptRemoteTournament(10) } coAnswers {
            adoptStarted.complete(Unit)
            canCompleteAdopt.await()
            42L
        }

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase,
            settingsRepository,
            tournamentRepo
        )
        advanceUntilIdle()

        viewModel.adoptRemoteTournament()
        adoptStarted.await()

        // Verify loading state is active
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals("Turnierdaten werden vom Server geladen…", viewModel.uiState.value.loadingMessage)

        // Simulate syncPlayersUseCase causing observePlayers to emit updated players
        playersFlow.emit(listOf(Player(1, "N", "V"), Player(2, "Neu", "Spieler")))
        testScheduler.runCurrent()

        // Crucial check: isLoading and loadingMessage must not be reset by observePlayers!
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals("Turnierdaten werden vom Server geladen…", viewModel.uiState.value.loadingMessage)

        canCompleteAdopt.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `preselection fixed mode selects configured mode`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val settings = mockk<SettingsRepository>(relaxed = true)
        coEvery { settings.modePreselectionType } returns flowOf(ModePreselectionType.FIXED)
        coEvery { settings.fixedMode } returns flowOf("5+0")

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settings
        )
        advanceUntilIdle()

        assertEquals("5+0", viewModel.uiState.value.selectedMode?.name)
    }

    @Test
    fun `preselection rotation mode calculates next mode and skips one-shots`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val settings = mockk<SettingsRepository>(relaxed = true)
        coEvery { settings.modePreselectionType } returns flowOf(ModePreselectionType.ROTATION)
        coEvery { settings.rotationModes } returns flowOf(listOf("3+2", "5+0"))

        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        // Last tournament was a one-shot ("Jubilaeumsblitz"), before that was "3+2"
        coEvery { tournamentRepo.getRecentTournamentModes() } returns listOf("Jubilaeumsblitz", "3+2", "5+0")

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settings,
            tournamentRepository = tournamentRepo
        )
        advanceUntilIdle()

        assertEquals("5+0", viewModel.uiState.value.selectedMode?.name)
    }

    @Test
    fun `add new mode permanent workflow shows confirm dialog and saves to repository`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val modeRepo = mockk<ModeRepository>(relaxed = true)
        val createdMode = GameMode(id = 10L, remoteId = 100L, name = "10+0")
        coEvery { modeRepo.observeModes() } returns flowOf(listOf(GameMode.BLITZ_3_2, GameMode.BLITZ_5_0))
        coEvery { modeRepo.createMode("10+0", permanent = true) } returns createdMode

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            modeRepository = modeRepo
        )
        advanceUntilIdle()

        viewModel.onShowAddModeDialog(true)
        viewModel.onNewModeNameChanged("10+0")
        viewModel.onNewModePermanentChanged(true)
        viewModel.onConfirmAddMode()

        // Confirmation dialog is shown
        assertTrue(viewModel.uiState.value.showConfirmAddModeDialog)

        // Confirm
        viewModel.executeAddMode(permanent = true)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showConfirmAddModeDialog)
        assertFalse(viewModel.uiState.value.showAddModeDialog)
        assertEquals("10+0", viewModel.uiState.value.selectedMode?.name)
        coVerify { modeRepo.createMode("10+0", permanent = true) }
    }

    @Test
    fun `add new mode one-shot workflow sets selectedMode directly without confirm dialog`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val modeRepo = mockk<ModeRepository>(relaxed = true)

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            modeRepository = modeRepo
        )
        advanceUntilIdle()

        viewModel.onShowAddModeDialog(true)
        viewModel.onNewModeNameChanged("Jubilaeumsblitz")
        viewModel.onNewModePermanentChanged(false)
        viewModel.onConfirmAddMode()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showConfirmAddModeDialog)
        assertFalse(viewModel.uiState.value.showAddModeDialog)
        assertEquals("Jubilaeumsblitz", viewModel.uiState.value.selectedMode?.name)
        coVerify(exactly = 0) { modeRepo.createMode(any(), any()) }
    }

    @Test
    fun `when standaloneOfflineMode is enabled, tournament setup defaults to local only`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        coEvery { settingsRepository.standaloneOfflineMode } returns flowOf(true)

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isStandaloneOffline)
        assertTrue(viewModel.uiState.value.isLocalOnly)
    }

    @Test
    fun `when settings change from offline to server configured, viewModel dynamically updates server state`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val offlineFlow = kotlinx.coroutines.flow.MutableStateFlow(true)
        val serverConfiguredFlow = kotlinx.coroutines.flow.MutableStateFlow(false)

        coEvery { settingsRepository.standaloneOfflineMode } returns offlineFlow
        coEvery { settingsRepository.isServerConfigured } returns serverConfiguredFlow

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        // Initially in offline mode
        assertTrue(viewModel.uiState.value.isStandaloneOffline)
        assertFalse(viewModel.uiState.value.isServerConfigured)
        assertTrue(viewModel.uiState.value.isLocalOnly)

        // User connects to server in settings
        serverConfiguredFlow.value = true
        offlineFlow.value = false
        advanceUntilIdle()

        // Automatically updated
        assertFalse(viewModel.uiState.value.isStandaloneOffline)
        assertTrue(viewModel.uiState.value.isServerConfigured)
        assertFalse(viewModel.uiState.value.isLocalOnly)
    }

    @Test
    fun `addNewPlayer in local mode does not trigger background sync`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        coEvery { settingsRepository.standaloneOfflineMode } returns flowOf(true)
        val localPlayer = Player(77L, "Baum", "Teddy", isLocal = true)
        coEvery { addPlayerUseCase("Teddy", "Baum", isLocal = true) } returns localPlayer

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.onShowAddPlayerDialog(true)
        viewModel.onNewPlayerNameChanged("Teddy", "Baum")
        viewModel.addNewPlayer()
        advanceUntilIdle()

        coVerify(exactly = 0) { syncPlayersUseCase.invoke() }
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(77L))
    }

    @Test
    fun `createTournament passes isLocalOnly to CreateTournamentUseCase`() = runTest {
        val p1 = Player(1, "A", "A")
        val mockTournament = mockk<Tournament>()
        io.mockk.every { mockTournament.id } returns 555L

        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery { createTournamentUseCase(any(), any(), any(), any(), isLocalOnly = true) } returns mockTournament

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        viewModel.onPlayerChecked(1L, true)
        viewModel.onModeChanged(GameMode.BLITZ_3_2)
        viewModel.onLocalOnlyChanged(true)

        viewModel.createTournament()

        coVerify { createTournamentUseCase(
            players = listOf(p1),
            mode = GameMode.BLITZ_3_2,
            date = any(),
            rounds = 1,
            isLocalOnly = true,
            countsForRanking = true,
            label = ""
        ) }
    }

    @Test
    fun `createTournament passes countsForRanking and tournamentLabel to CreateTournamentUseCase`() = runTest {
        val p1 = Player(1, "A", "A")
        val mockTournament = mockk<Tournament>()
        io.mockk.every { mockTournament.id } returns 555L

        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery {
            createTournamentUseCase(
                any(), any(), any(), any(),
                isLocalOnly = false,
                countsForRanking = false,
                label = "Gruppe B"
            )
        } returns mockTournament

        val viewModel = TournamentSetupViewModel(
            playerRepository,
            createTournamentUseCase,
            addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        viewModel.onPlayerChecked(1L, true)
        viewModel.onModeChanged(GameMode.BLITZ_3_2)
        viewModel.onCountsForRankingChanged(false)
        viewModel.onTournamentLabelChanged("Gruppe B")

        assertEquals(false, viewModel.uiState.value.countsForRanking)
        assertEquals("Gruppe B", viewModel.uiState.value.tournamentLabel)

        viewModel.createTournament()
        advanceUntilIdle()

        coVerify {
            createTournamentUseCase(
                players = listOf(p1),
                mode = GameMode.BLITZ_3_2,
                date = any(),
                rounds = 1,
                isLocalOnly = false,
                countsForRanking = false,
                label = "Gruppe B"
            )
        }
    }

    @Test
    fun `parallel tournament prompts confirmation and confirms creation`() = runTest {
        val p1 = Player(1, "A", "A")
        val mockTournament = mockk<Tournament>()
        io.mockk.every { mockTournament.id } returns 777L
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)

        val today = LocalDate.now()
        val openInfo = RemoteOpenTournamentInfo(
            id = 42,
            date = today.toString(),
            mode = "Blitz 5+0",
            roundCount = 1,
            playerCount = 8,
            dailyNumber = 1,
            label = "Hauptturnier",
            countsForRanking = true
        )
        coEvery { tournamentRepo.getRemoteOpenTournament() } returns openInfo
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery { createTournamentUseCase(any(), any(), any(), any(), any(), any(), any()) } returns mockTournament

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            tournamentRepository = tournamentRepo,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.onPlayerChecked(1L, true)
        viewModel.onModeChanged(GameMode.BLITZ_3_2)
        viewModel.onDateChanged(today)

        // Try creating tournament without confirming first
        viewModel.createTournament()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showConfirmParallelTournamentDialog)
        assertTrue(viewModel.uiState.value.parallelTournamentWarningText?.contains("Hauptturnier") == true)
        coVerify(exactly = 0) { createTournamentUseCase(any(), any(), any(), any(), any(), any(), any()) }

        // Dismiss dialog
        viewModel.dismissConfirmParallelDialog()
        assertFalse(viewModel.uiState.value.showConfirmParallelTournamentDialog)

        // Trigger again and confirm
        viewModel.createTournament()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showConfirmParallelTournamentDialog)

        viewModel.confirmCreateParallelTournament()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showConfirmParallelTournamentDialog)
        coVerify(exactly = 1) { createTournamentUseCase(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `setSortOrder and toggleSortOrder update state and persist to settingsRepository`() = runTest {
        val p1 = Player(1, "Mueller", "Alice")
        val p2 = Player(2, "Bauer", "Bob")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.setSortOrder(PlayerSortOrder.DESCENDING)
        advanceUntilIdle()
        assertEquals(PlayerSortOrder.DESCENDING, viewModel.uiState.value.sortOrder)
        coVerify { settingsRepository.setPlayerSortOrder(PlayerSortOrder.DESCENDING) }

        // calling same order does nothing
        viewModel.setSortOrder(PlayerSortOrder.DESCENDING)
        advanceUntilIdle()

        viewModel.toggleSortOrder()
        advanceUntilIdle()
        assertEquals(PlayerSortOrder.ASCENDING, viewModel.uiState.value.sortOrder)
        coVerify { settingsRepository.setPlayerSortOrder(PlayerSortOrder.ASCENDING) }
    }

    @Test
    fun `adoptRemoteTournament failure sets adoptError and stops loading`() = runTest {
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        val openInfo = RemoteOpenTournamentInfo(
            id = 42,
            date = "2026-11-07",
            mode = "Blitz 5+0",
            roundCount = 1,
            playerCount = 4,
            dailyNumber = 1
        )
        coEvery { tournamentRepo.adoptRemoteTournament(42) } throws RuntimeException("Network timeout")
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            tournamentRepository = tournamentRepo,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        // Manually trigger adopt with simulated remote tournament info
        viewModel.onModeChanged(GameMode.BLITZ_5_0)
        // Set remote tournament in state via dismiss then adopt flow
        viewModel.dismissRemoteTournamentDialog()
        assertFalse(viewModel.uiState.value.isCheckingForOpenTournament)

        // Directly invoke adopt when remote tournament is set
        val field = TournamentSetupViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        val stateFlow = field.get(viewModel) as MutableStateFlow<TournamentSetupUiState>
        stateFlow.value = stateFlow.value.copy(remoteOpenTournament = openInfo)

        viewModel.adoptRemoteTournament()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.adoptError?.contains("Network timeout") == true)

        viewModel.dismissRemoteTournamentDialog()
        assertEquals(null, viewModel.uiState.value.adoptError)
    }

    @Test
    fun `adoptRemoteTournament downloads tournament and emits navigation`() = runTest {
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        val openInfo = RemoteOpenTournamentInfo(
            id = 99,
            date = "2026-11-07",
            mode = "Blitz 3+2",
            roundCount = 1,
            playerCount = 6,
            dailyNumber = 1
        )
        coEvery { tournamentRepo.adoptRemoteTournament(99) } returns 888L
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        var navigatedTournamentId: Long? = null
        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            tournamentRepository = tournamentRepo,
            settingsRepository = settingsRepository
        )

        val navJob = launch {
            viewModel.navigationEffect.collect {
                navigatedTournamentId = it
            }
        }
        advanceUntilIdle()

        // Set remote tournament in state
        val field = TournamentSetupViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        val stateFlow = field.get(viewModel) as MutableStateFlow<TournamentSetupUiState>
        stateFlow.value = stateFlow.value.copy(remoteOpenTournament = openInfo)

        viewModel.adoptRemoteTournament()
        advanceUntilIdle()

        assertEquals(888L, navigatedTournamentId)
        coVerify { tournamentRepo.adoptRemoteTournament(99) }
        navJob.cancel()
    }

    @Test
    fun `executeAddMode creates mode and handles error`() = runTest {
        val modeRepo = mockk<ModeRepository>(relaxed = true)
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        coEvery { modeRepo.observeModes() } returns flowOf(emptyList())

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            modeRepository = modeRepo,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        // 1. Temporary mode
        viewModel.onShowAddModeDialog(true)
        viewModel.onNewModeNameChanged("Custom Rapid")
        viewModel.onNewModePermanentChanged(false)
        viewModel.executeAddMode(permanent = false)
        advanceUntilIdle()

        assertEquals("Custom Rapid", viewModel.uiState.value.selectedMode?.name)
        assertFalse(viewModel.uiState.value.showAddModeDialog)

        // 2. Permanent mode failure
        coEvery { modeRepo.createMode("10+0", permanent = true) } throws RuntimeException("Server-Fehler")
        viewModel.onNewModeNameChanged("10+0")
        viewModel.onNewModePermanentChanged(true)
        viewModel.executeAddMode(permanent = true)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.addModeError?.contains("Server-Fehler") == true)

        viewModel.onNewModeNameChanged("15+0")
        assertEquals(null, viewModel.uiState.value.addModeError)
    }

    @Test
    fun `syncPlayers triggers sync use cases`() = runTest {
        val syncModesUseCase = mockk<de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase>(relaxed = true)
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            syncModesUseCase = syncModesUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.syncPlayers()
        advanceUntilIdle()

        coVerify { syncPlayersUseCase.invoke() }
        coVerify { syncModesUseCase.invoke() }
    }

    @Test
    fun `createTournament handles unexpected exception from createTournamentUseCase and resets loading state`() = runTest {
        val p1 = Player(1, "Meier", "Alice")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1))
        coEvery { createTournamentUseCase(any(), any(), any(), any(), any(), any(), any()) } throws RuntimeException("SQLite disk error")

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.togglePlayer(1L)
        viewModel.onModeChanged(GameMode.BLITZ_3_2)

        var navigationEmitted = false
        val navJob = launch {
            viewModel.navigationEffect.collect {
                navigationEmitted = true
            }
        }

        viewModel.createTournament()
        advanceUntilIdle()

        assertFalse("Should not navigate when createTournament fails", navigationEmitted)
        assertFalse("isLoading must be reset to false", viewModel.uiState.value.isLoading)
        assertEquals("loadingMessage must be null", null, viewModel.uiState.value.loadingMessage)

        navJob.cancel()
    }

    @Test
    fun `determineNextRotationMode handles edge cases correctly`() {
        // Empty rotation modes list
        assertEquals("", determineNextRotationMode(emptyList(), listOf("3+2")))

        // Empty recent modes list
        assertEquals("3+2", determineNextRotationMode(listOf("3+2", "5+0"), emptyList()))

        // Last used mode not in rotation list
        assertEquals("3+2", determineNextRotationMode(listOf("3+2", "5+0"), listOf("10+0")))

        // Next mode in rotation
        assertEquals("5+0", determineNextRotationMode(listOf("3+2", "5+0"), listOf("3+2")))

        // Wrap around to start
        assertEquals("3+2", determineNextRotationMode(listOf("3+2", "5+0"), listOf("5+0")))
    }

    @Test
    fun `autoAdoptOpenTournament true adopts open tournament directly on startup without dialog`() = runTest {
        val openInfo = RemoteOpenTournamentInfo(
            id = 42,
            date = LocalDate.now().toString(),
            mode = "Blitz 5+0",
            roundCount = 1,
            playerCount = 8,
            dailyNumber = 1,
            label = "Herbstblitz",
            countsForRanking = true
        )
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        val adoptDeferred = kotlinx.coroutines.CompletableDeferred<Long>()
        coEvery { tournamentRepo.getRemoteOpenTournament() } returns openInfo
        coEvery { tournamentRepo.adoptRemoteTournament(42) } coAnswers { adoptDeferred.await() }
        coEvery { settingsRepository.autoAdoptOpenTournament } returns flowOf(true)
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        var navigatedId: Long? = null
        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            tournamentRepository = tournamentRepo,
            settingsRepository = settingsRepository
        )

        val navJob = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            viewModel.navigationEffect.collect {
                navigatedId = it
            }
        }
        adoptDeferred.complete(100L)
        advanceUntilIdle()

        assertEquals(100L, navigatedId)
        assertNull(viewModel.uiState.value.remoteOpenTournament)
        assertFalse(viewModel.uiState.value.isCheckingForOpenTournament)

        navJob.cancel()
    }

    @Test
    fun `checkForRemoteOpenTournament resets loading state when getRemoteOpenTournament throws`() = runTest {
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        coEvery { tournamentRepo.getRemoteOpenTournament() } throws RuntimeException("Network timeout")
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            tournamentRepository = tournamentRepo,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isCheckingForOpenTournament)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.loadingMessage)
    }

    @Test
    fun `onNewPlayerIsLocalChanged updates uiState`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.onNewPlayerIsLocalChanged(true)
        assertTrue(viewModel.uiState.value.newPlayerIsLocal)

        viewModel.onNewPlayerIsLocalChanged(false)
        assertFalse(viewModel.uiState.value.newPlayerIsLocal)
    }

    @Test
    fun `toggleSortField toggles between last and first name and persists`() = runTest {
        val p1 = Player(1, "B", "A")
        val p2 = Player(2, "A", "B")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))
        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        // Initial sort field from setUp() is LAST_NAME
        assertEquals(PlayerSortField.LAST_NAME, viewModel.uiState.value.sortField)

        viewModel.toggleSortField()
        advanceUntilIdle()

        assertEquals(PlayerSortField.FIRST_NAME, viewModel.uiState.value.sortField)
        coVerify { settingsRepository.setPlayerSortField(PlayerSortField.FIRST_NAME) }

        viewModel.toggleSortField()
        advanceUntilIdle()

        assertEquals(PlayerSortField.LAST_NAME, viewModel.uiState.value.sortField)
        coVerify { settingsRepository.setPlayerSortField(PlayerSortField.LAST_NAME) }
    }

    @Test
    fun `addNewPlayer with rufname passes rufname to addPlayerUseCase`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        val newPlayer = Player(99, "Mustermann", "Max", rufname = "Mäxchen")
        coEvery { addPlayerUseCase.invoke(any(), any(), any(), any()) } returns newPlayer

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        viewModel.onNewPlayerNameChanged("Max", "Mustermann", "Mäxchen")
        viewModel.addNewPlayer()
        advanceUntilIdle()

        coVerify {
            addPlayerUseCase.invoke(
                vorname = "Max",
                name = "Mustermann",
                rufname = "Mäxchen",
                isLocal = any()
            )
        }
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(99L))
    }

    @Test
    fun `standalone offline mode with saved server credentials skips mode sync, remote open check, and manual sync`() = runTest {
        val tournamentRepo = mockk<TournamentRepository>(relaxed = true)
        val syncModesUseCase = mockk<de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase>(relaxed = true)
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())
        coEvery { settingsRepository.isServerConfigured } returns flowOf(true)
        coEvery { settingsRepository.standaloneOfflineMode } returns flowOf(true)

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepository,
            tournamentRepository = tournamentRepo,
            syncModesUseCase = syncModesUseCase
        )
        advanceUntilIdle()

        viewModel.syncPlayers()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isStandaloneOffline)
        assertTrue(viewModel.uiState.value.isLocalOnly)
        coVerify(exactly = 0) { syncModesUseCase.invoke() }
        coVerify(exactly = 0) { syncPlayersUseCase.invoke() }
        coVerify(exactly = 0) { tournamentRepo.getRemoteOpenTournament() }
    }

    @Test
    fun `canDeletePlayer allows local and unsynced players for everyone and online players only for admins online`() = runTest {
        val localPlayer = Player(1L, "Lokal", "Max", isLocal = true, remoteId = null)
        val unsyncedOnline = Player(2L, "Neu", "Anna", isLocal = false, remoteId = null)
        val syncedOnline = Player(3L, "Online", "Tom", isLocal = false, remoteId = 30L)
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(localPlayer, unsyncedOnline, syncedOnline))
        val maintenanceKeyFlow = MutableStateFlow("")
        coEvery { settingsRepository.maintenanceApiKey } returns maintenanceKeyFlow

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            settingsRepository = settingsRepository
        )
        advanceUntilIdle()

        assertTrue(viewModel.canDeletePlayer(localPlayer))
        assertTrue(viewModel.canDeletePlayer(unsyncedOnline))
        assertFalse(viewModel.canDeletePlayer(syncedOnline))

        maintenanceKeyFlow.value = "admin-key"
        advanceUntilIdle()

        assertTrue(viewModel.canDeletePlayer(syncedOnline))
    }

    @Test
    fun `confirmEditPlayer updates player and clears dialog state`() = runTest {
        val player = Player(5L, "Alt", "Max", rufname = "Mäx", isLocal = false, remoteId = 50L)
        val updateUseCase = mockk<UpdatePlayerUseCase>()
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(player))
        coEvery { updateUseCase.invoke(5L, "Maximilian", "Neu", "Max") } returns player.copy(vorname = "Maximilian", name = "Neu", rufname = "Max")

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            updatePlayerUseCase = updateUseCase
        )
        advanceUntilIdle()

        viewModel.onStartEditPlayer(player)
        assertEquals(player, viewModel.uiState.value.editingPlayer)
        viewModel.onEditPlayerVornameChanged("Maximilian")
        viewModel.onEditPlayerNameChanged("Neu")
        viewModel.onEditPlayerRufnameChanged("Max")

        viewModel.confirmEditPlayer()
        advanceUntilIdle()

        coVerify { updateUseCase.invoke(5L, "Maximilian", "Neu", "Max") }
        assertNull(viewModel.uiState.value.editingPlayer)
        assertNull(viewModel.uiState.value.editPlayerError)
    }

    @Test
    fun `confirmDeletePlayer removes player from selection and closes dialog`() = runTest {
        val localPlayer = Player(7L, "Lokal", "Lisa", isLocal = true)
        val deleteUseCase = mockk<DeletePlayerUseCase>()
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(localPlayer))
        coEvery { deleteUseCase.invoke(7L) } returns Unit

        val viewModel = TournamentSetupViewModel(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            deletePlayerUseCase = deleteUseCase
        )
        advanceUntilIdle()

        viewModel.onPlayerChecked(7L, true)
        assertTrue(viewModel.uiState.value.selectedPlayerIds.contains(7L))

        viewModel.onStartDeletePlayer(localPlayer)
        assertEquals(localPlayer, viewModel.uiState.value.deletingPlayer)

        viewModel.confirmDeletePlayer()
        advanceUntilIdle()

        coVerify { deleteUseCase.invoke(7L) }
        assertNull(viewModel.uiState.value.deletingPlayer)
        assertFalse(viewModel.uiState.value.selectedPlayerIds.contains(7L))
    }

    @Test
    fun `rapid double-tap on createTournament executes createTournamentUseCase only once`() = runTest {
        val p1 = Player(1L, "A", "Alice")
        val p2 = Player(2L, "B", "Bob")
        coEvery { playerRepository.observePlayers() } returns flowOf(listOf(p1, p2))

        val gate = kotlinx.coroutines.CompletableDeferred<Tournament>()
        coEvery { createTournamentUseCase.invoke(any(), any(), any(), any(), any(), any(), any()) } coAnswers { gate.await() }

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        advanceUntilIdle()

        viewModel.onModeChanged(GameMode.BLITZ_5_0)
        viewModel.onPlayerChecked(1L, true)
        viewModel.onPlayerChecked(2L, true)

        // Rapid double-tap while first creation is still in flight
        viewModel.createTournament()
        viewModel.createTournament()

        gate.complete(Tournament(id = 42L, mode = GameMode.BLITZ_5_0, date = LocalDate.now(), rounds = 1, players = listOf(p1, p2)))
        advanceUntilIdle()

        coVerify(exactly = 1) {
            createTournamentUseCase.invoke(any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `rapid double-tap on addNewPlayer executes addPlayerUseCase only once`() = runTest {
        coEvery { playerRepository.observePlayers() } returns flowOf(emptyList())

        val gate = kotlinx.coroutines.CompletableDeferred<Player>()
        coEvery { addPlayerUseCase.invoke("Max", "Mustermann", any(), any()) } coAnswers { gate.await() }

        val viewModel = TournamentSetupViewModel(playerRepository, createTournamentUseCase, addPlayerUseCase)
        advanceUntilIdle()

        viewModel.onShowAddPlayerDialog(true)
        viewModel.onNewPlayerNameChanged("Max", "Mustermann")

        // Rapid double-tap while first addNewPlayer is still suspended
        viewModel.addNewPlayer()
        viewModel.addNewPlayer()

        gate.complete(Player(99L, "Mustermann", "Max"))
        advanceUntilIdle()

        coVerify(exactly = 1) {
            addPlayerUseCase.invoke("Max", "Mustermann", any(), any())
        }
    }
}
