package de.kindermaenner.monatsblitz.ui.crosstable

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.PlayerWithdrawRule
import de.kindermaenner.monatsblitz.domain.model.SyncStatus
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.ui.components.EditPlayerDialog
import de.kindermaenner.monatsblitz.ui.crosstable.components.AddPlayerToTournamentDialog
import de.kindermaenner.monatsblitz.ui.crosstable.components.CrosstableHeader
import de.kindermaenner.monatsblitz.ui.crosstable.components.CrosstableRow
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrosstableScreen(
    viewModel: CrosstableViewModel,
    onNavigateToRanking: (Long) -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onBackToSetup: () -> Unit
) {
    val horizontalScrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showBackDialog by remember { mutableStateOf(false) }
    var showAddPlayerDialog by remember { mutableStateOf(false) }
    var showChangeRoundsDialog by remember { mutableStateOf(false) }
    var playerActionTarget by remember { mutableStateOf<Triple<Player, String, Boolean>?>(null) }
    var playerToWithdraw by remember { mutableStateOf<Triple<Long, String, Boolean>?>(null) }
    var editingPlayer by remember { mutableStateOf<Player?>(null) }
    var editVorname by remember { mutableStateOf("") }
    var editName by remember { mutableStateOf("") }
    var editRufname by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf<String?>(null) }
    var isUpdatingPlayer by remember { mutableStateOf(false) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.syncMessageEvent.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val handleBackNavigation = {
        if (state.syncStatus == SyncStatus.FINALIZED) {
            onBackToSetup()
        } else {
            showBackDialog = true
        }
    }

    BackHandler {
        handleBackNavigation()
    }

    val isEffectivelyLocal = state.tournament?.isLocalOnly == true || state.isStandaloneOffline || !state.isServerConfigured

    CrosstableCancelDialog(
        show = showBackDialog,
        isLocalOnly = isEffectivelyLocal,
        onConfirm = {
            showBackDialog = false
            onBackToSetup()
        },
        onDismiss = { showBackDialog = false }
    )

    PlayerActionDialog(
        target = playerActionTarget,
        onEditClick = { player ->
            playerActionTarget = null
            editingPlayer = player
            editVorname = player.vorname
            editName = player.name
            editRufname = player.rufname ?: ""
            editError = null
            isUpdatingPlayer = false
        },
        onWithdrawClick = { player, displayName, isWithdrawn ->
            playerActionTarget = null
            playerToWithdraw = Triple(player.id, displayName, isWithdrawn)
        },
        onDismiss = { playerActionTarget = null }
    )

    EditPlayerDialog(
        player = editingPlayer,
        vorname = editVorname,
        name = editName,
        rufname = editRufname,
        isSubmitting = isUpdatingPlayer,
        error = editError,
        onVornameChanged = {
            editVorname = it
            editError = null
        },
        onNameChanged = {
            editName = it
            editError = null
        },
        onRufnameChanged = {
            editRufname = it
            editError = null
        },
        onConfirm = {
            val target = editingPlayer ?: return@EditPlayerDialog
            isUpdatingPlayer = true
            editError = null
            viewModel.updatePlayer(
                playerId = target.id,
                vorname = editVorname,
                name = editName,
                rufname = editRufname,
                onSuccess = {
                    isUpdatingPlayer = false
                    editingPlayer = null
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Spielerdaten gespeichert")
                    }
                },
                onError = { err ->
                    isUpdatingPlayer = false
                    editError = err
                }
            )
        },
        onDismiss = {
            if (!isUpdatingPlayer) {
                editingPlayer = null
                editError = null
            }
        }
    )

    PlayerWithdrawDialog(
        playerInfo = playerToWithdraw,
        onConfirm = { playerId, rule ->
            viewModel.withdrawPlayer(playerId, rule)
            playerToWithdraw = null
        },
        onDismiss = { playerToWithdraw = null }
    )

    AddPlayerToTournamentDialog(
        show = showAddPlayerDialog,
        availablePlayers = state.availablePlayers,
        isTournamentLocalOnly = isEffectivelyLocal,
        onAddExistingPlayer = { player ->
            viewModel.addExistingPlayer(player.id)
            showAddPlayerDialog = false
            coroutineScope.launch {
                snackbarHostState.showSnackbar("${player.fullName} hinzugefügt")
            }
        },
        onAddNewPlayer = { vorname, name, rufname, isLocal, onSuccess, onError ->
            viewModel.addNewPlayer(
                vorname = vorname,
                name = name,
                rufname = rufname,
                isLocal = isLocal,
                onSuccess = {
                    onSuccess()
                    coroutineScope.launch {
                        val displayName = if (!rufname.isNullOrBlank()) "$vorname $name ($rufname)" else "$vorname $name"
                        snackbarHostState.showSnackbar("$displayName hinzugefügt")
                    }
                },
                onError = onError
            )
        },
        onDismiss = { showAddPlayerDialog = false }
    )

    ChangeTournamentRoundsDialog(
        show = showChangeRoundsDialog,
        currentRounds = state.tournament?.rounds ?: 1,
        playedGamesInRound2 = state.tournament?.games?.values?.count { it.leg == 2 && it.result != GameResult.Open } ?: 0,
        onConfirm = { targetRounds ->
            viewModel.updateTournamentRounds(targetRounds)
            showChangeRoundsDialog = false
            coroutineScope.launch {
                val msg = if (targetRounds == 2) "Auf Doppelrunde erweitert" else "Auf Einfachrunde reduziert"
                snackbarHostState.showSnackbar(msg)
            }
        },
        onDismiss = { showChangeRoundsDialog = false }
    )

    val tournament = state.tournament
    val allGamesPlayed = tournament != null &&
        tournament.games.isNotEmpty() &&
        tournament.games.values.none { it.result == GameResult.Open }
    val isFinalized = state.syncStatus == SyncStatus.FINALIZED

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CrosstableTopBar(
                tournament = tournament,
                isEffectivelyLocal = isEffectivelyLocal,
                syncStatus = state.syncStatus,
                onBackClick = handleBackNavigation,
                onTriggerSync = { viewModel.triggerManualSync() },
                onShowSyncedSnackbar = {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Bereits synchronisiert")
                    }
                },
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToRanking = { tournamentId ->
                    viewModel.prepareRankingsAndNavigate {
                        onNavigateToRanking(tournamentId)
                    }
                },
                onAddPlayerClick = { showAddPlayerDialog = true },
                onChangeRoundsClick = { showChangeRoundsDialog = true }
            )
        },
        bottomBar = {
            if (allGamesPlayed && !isFinalized) {
                Surface(
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Alle Partien gespielt!",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Turnier jetzt abschließen & Rangliste anzeigen",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                viewModel.prepareRankingsAndNavigate {
                                    onNavigateToRanking(tournament.id)
                                }
                            },
                            modifier = Modifier.testTag("crosstable_finish_tournament_button")
                        ) {
                            Text("Abschließen")
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (tournament == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            CrosstableTableContent(
                tournament = tournament,
                state = state,
                padding = padding,
                horizontalScrollState = horizontalScrollState,
                onSelectLeg = viewModel::selectLeg,
                onSetResult = viewModel::setResult,
                onPlayerNameClick = { playerId, playerName, isWithdrawn ->
                    val player = tournament.players.firstOrNull { it.id == playerId }
                    if (player != null) {
                        playerActionTarget = Triple(player, playerName, isWithdrawn)
                    } else {
                        playerToWithdraw = Triple(playerId, playerName, isWithdrawn)
                    }
                }
            )
        }
    }
}

