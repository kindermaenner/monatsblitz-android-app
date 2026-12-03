package de.kindermaenner.monatsblitz.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import de.kindermaenner.monatsblitz.domain.repository.BackendMaintenanceRepository
import de.kindermaenner.monatsblitz.domain.repository.ModeRepository
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentDumpRepository
import de.kindermaenner.monatsblitz.domain.usecase.SyncModesUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase

class SettingsViewModelFactory(
    private val settingsRepository: SettingsRepository,
    private val backendMaintenanceRepository: BackendMaintenanceRepository? = null,
    private val syncPlayersUseCase: SyncPlayersUseCase? = null,
    private val syncModesUseCase: SyncModesUseCase? = null,
    private val modeRepository: ModeRepository? = null,
    private val tournamentDumpRepository: TournamentDumpRepository? = null
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return SettingsViewModel(
                settingsRepository = settingsRepository,
                backendMaintenanceRepository = backendMaintenanceRepository,
                syncPlayersUseCase = syncPlayersUseCase,
                syncModesUseCase = syncModesUseCase,
                modeRepository = modeRepository,
                tournamentDumpRepository = tournamentDumpRepository
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
