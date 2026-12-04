package de.kindermaenner.monatsblitz.ui.tournamentsetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.ModePreselectionType
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.PlayerFilterMode
import de.kindermaenner.monatsblitz.domain.model.PlayerSortField
import de.kindermaenner.monatsblitz.domain.model.PlayerSortOrder
import de.kindermaenner.monatsblitz.domain.repository.ModeRepository
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentUseCase
import de.kindermaenner.monatsblitz.domain.usecase.DeletePlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase
import de.kindermaenner.monatsblitz.domain.usecase.UpdatePlayerUseCase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

fun determineNextRotationMode(rotationModes: List<String>, recentModes: List<String>): String {
    if (rotationModes.isEmpty()) return ""
    val lastRotationMode = recentModes.firstOrNull { recent ->
        rotationModes.any { it.equals(recent, ignoreCase = true) }
    } ?: return rotationModes[0]

    val lastIndex = rotationModes.indexOfFirst { it.equals(lastRotationMode, ignoreCase = true) }
    if (lastIndex == -1) return rotationModes[0]
    return rotationModes[(lastIndex + 1) % rotationModes.size]
}

class TournamentSetupViewModel(
    private val playerRepository: PlayerRepository,
    private val createTournamentUseCase: CreateTournamentUseCase,
    private val addPlayerUseCase: AddPlayerUseCase,
    private val syncPlayersUseCase: SyncPlayersUseCase? = null,
    private val settingsRepository: SettingsRepository? = null,
    private val tournamentRepository: TournamentRepository? = null,
    private val modeRepository: ModeRepository? = null,
    private val syncModesUseCase: SyncModesUseCase? = null,
    private val updatePlayerUseCase: UpdatePlayerUseCase? = null,
    private val deletePlayerUseCase: DeletePlayerUseCase? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(TournamentSetupUiState(isLoading = true))
    val uiState: StateFlow<TournamentSetupUiState> = _uiState.asStateFlow()

    private val _navigationEffect = MutableSharedFlow<Long>()
    val navigationEffect = _navigationEffect.asSharedFlow()

    private val _snackbarEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbarEvent = _snackbarEvent.asSharedFlow()

    private var hasPreselectedMode = false
    private var isAddingPlayer = false

    init {
        viewModelScope.launch {
            playerRepository.observePlayers().collect { rawPlayers ->
                _uiState.update { state ->
                    state.copy(
                        players = sortPlayers(rawPlayers, state.sortField, state.sortOrder),
                        isLoading = state.loadingMessage != null && state.isLoading
                    )
                }
            }
        }

        if (modeRepository != null) {
            viewModelScope.launch {
                modeRepository.observeModes().collect { modes ->
                    val effectiveModes = if (modes.isEmpty()) {
                        listOf(GameMode.BLITZ_5_0, GameMode.BLITZ_3_2)
                    } else modes
                    _uiState.update { it.copy(availableModes = effectiveModes) }
                    if (!hasPreselectedMode) {
                        resolvePreselectedMode(effectiveModes)
                    }
                }
            }
        }

        if (settingsRepository != null) {
            viewModelScope.launch {
                combine(
                    settingsRepository.isServerConfigured,
                    settingsRepository.standaloneOfflineMode
                ) { serverConfigured, offline ->
                    offline to (serverConfigured && !offline)
                }.collect { (offline, effectiveServerActive) ->
                    _uiState.update { state ->
                        val wasOfflineOrUnconfigured = !state.isServerConfigured || state.isStandaloneOffline
                        val nowServerActive = effectiveServerActive
                        val newLocalOnly = if (wasOfflineOrUnconfigured && nowServerActive) {
                            false
                        } else if (!nowServerActive) {
                            true
                        } else {
                            state.isLocalOnly
                        }
                        state.copy(
                            isServerConfigured = effectiveServerActive,
                            isStandaloneOffline = offline,
                            isLocalOnly = newLocalOnly
                        )
                    }
                }
            }
            viewModelScope.launch {
                settingsRepository.showDetailedSyncIndicators.collect { showIndicators ->
                    _uiState.update { it.copy(showDetailedSyncIndicators = showIndicators) }
                }
            }
            viewModelScope.launch {
                settingsRepository.playerSortField.collect { field ->
                    _uiState.update { state ->
                        state.copy(
                            sortField = field,
                            players = sortPlayers(state.players, field, state.sortOrder)
                        )
                    }
                }
            }
            viewModelScope.launch {
                settingsRepository.playerSortOrder.collect { order ->
                    _uiState.update { state ->
                        state.copy(
                            sortOrder = order,
                            players = sortPlayers(state.players, state.sortField, order)
                        )
                    }
                }
            }
            viewModelScope.launch {
                settingsRepository.activePlayersCutoffMonths.collect { months ->
                    _uiState.update { it.copy(activeCutoffMonths = months) }
                }
            }
            viewModelScope.launch {
                settingsRepository.maintenanceApiKey.collect { key ->
                    _uiState.update { it.copy(isAdminMode = key.isNotBlank()) }
                }
            }
        }

        if (tournamentRepository != null) {
            _uiState.update { it.copy(isCheckingForOpenTournament = true) }
            viewModelScope.launch {
                checkForRemoteOpenTournament()
            }
        }

        if (syncModesUseCase != null) {
            viewModelScope.launch {
                if (isServerEffectivelyActive()) {
                    runCatching { syncModesUseCase() }
                }
            }
        }

        // If modeRepository is not supplied (e.g. in some tests), still resolve preselection if needed
        if (modeRepository == null && settingsRepository != null) {
            viewModelScope.launch {
                resolvePreselectedMode(_uiState.value.availableModes)
            }
        }
    }

    private suspend fun resolvePreselectedMode(availableModes: List<GameMode>) {
        if (hasPreselectedMode || _uiState.value.selectedMode != null) return
        val settings = settingsRepository ?: return

        try {
            val type = settings.modePreselectionType.first()
            when (type) {
                ModePreselectionType.NONE -> {
                    hasPreselectedMode = true
                }
                ModePreselectionType.FIXED -> {
                    val fixed = settings.fixedMode.first()
                    val matching = availableModes.firstOrNull { it.name.equals(fixed, ignoreCase = true) }
                        ?: GameMode(name = fixed)
                    _uiState.update { it.copy(selectedMode = matching) }
                    hasPreselectedMode = true
                }
                ModePreselectionType.ROTATION -> {
                    val rotationList = settings.rotationModes.first()
                    if (rotationList.isNotEmpty()) {
                        val recentModes = tournamentRepository?.getRecentTournamentModes() ?: emptyList()
                        val nextModeName = determineNextRotationMode(rotationList, recentModes)
                        val matching = availableModes.firstOrNull { it.name.equals(nextModeName, ignoreCase = true) }
                            ?: GameMode(name = nextModeName)
                        _uiState.update { it.copy(selectedMode = matching) }
                    }
                    hasPreselectedMode = true
                }
            }
        } catch (_: Exception) {
            hasPreselectedMode = true
        }
    }

    private fun sortPlayers(
        players: List<Player>,
        field: PlayerSortField,
        order: PlayerSortOrder
    ): List<Player> {
        val comparator = when (field) {
            PlayerSortField.LAST_NAME -> compareBy<Player>({ it.name.lowercase() }, { it.vorname.lowercase() })
            PlayerSortField.FIRST_NAME -> compareBy<Player>({ it.vorname.lowercase() }, { it.name.lowercase() })
        }
        return if (order == PlayerSortOrder.ASCENDING) {
            players.sortedWith(comparator)
        } else {
            players.sortedWith(comparator.reversed())
        }
    }

    fun setSortOrder(newOrder: PlayerSortOrder) {
        if (_uiState.value.sortOrder == newOrder) return
        _uiState.update { state ->
            state.copy(
                sortOrder = newOrder,
                players = sortPlayers(state.players, state.sortField, newOrder)
            )
        }
        viewModelScope.launch {
            settingsRepository?.setPlayerSortOrder(newOrder)
        }
    }

    fun toggleSortOrder() {
        val newOrder = if (_uiState.value.sortOrder == PlayerSortOrder.ASCENDING) {
            PlayerSortOrder.DESCENDING
        } else {
            PlayerSortOrder.ASCENDING
        }
        _uiState.update { state ->
            state.copy(
                sortOrder = newOrder,
                players = sortPlayers(state.players, state.sortField, newOrder)
            )
        }
        viewModelScope.launch {
            settingsRepository?.setPlayerSortOrder(newOrder)
        }
    }

    fun toggleSortField() {
        val newField = if (_uiState.value.sortField == PlayerSortField.LAST_NAME) {
            PlayerSortField.FIRST_NAME
        } else {
            PlayerSortField.LAST_NAME
        }
        _uiState.update { state ->
            state.copy(
                sortField = newField,
                players = sortPlayers(state.players, newField, state.sortOrder)
            )
        }
        viewModelScope.launch {
            settingsRepository?.setPlayerSortField(newField)
        }
    }

    fun togglePlayer(playerId: Long) {
        _uiState.update { state ->
            val selected = state.selectedPlayerIds.toMutableSet()
            if (selected.contains(playerId)) {
                selected -= playerId
            } else {
                selected += playerId
            }
            state.copy(selectedPlayerIds = selected)
        }
    }

    fun onPlayerChecked(playerId: Long, checked: Boolean) {
        _uiState.update { state ->
            val selected = state.selectedPlayerIds.toMutableSet()

            if (checked)
                selected += playerId
            else
                selected -= playerId

            state.copy(selectedPlayerIds = selected)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setPlayerFilterMode(mode: PlayerFilterMode) {
        _uiState.update { state ->
            state.copy(
                playerFilterMode = mode,
                showOnlySelected = (mode == PlayerFilterMode.SELECTED)
            )
        }
    }

    fun onShowOnlySelectedChanged(showOnly: Boolean) {
        _uiState.update { state ->
            val mode = if (showOnly) PlayerFilterMode.SELECTED else PlayerFilterMode.ACTIVE
            state.copy(
                playerFilterMode = mode,
                showOnlySelected = showOnly
            )
        }
    }

    fun clearSelectedPlayers() {
        _uiState.update { it.copy(selectedPlayerIds = emptySet()) }
    }

    fun onDateChanged(date: LocalDate) {
        _uiState.update {
            it.copy(selectedDate = date)
        }
    }

    fun onModeChanged(mode: GameMode) {
        _uiState.update {
            it.copy(selectedMode = mode)
        }
    }

    fun onDoubleRoundChanged(enabled: Boolean) {
        _uiState.update {
            it.copy(doubleRound = enabled)
        }
    }

    fun onLocalOnlyChanged(enabled: Boolean) {
        _uiState.update {
            it.copy(isLocalOnly = enabled)
        }
    }

    fun onCountsForRankingChanged(enabled: Boolean) {
        _uiState.update {
            it.copy(countsForRanking = enabled)
        }
    }

    fun onTournamentLabelChanged(label: String) {
        _uiState.update {
            it.copy(tournamentLabel = label)
        }
    }

    fun onNewPlayerIsLocalChanged(isLocal: Boolean) {
        _uiState.update {
            it.copy(newPlayerIsLocal = isLocal)
        }
    }

    fun dismissConfirmParallelDialog() {
        _uiState.update {
            it.copy(
                showConfirmParallelTournamentDialog = false,
                parallelTournamentWarningText = null
            )
        }
    }

    fun confirmCreateParallelTournament() {
        _uiState.update {
            it.copy(
                showConfirmParallelTournamentDialog = false,
                parallelTournamentWarningText = null
            )
        }
        executeCreateTournament()
    }

    fun createTournament() {
        val state = uiState.value
        if (!state.isLocalOnly && state.isServerConfigured && !state.isStandaloneOffline) {
            val remoteOpen = state.remoteOpenTournament
            if (remoteOpen != null && remoteOpen.date == state.selectedDate.toString()) {
                val openLabel = if (remoteOpen.label.isNotBlank()) " (\"${remoteOpen.label}\")" else ""
                _uiState.update {
                    it.copy(
                        showConfirmParallelTournamentDialog = true,
                        parallelTournamentWarningText = "Es existiert für diesen Tag bereits ein offenes Turnier${openLabel} mit Modus ${remoteOpen.mode}.\n\nMöchtest du wirklich ein weiteres paralleles Turnier starten?"
                    )
                }
                return
            }
        }

        executeCreateTournament()
    }

    private fun executeCreateTournament() {
        val state = uiState.value
        if (state.isLoading) return

        val players = state.players.filter {
            it.id in state.selectedPlayerIds
        }
        val mode = state.selectedMode ?: return
        _uiState.update {
            it.copy(
                isLoading = true,
                loadingMessage = "Turnier wird vorbereitet…"
            )
        }
        viewModelScope.launch {
            try {
                val effectiveLocalOnly = state.isLocalOnly || state.isStandaloneOffline || !state.isServerConfigured
                val tournament = createTournamentUseCase.invoke(
                    players = players,
                    mode = mode,
                    date = state.selectedDate,
                    rounds = if (state.doubleRound) 2 else 1,
                    isLocalOnly = effectiveLocalOnly,
                    countsForRanking = state.countsForRanking,
                    label = state.tournamentLabel.trim()
                )
                _navigationEffect.emit(tournament.id)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadingMessage = null
                    )
                }
            }
        }
    }

    fun onShowAddPlayerDialog(show: Boolean) {
        _uiState.update { it.copy(showAddPlayerDialog = show, addPlayerError = null) }
    }

    fun onNewPlayerNameChanged(vorname: String, name: String, rufname: String = "") {
        _uiState.update { it.copy(newPlayerVorname = vorname, newPlayerName = name, newPlayerRufname = rufname, addPlayerError = null) }
    }

    fun addNewPlayer() {
        if (isAddingPlayer) return
        val state = uiState.value
        val vorname = state.newPlayerVorname.trim()
        val name = state.newPlayerName.trim()
        val rufname = state.newPlayerRufname.trim().takeIf { it.isNotBlank() }
        if (vorname.isBlank() || name.isBlank()) return

        val isLocalPlayer = state.newPlayerIsLocal || state.isLocalOnly || state.isStandaloneOffline || !state.isServerConfigured
        isAddingPlayer = true

        viewModelScope.launch {
            try {
                val newPlayer = addPlayerUseCase(vorname, name, rufname = rufname, isLocal = isLocalPlayer)
                onPlayerChecked(newPlayer.id, true)
                onShowAddPlayerDialog(false)
                onNewPlayerNameChanged("", "", "")
                _uiState.update { it.copy(newPlayerIsLocal = false) }
                if (!isLocalPlayer) {
                    runCatching { syncPlayersUseCase?.invoke() }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(addPlayerError = e.message?.takeIf { msg -> msg.isNotBlank() } ?: e.javaClass.simpleName)
                }
            } finally {
                isAddingPlayer = false
            }
        }
    }

    fun onShowAddModeDialog(show: Boolean) {
        _uiState.update {
            it.copy(
                showAddModeDialog = show,
                showConfirmAddModeDialog = false,
                newModeName = "",
                newModePermanent = true,
                addModeError = null
            )
        }
    }

    fun onNewModeNameChanged(name: String) {
        _uiState.update { it.copy(newModeName = name, addModeError = null) }
    }

    fun onNewModePermanentChanged(permanent: Boolean) {
        _uiState.update { it.copy(newModePermanent = permanent) }
    }

    fun onConfirmAddMode() {
        val state = uiState.value
        val trimmed = state.newModeName.trim()
        if (trimmed.isBlank()) return

        if (state.newModePermanent) {
            _uiState.update { it.copy(showConfirmAddModeDialog = true) }
        } else {
            executeAddMode(permanent = false)
        }
    }

    fun onDismissConfirmAddMode() {
        _uiState.update { it.copy(showConfirmAddModeDialog = false) }
    }

    fun executeAddMode(permanent: Boolean) {
        val state = uiState.value
        val trimmed = state.newModeName.trim()
        if (trimmed.isBlank()) return

        viewModelScope.launch {
            try {
                val createdMode = if (permanent && modeRepository != null) {
                    modeRepository.createMode(trimmed, permanent = true)
                } else {
                    GameMode(name = trimmed)
                }
                _uiState.update {
                    it.copy(
                        selectedMode = createdMode,
                        showAddModeDialog = false,
                        showConfirmAddModeDialog = false,
                        newModeName = "",
                        newModePermanent = true,
                        addModeError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        addModeError = e.message?.takeIf { msg -> msg.isNotBlank() } ?: e.javaClass.simpleName,
                        showConfirmAddModeDialog = false
                    )
                }
            }
        }
    }

    private suspend fun isServerEffectivelyActive(): Boolean {
        val settings = settingsRepository
            ?: return _uiState.value.isServerConfigured && !_uiState.value.isStandaloneOffline
        val serverConfigured = runCatching { settings.isServerConfigured.first() }.getOrDefault(true)
        val offline = runCatching { settings.standaloneOfflineMode.first() }.getOrDefault(false)
        return serverConfigured && !offline
    }

    fun syncPlayers() {
        val syncUseCase = syncPlayersUseCase ?: return
        if (_uiState.value.isSyncingPlayers) return
        if (_uiState.value.isStandaloneOffline || !_uiState.value.isServerConfigured) return

        viewModelScope.launch {
            if (!isServerEffectivelyActive()) return@launch
            _uiState.update { it.copy(isSyncingPlayers = true) }
            try {
                runCatching { syncUseCase() }
                runCatching { syncModesUseCase?.invoke() }
            } finally {
                _uiState.update { it.copy(isSyncingPlayers = false) }
            }
        }
    }

    private suspend fun checkForRemoteOpenTournament() {
        val repo = tournamentRepository ?: run {
            _uiState.update { it.copy(isCheckingForOpenTournament = false) }
            return
        }
        if (!isServerEffectivelyActive()) {
            _uiState.update { it.copy(isCheckingForOpenTournament = false) }
            return
        }

        try {
            val openInfo = kotlinx.coroutines.withTimeoutOrNull(3000L) {
                repo.getRemoteOpenTournament()
            }
            val autoAdopt = runCatching { settingsRepository?.autoAdoptOpenTournament?.first() }.getOrNull() ?: false
            if (openInfo != null) {
                if (autoAdopt) {
                    _uiState.update {
                        it.copy(
                            isLoading = true,
                            loadingMessage = "Turnierdaten werden vom Server geladen…",
                            isCheckingForOpenTournament = false
                        )
                    }
                    runCatching { syncPlayersUseCase?.invoke() }
                    val localId = repo.adoptRemoteTournament(openInfo.id)
                    _navigationEffect.emit(localId)
                } else {
                    _uiState.update {
                        it.copy(
                            remoteOpenTournament = openInfo,
                            isCheckingForOpenTournament = false
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(isCheckingForOpenTournament = false) }
            }
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    isCheckingForOpenTournament = false,
                    isLoading = false,
                    loadingMessage = null
                )
            }
        }
    }

    fun adoptRemoteTournament() {
        val info = _uiState.value.remoteOpenTournament ?: return
        val repo = tournamentRepository ?: return
        if (_uiState.value.isStandaloneOffline || !_uiState.value.isServerConfigured) return
        viewModelScope.launch {
            if (!isServerEffectivelyActive()) return@launch
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Turnierdaten werden vom Server geladen…",
                    remoteOpenTournament = null,
                    adoptError = null
                )
            }
            try {
                runCatching { syncPlayersUseCase?.invoke() }
                val localId = repo.adoptRemoteTournament(info.id)
                _navigationEffect.emit(localId)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadingMessage = null,
                        adoptError = e.message?.takeIf { msg -> msg.isNotBlank() } ?: e.javaClass.simpleName
                    )
                }
            }
        }
    }

    fun dismissRemoteTournamentDialog() {
        _uiState.update {
            it.copy(
                remoteOpenTournament = null,
                isCheckingForOpenTournament = false,
                adoptError = null,
                isLoading = false,
                loadingMessage = null
            )
        }
    }

    fun canDeletePlayer(player: Player): Boolean {
        val state = _uiState.value
        if (player.isLocal || player.remoteId == null) return true
        return state.isAdminMode && state.isServerConfigured && !state.isStandaloneOffline
    }

    fun onStartEditPlayer(player: Player) {
        _uiState.update {
            it.copy(
                editingPlayer = player,
                editPlayerVorname = player.vorname,
                editPlayerName = player.name,
                editPlayerRufname = player.rufname ?: "",
                editPlayerError = null,
                isUpdatingPlayer = false
            )
        }
    }

    fun onEditPlayerVornameChanged(value: String) {
        _uiState.update { it.copy(editPlayerVorname = value, editPlayerError = null) }
    }

    fun onEditPlayerNameChanged(value: String) {
        _uiState.update { it.copy(editPlayerName = value, editPlayerError = null) }
    }

    fun onEditPlayerRufnameChanged(value: String) {
        _uiState.update { it.copy(editPlayerRufname = value, editPlayerError = null) }
    }

    fun onDismissEditPlayerDialog() {
        if (_uiState.value.isUpdatingPlayer) return
        _uiState.update {
            it.copy(
                editingPlayer = null,
                editPlayerVorname = "",
                editPlayerName = "",
                editPlayerRufname = "",
                editPlayerError = null,
                isUpdatingPlayer = false
            )
        }
    }

    fun confirmEditPlayer() {
        val state = _uiState.value
        val player = state.editingPlayer ?: return
        val useCase = updatePlayerUseCase ?: UpdatePlayerUseCase(playerRepository)

        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingPlayer = true, editPlayerError = null) }
            try {
                useCase(
                    id = player.id,
                    vorname = state.editPlayerVorname,
                    name = state.editPlayerName,
                    rufname = state.editPlayerRufname
                )
                _uiState.update {
                    it.copy(
                        editingPlayer = null,
                        editPlayerVorname = "",
                        editPlayerName = "",
                        editPlayerRufname = "",
                        editPlayerError = null,
                        isUpdatingPlayer = false
                    )
                }
                _snackbarEvent.emit("Spielerdaten gespeichert")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isUpdatingPlayer = false,
                        editPlayerError = e.message ?: "Fehler beim Speichern der Spielerdaten"
                    )
                }
            }
        }
    }

    fun onStartDeletePlayer(player: Player) {
        if (!canDeletePlayer(player)) return
        _uiState.update {
            it.copy(
                deletingPlayer = player,
                deletePlayerError = null,
                isDeletingPlayer = false
            )
        }
    }

    fun onDismissDeletePlayerDialog() {
        if (_uiState.value.isDeletingPlayer) return
        _uiState.update {
            it.copy(
                deletingPlayer = null,
                deletePlayerError = null,
                isDeletingPlayer = false
            )
        }
    }

    fun confirmDeletePlayer() {
        val player = _uiState.value.deletingPlayer ?: return
        val useCase = deletePlayerUseCase ?: DeletePlayerUseCase(playerRepository)

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingPlayer = true, deletePlayerError = null) }
            try {
                useCase(player.id)
                _uiState.update { state ->
                    state.copy(
                        selectedPlayerIds = state.selectedPlayerIds - player.id,
                        deletingPlayer = null,
                        deletePlayerError = null,
                        isDeletingPlayer = false
                    )
                }
                _snackbarEvent.emit("${player.fullName} gelöscht")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDeletingPlayer = false,
                        deletePlayerError = e.message ?: "Fehler beim Löschen des Spielers"
                    )
                }
            }
        }
    }
}
