package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import kotlinx.coroutines.flow.first

class FinalizeTournamentUseCase(
    private val tournamentRepository: TournamentRepository,
    private val syncTournamentUseCase: SyncTournamentUseCase? = null,
    private val syncGameResultsUseCase: SyncGameResultsUseCase? = null,
    private val syncPlayersUseCase: SyncPlayersUseCase? = null,
    private val createTournamentRankingsUseCase: CreateTournamentRankingsUseCase = CreateTournamentRankingsUseCase(tournamentRepository),
    private val createTournamentDumpUseCase: CreateTournamentDumpUseCase? = null,
    private val settingsRepository: SettingsRepository? = null
) {
    suspend operator fun invoke(tournamentId: Long) {
        val tournament = tournamentRepository.getTournamentById(tournamentId)
            ?: throw IllegalStateException("Turnier mit ID $tournamentId nicht gefunden")

        val openGamesCount = tournament.games.values.count {
            it.leg <= tournament.rounds && it.result == GameResult.Open
        }
        check(openGamesCount == 0) {
            "Turnier kann nicht abgeschlossen werden: Es sind noch $openGamesCount Partien offen."
        }

        // 0. Sicherheits-Netz: Lokalen Turnier-Dump vor Finalisierung sichern
        createTournamentDumpUseCase?.invoke(tournamentId)

        val isStandaloneOffline = runCatching { settingsRepository?.standaloneOfflineMode?.first() }.getOrNull() == true
        if (tournament.isLocalOnly || isStandaloneOffline) {
            createTournamentRankingsUseCase(tournament)
            tournamentRepository.finalizeLocalTournament(tournamentId)
            return
        }

        // 1. Spieler synchronisieren, damit alle Spieler eine remoteId haben
        syncPlayersUseCase?.invoke()

        // 2. Turnier remote anlegen, falls noch nicht geschehen
        syncTournamentUseCase?.invoke()

        // 3. Spiele / Ergebnisse synchronisieren
        syncGameResultsUseCase?.invoke()

        // 3b. Pre-Finalize Guard: Sicherstellen, dass alle Partien vollständig auf dem Server synchronisiert sind
        val unsyncedCount = tournamentRepository.getUnsyncedGamesCount(tournamentId)
        if (unsyncedCount > 0) {
            syncGameResultsUseCase?.invoke()
            val remainingUnsynced = tournamentRepository.getUnsyncedGamesCount(tournamentId)
            check(remainingUnsynced <= 0) {
                "Nicht alle Partien konnten mit dem Server synchronisiert werden ($remainingUnsynced ausstehend). Finalisierung abgebrochen."
            }
        }

        // 4. Rangliste berechnen und abspeichern
        val updatedTournament = tournamentRepository.getTournamentById(tournamentId)
            ?: throw IllegalStateException("Turnier mit ID $tournamentId nicht gefunden")
        createTournamentRankingsUseCase(updatedTournament)

        // 5. Gesamtergebnisse an Backend senden, Server-Finalisierung aufrufen & lokal als finalisiert markieren
        tournamentRepository.submitResultsAndFinalize(tournamentId)
    }
}