@Composable
private fun PlayerActionDialog(
    target: Triple<Player, String, Boolean>?,
    onEditClick: (Player) -> Unit,
    onWithdrawClick: (Player, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    if (target == null) return
    val (player, displayName, isWithdrawn) = target

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(player.fullName) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isWithdrawn) {
                    Text(
                        text = "$displayName ist bereits vorzeitig aus dem Turnier ausgeschieden (z).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditClick(player) }
                        .padding(vertical = 12.dp, horizontal = 4.dp)
                        .testTag("crosstable_edit_player_action")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Spielerdaten bearbeiten",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                if (!isWithdrawn) {
                    HorizontalDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onWithdrawClick(player, displayName, isWithdrawn) }
                            .padding(vertical = 12.dp, horizontal = 4.dp)
                            .testTag("crosstable_withdraw_player_action")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonRemove,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Spieler zurückziehen",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Schließen")
            }
        }
    )
}

@Composable
private fun CrosstableCancelDialog(
    show: Boolean,
    isLocalOnly: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Turnieransicht verlassen?") },
        text = {
            Text(
                if (isLocalOnly) {
                    "Das laufende Turnier bleibt lokal gespeichert und kann jederzeit fortgesetzt werden."
                } else {
                    "Das laufende Turnier bleibt auf dem Server als offenes Turnier gespeichert und kann jederzeit fortgesetzt werden."
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm
            ) {
                Text("Ansicht verlassen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Im Turnier bleiben")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrosstableTopBar(
    tournament: Tournament?,
    isEffectivelyLocal: Boolean,
    syncStatus: SyncStatus,
    onBackClick: () -> Unit,
    onTriggerSync: () -> Unit,
    onShowSyncedSnackbar: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToRanking: (Long) -> Unit,
    onAddPlayerClick: () -> Unit,
    onChangeRoundsClick: () -> Unit
) {
    TopAppBar(
        title = {
            if (tournament != null) {
                Text(
                    text = "${tournament.date.format(DateTimeFormatter.ofPattern("dd.MM.yy"))} • ${tournament.mode.displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBackClick) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Turnieransicht verlassen"
                )
            }
        },
        actions = {
            var menuExpanded by remember { mutableStateOf(false) }

            if (!isEffectivelyLocal) {
                SyncStatusAction(
                    syncStatus = syncStatus,
                    onTriggerSync = onTriggerSync,
                    onShowSyncedSnackbar = onShowSyncedSnackbar
                )
            }

            if (tournament != null) {
                IconButton(onClick = { onNavigateToRanking(tournament.id) }) {
                    Icon(
                        imageVector = Icons.Default.Leaderboard,
                        contentDescription = "Rangliste"
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Weitere Optionen"
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (tournament != null && syncStatus != SyncStatus.FINALIZED) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (tournament.rounds == 1) "Auf Doppelrunde erweitern" else "Auf Einfachrunde reduzieren"
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onChangeRoundsClick()
                            },
                            modifier = Modifier.testTag("crosstable_change_rounds_menu_item")
                        )
                        DropdownMenuItem(
                            text = { Text("Spieler hinzufügen") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PersonAdd,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onAddPlayerClick()
                            },
                            modifier = Modifier.testTag("crosstable_add_player_menu_item")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Einstellungen") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onNavigateToSettings()
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun SyncStatusAction(
    syncStatus: SyncStatus,
    onTriggerSync: () -> Unit,
    onShowSyncedSnackbar: () -> Unit
) {
    when (syncStatus) {
        SyncStatus.SYNCING -> {
            Box(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            }
        }
        SyncStatus.FAILED -> {
            IconButton(onClick = onTriggerSync) {
                Icon(
                    imageVector = Icons.Default.SyncProblem,
                    contentDescription = "Sync fehlgeschlagen. Tippen zum Synchronisieren.",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
        SyncStatus.SYNCED -> {
            IconButton(onClick = onShowSyncedSnackbar) {
                Icon(
                    imageVector = Icons.Default.CloudDone,
                    contentDescription = "Alles synchronisiert",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        SyncStatus.FINALIZED -> {
            Box(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Turnier abgeschlossen",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrosstableTableContent(
    tournament: Tournament,
    state: CrosstableUiState,
    padding: PaddingValues,
    horizontalScrollState: ScrollState,
    onSelectLeg: (Int) -> Unit,
    onSetResult: (rowIndex: Int, columnIndex: Int, round: Int, result: GameResult) -> Unit,
    onPlayerNameClick: (playerId: Long, playerName: String, isWithdrawn: Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        if (tournament.rounds > 1) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                repeat(tournament.rounds) { index ->
                    SegmentedButton(
                        selected = state.leg - 1 == index,
                        onClick = { onSelectLeg(index + 1) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Runde ${index + 1}")
                    }
                }
            }
        }

        CrosstableHeader(
            tournament = tournament,
            horizontalScrollState = horizontalScrollState
        )

        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize()
        ) {
            items(state.rows, key = { it.rowIndex }) { rowData ->
                CrosstableRow(
                    tournament = tournament,
                    round = state.leg,
                    rowData = rowData,
                    allPlayerNames = state.rows.map { it.playerName },
                    horizontalScrollState = horizontalScrollState,
                    onPlayerNameClick = onPlayerNameClick,
                    setResult = onSetResult
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }
        }
    }
}

@Composable
private fun PlayerWithdrawDialog(
    playerInfo: Triple<Long, String, Boolean>?,
    onConfirm: (Long, PlayerWithdrawRule) -> Unit,
    onDismiss: () -> Unit
) {
    if (playerInfo == null) return
    val (playerId, playerName, isWithdrawn) = playerInfo

    if (isWithdrawn) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(playerName) },
            text = { Text("$playerName ist bereits vorzeitig aus dem Turnier ausgeschieden (z).") },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("Schließen")
                }
            }
        )
        return
    }

    var selectedRule by remember { mutableStateOf(PlayerWithdrawRule.REGULAR_LOSS) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$playerName austragen") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "$playerName scheidet vorzeitig aus dem Turnier aus. Wie sollen alle noch ungespielten Partien gewertet werden?",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.selectableGroup()) {
                    // Option 1: Regulär (Default)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = (selectedRule == PlayerWithdrawRule.REGULAR_LOSS),
                                onClick = { selectedRule = PlayerWithdrawRule.REGULAR_LOSS },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (selectedRule == PlayerWithdrawRule.REGULAR_LOSS),
                            onClick = null
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = "Reguläre Wertung",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Restliche Partien als kampflos verloren (-) werten (Gegner erhalten +)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Option 2: Kulanz
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = (selectedRule == PlayerWithdrawRule.YOUTH_DRAW),
                                onClick = { selectedRule = PlayerWithdrawRule.YOUTH_DRAW },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (selectedRule == PlayerWithdrawRule.YOUTH_DRAW),
                            onClick = null
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = "Kulanz",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Restliche Partien als Remis (=) werten (0,5 Pkt. für beide)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(playerId, selectedRule) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.testTag("confirm_withdraw_player_button")
            ) {
                Text("$playerName austragen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}

@Composable
private fun ChangeTournamentRoundsDialog(
    show: Boolean,
    currentRounds: Int,
    playedGamesInRound2: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return

    val targetRounds = if (currentRounds == 1) 2 else 1
    val title = if (targetRounds == 2) "Auf Doppelrunde erweitern" else "Auf Einfachrunde reduzieren"
    val confirmText = if (targetRounds == 2) "Erweitern" else "Reduzieren"
    val text = when {
        targetRounds == 2 -> "Möchtest du das Turnier auf eine Doppelrunde (2 Runden) erweitern? Es werden neue Paarungen für Runde 2 erstellt."
        playedGamesInRound2 > 0 -> "In Runde 2 wurden bereits $playedGamesInRound2 Ergebnis(se) erfasst. Wenn du auf eine Einfachrunde umstellst, werden diese Ergebnisse gelöscht und annulliert.\n\nMöchtest du wirklich fortfahren?"
        else -> "Möchtest du das Turnier auf eine Einfachrunde (1 Runde) reduzieren? Die noch nicht gespielten Partien von Runde 2 werden entfernt."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = { onConfirm(targetRounds) },
                colors = if (targetRounds == 1 && playedGamesInRound2 > 0) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_change_rounds_dialog_button")
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_change_rounds_dialog_button")
            ) {
                Text("Abbrechen")
            }
        }
    )
}
