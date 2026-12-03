package de.kindermaenner.monatsblitz.app

import android.content.Context
import android.net.ConnectivityManager
import androidx.datastore.preferences.preferencesDataStore
import de.kindermaenner.monatsblitz.domain.diagnostics.DiagnosticsProvider
import de.kindermaenner.monatsblitz.domain.export.TournamentPdfExporter
import de.kindermaenner.monatsblitz.domain.repository.BackendMaintenanceRepository
import de.kindermaenner.monatsblitz.domain.repository.ModeRepository
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService
import de.kindermaenner.monatsblitz.domain.usecase.AddPlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CalculatePlayerPointsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateNewGamesUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentDumpUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentRankingsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.CreateTournamentUseCase
import de.kindermaenner.monatsblitz.domain.usecase.DeletePlayerUseCase
import de.kindermaenner.monatsblitz.domain.usecase.FinalizeTournamentUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SetGameResultUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncGameResultsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncTournamentUseCase
import de.kindermaenner.monatsblitz.domain.usecase.UpdatePlayerUseCase
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import de.kindermaenner.monatsblitz.infrastructure.api.ModeRemoteDataSource
import de.kindermaenner.monatsblitz.infrastructure.api.PlayerRemoteDataSource
import de.kindermaenner.monatsblitz.infrastructure.api.client.RetrofitClient
import de.kindermaenner.monatsblitz.infrastructure.diagnostics.AndroidDiagnosticsProvider
import de.kindermaenner.monatsblitz.infrastructure.dump.TournamentDumpRepositoryImpl
import de.kindermaenner.monatsblitz.infrastructure.export.AndroidTournamentPdfExporter
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.AppDatabase
import de.kindermaenner.monatsblitz.infrastructure.repository.BackendMaintenanceRepositoryImpl
import de.kindermaenner.monatsblitz.infrastructure.repository.ModeRepositoryImpl
import de.kindermaenner.monatsblitz.infrastructure.repository.PlayerRepositoryImpl
import de.kindermaenner.monatsblitz.infrastructure.repository.TournamentRepositoryImpl
import de.kindermaenner.monatsblitz.infrastructure.settings.AppSettingsStorage
import de.kindermaenner.monatsblitz.infrastructure.sync.NetworkSyncObserver
import de.kindermaenner.monatsblitz.infrastructure.sync.TournamentSyncManager
import de.kindermaenner.monatsblitz.ui.crosstable.CrosstableViewModelFactory
import de.kindermaenner.monatsblitz.ui.ranking.RankingViewModelFactory
import de.kindermaenner.monatsblitz.ui.root.RootViewModelFactory
import de.kindermaenner.monatsblitz.ui.settings.SettingsViewModelFactory
import de.kindermaenner.monatsblitz.ui.tournamentsetup.TournamentSetupViewModelFactory
import de.kindermaenner.monatsblitz.ui.util.ErrorReportSender

private val Context.tournamentDataStore by preferencesDataStore(name = "tournament_state")
private val Context.settingsDataStore by preferencesDataStore(name = "app_settings")

class AppContainer(context: Context) {
    val database = AppDatabase.getInstance(context)

    val appSettingsStorage: SettingsRepository = AppSettingsStorage(context.settingsDataStore)
    val appSettingsInternal: AppSettingsStorage = appSettingsStorage as AppSettingsStorage

    private val api = RetrofitClient.createDynamicApi(
        serverUrlProvider = { appSettingsInternal.getServerUrlSync() },
        apiKeyProvider = { appSettingsInternal.getApiKeySync() },
        isOfflineModeProvider = { appSettingsInternal.isStandaloneOfflineModeSync() }
    )
    val playerRemoteDataSource = PlayerRemoteDataSource(api)
    val modeRemoteDataSource = ModeRemoteDataSource(api)

    val playerRepository: PlayerRepository =
        PlayerRepositoryImpl(
            playerDao = database.playerDao(),
            remoteDataSource = playerRemoteDataSource,
            settingsRepository = appSettingsStorage
        )

    val modeRepository: ModeRepository =
        ModeRepositoryImpl(
            modeDao = database.modeDao(),
            remoteDataSource = modeRemoteDataSource,
            settingsRepository = appSettingsStorage
        )

    val syncModesUseCase = SyncModesUseCase(
        modeRepository = modeRepository
    )

    val tournamentStorage = TournamentStorage(context.tournamentDataStore)
    val tournamentRepository: TournamentRepository = TournamentRepositoryImpl(
        tournamentDao = database.tournamentDao(),
        tournamentPlayerDao = database.tournamentPlayerDao(),
        gameDao = database.gameDao(),
        database = database,
        tournamentStorage = tournamentStorage,
        playerDao = database.playerDao(),
        monatsblitzApi = api,
        settingsRepository = appSettingsStorage
    )

    val syncPlayersUseCase = SyncPlayersUseCase(
        playerRepository = playerRepository
    )

    val addPlayerUseCase = AddPlayerUseCase(playerRepository)

