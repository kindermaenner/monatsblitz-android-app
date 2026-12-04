# Monatsblitz Android App – Modul `app`

Die vollständige Projekt-, Funktions- und Architekturdokumentation befindet sich im Root-Repository:

* **Projektüberblick & Features:** [README.md](../README.md)
* **Funktionale & Technische Anforderungen:** [docs/specs/01-FunctionalRequirements.md](../docs/specs/01-FunctionalRequirements.md) & [docs/specs/02-TechnicalRequirements.md](../docs/specs/02-TechnicalRequirements.md)
* **Architektur (arc42 & ADRs):** [docs/architecture/00-Architecture.md](../docs/architecture/00-Architecture.md)
* **REST-API-Referenz (Client):** [MonatsblitzApiDoc.md](./src/main/java/de/kindermaenner/monatsblitz/infrastructure/api/MonatsblitzApiDoc.md)

## Kurzüberblick: App-Start & Sitzungsfluss

1. **Offline-First (Local SSoT):** Spieler, Modi, Turniere und Ergebnisse werden lokal in Room (`monatsblitz.db`, Schema v12) gespeichert; Sitzungsstatus (`tournament_state`) und Einstellungen (`app_settings`) liegen in getrennten Jetpack DataStores.
2. **Start-Routing (`RootViewModel`):**
   * Weder Server noch Standalone-Offline-Modus konfiguriert → `Settings`
   * Aktives, nicht finalisiertes Turnier vorhanden (oder Auto-Übernahme eines offenen Server-Turniers) → `Crosstable(id)`
   * Sonst → `TournamentSetup`
3. **Turnierdurchführung & Abschluss:** Ergebnisse werden lokal persistiert und im Online-Betrieb asynchron durch `TournamentSyncManager` (plus `NetworkSyncObserver`) synchronisiert. Sobald alle Partien gespielt oder gewertet sind, kann das Turnier im `RankingScreen` finalisiert und als PDF exportiert werden.