    val updatePlayerUseCase = UpdatePlayerUseCase(playerRepository)

    val deletePlayerUseCase = DeletePlayerUseCase(playerRepository)

    val createNewGamesUseCase = CreateNewGamesUseCase()

    val createTournamentUseCase = CreateTournamentUseCase(
        tournamentRepository,
        createNewGamesUseCase,
        playerRepository
    )
    val setGameResultUseCase = SetGameResultUseCase(tournamentRepository)

    val syncTournamentUseCase = SyncTournamentUseCase(
        tournamentRepository = tournamentRepository
    )

    val syncGameResultsUseCase = SyncGameResultsUseCase(
        tournamentRepository = tournamentRepository
    )

    val calculatePlayerPointsUseCase = CalculatePlayerPointsUseCase()

    val createTournamentRankingUseCase = CreateTournamentRankingsUseCase(
        tournamentRepository = tournamentRepository,
        calculatePlayerPointsUseCase = calculatePlayerPointsUseCase
    )

    val tournamentDumpRepository = TournamentDumpRepositoryImpl(
        context = context,
        database = database,
        tournamentStorage = tournamentStorage
    )

    val createTournamentDumpUseCase = CreateTournamentDumpUseCase(
        tournamentDumpRepository = tournamentDumpRepository,
        settingsRepository = appSettingsStorage
    )

    val finalizeTournamentUseCase = FinalizeTournamentUseCase(
        tournamentRepository = tournamentRepository,
        syncTournamentUseCase = syncTournamentUseCase,
        syncGameResultsUseCase = syncGameResultsUseCase,
        syncPlayersUseCase = syncPlayersUseCase,
        createTournamentRankingsUseCase = createTournamentRankingUseCase,
        createTournamentDumpUseCase = createTournamentDumpUseCase,
        settingsRepository = appSettingsStorage
    )

    val backendMaintenanceRepository: BackendMaintenanceRepository = BackendMaintenanceRepositoryImpl(
        monatsblitzApi = api,
        tournamentStorage = tournamentStorage
    )

    val tournamentPdfExporter: TournamentPdfExporter = AndroidTournamentPdfExporter(
        context = context.applicationContext
    )

    val diagnosticsProvider: DiagnosticsProvider = AndroidDiagnosticsProvider(
        context = context.applicationContext
    ).also {
        ErrorReportSender.diagnosticsProvider = it
    }

    val tournamentSyncManager: TournamentSyncService = TournamentSyncManager(
        tournamentStorage = tournamentStorage,
        tournamentDao = database.tournamentDao(),
        gameDao = database.gameDao(),
        syncTournamentUseCase = syncTournamentUseCase,
        syncGameResultsUseCase = syncGameResultsUseCase,
        syncPlayersUseCase = syncPlayersUseCase,
        settingsRepository = appSettingsStorage
    )

    val networkSyncObserver = NetworkSyncObserver(
        connectivityManager = context.getSystemService(ConnectivityManager::class.java),
        tournamentStorage = tournamentStorage,
        tournamentSyncService = tournamentSyncManager,
        settingsRepository = appSettingsStorage
    ).also { it.start() }

    val tournamentSetupViewModelFactory =
        TournamentSetupViewModelFactory(
            playerRepository = playerRepository,
            createTournamentUseCase = createTournamentUseCase,
            addPlayerUseCase = addPlayerUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = appSettingsStorage,
            tournamentRepository = tournamentRepository,
            modeRepository = modeRepository,
            syncModesUseCase = syncModesUseCase,
            updatePlayerUseCase = updatePlayerUseCase,
            deletePlayerUseCase = deletePlayerUseCase
        )

    fun crosstableViewModelFactory(tournamentId: Long) =
        CrosstableViewModelFactory(
            tournamentRepository,
            setGameResultUseCase,
            createTournamentRankingUseCase,
            calculatePlayerPointsUseCase,
            tournamentId,
            tournamentSyncManager,
            appSettingsStorage,
            playerRepository,
            addPlayerUseCase,
            syncPlayersUseCase,
            updatePlayerUseCase
        )

    val rootViewModelFactory =
        RootViewModelFactory(
            tournamentRepository = tournamentRepository,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = appSettingsStorage
        )

    fun rankingViewModelFactory(tournamentId: Long) = RankingViewModelFactory(
        tournamentId = tournamentId,
        tournamentRepository = tournamentRepository,
        finalizeTournamentUseCase = finalizeTournamentUseCase,
        tournamentSyncService = tournamentSyncManager,
        settingsRepository = appSettingsStorage
    )

    val settingsViewModelFactory =
        SettingsViewModelFactory(
            settingsRepository = appSettingsStorage,
            backendMaintenanceRepository = backendMaintenanceRepository,
            syncPlayersUseCase = syncPlayersUseCase,
            syncModesUseCase = syncModesUseCase,
            modeRepository = modeRepository,
            tournamentDumpRepository = tournamentDumpRepository
        )
}
