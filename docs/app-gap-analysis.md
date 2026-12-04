# App Gap-Analyse: Monatsblitz Android App

Diese Analyse dokumentiert den Abgleich der **Monatsblitz Android App** gegen die Spezifikationen in `docs/` ([`01-FunctionalRequirements.md`](./specs/01-FunctionalRequirements.md), [`02-TechnicalRequirements.md`](./specs/02-TechnicalRequirements.md), [`api-gap-analysis.md`](./api-gap-analysis.md)), die Architekturregeln ([`00-Architecture.md`](./architecture/00-Architecture.md) bis [`11-RisksAndTechnicalDebt.md`](./architecture/11-RisksAndTechnicalDebt.md), [`AGENT.md`](../AGENT.md)) sowie Best Practices für **Clean Architecture**, **UX (Material 3)** und **Android-Entwicklung**.

> **Status (Stand DB-Version 12):** Alle identifizierten Architektur-, Datenintegritäts-, UX-, Android- und Dokumentations-Gaps sind vollständig behoben und über automatisierte Unit-Tests (inkl. `ArchitectureLayerTest` und `AppDatabaseMigrationTest`) abgesichert.

---

## 1. Management Summary & Status-Matrix

| ID | Bereich | Befund / Gap | Status |
| :--- | :--- | :--- | :---: |
| **GAP-F1** | Fachlogik & Sync | Kanonische Paarungs-Speicherung (`player1Id < player2Id`, `dirty = false` für initiale `Open`-Spiele) | ✅ Erledigt |
| **GAP-F2** | Spezifikation / Sync | Turnierübernahme bei Gerätewechsel (*„Turnier fortsetzen“* / `adoptRemoteTournament`) umgesetzt; gleichzeitiges Multi-Device-Merging (`Conflict`) klar als V2+ (nicht aktiv) abgegrenzt | ✅ Erledigt |
| **GAP-F3** | Spezifikation / UI | Detaillierte Sync-Indikatoren für ungesyncte Spieler im `TournamentSetupScreen` sowie grüne/orange Zell-Indikatoren in der Kreuztabelle | ✅ Erledigt |
| **GAP-F4** | Datenmodell / DB | Eindeutiger 3-Felder-Index `(vorname, name, rufname)` mit `COLLATE NOCASE` (DB-Version 12, `MIGRATION_11_12`) und aktualisierte Modell-Doku | ✅ Erledigt |
| **GAP-A1** | Clean Architecture | Domain-Layer vollständig frei von `infrastructure`/`ui`/`android`/`retrofit2` (`BackendMaintenanceRepository`, `BackendApiException`, `TournamentPdfExporter`, `DiagnosticsProvider`, `QrSetupParser` in `domain/util`), abgesichert durch `ArchitectureLayerTest` | ✅ Erledigt |
| **GAP-A2** | Clean Architecture | UI-Layer vollständig frei von `infrastructure`-Imports (`SettingsViewModel`, `RankingScreen`, `RankingViewModel`, `TournamentSetupViewModel`, `ErrorReportSender`), abgesichert durch `ArchitectureLayerTest` | ✅ Erledigt |
| **GAP-A3** | Clean Architecture | Doppelte Zustands-Persistenz bei Turnieranlage beseitigt (`TournamentRepositoryImpl` allein zuständig) | ✅ Erledigt |
| **GAP-A4** | Code-Hygiene | Verwaiste Altlasten aus ADR-001 entfernt | ✅ Erledigt |
| **GAP-UX1** | UX / Material 3 | `RankingScreen` und `RankingTable` vollständig in Material 3 (`Scaffold`, `LazyColumn`, saubere Punktformatierung) | ✅ Erledigt |
| **GAP-UX2** | UX / Workflow | Manueller Spieler-/Modus-Sync und Ladeindikator im `TournamentSetupScreen` | ✅ Erledigt |
| **GAP-UX3** | UX / Workflow | Abschluss-Regel durchgesetzt: Finalisierung erst nach vollständiger Eingabe aller Partien (`openGamesCount == 0`) + Read-Only-Zustand im `RankingScreen` | ✅ Erledigt |
| **GAP-UX4** | UX / Sicherheit | Getrennte DataStores (`tournament_state` vs. `app_settings`) und sauberes Abbruch-/Wiederverwendungsverhalten in `CrosstableScreen` | ✅ Erledigt |
| **GAP-UX5** | UX / Kreuztabelle | Spieler-Initialen unter Spaltennummern `1..N` im `CrosstableHeader` | ✅ Erledigt |
| **GAP-AND1** | Android Best Practice | `TournamentSyncManager` nutzt Application-weiten `CoroutineScope(SupervisorJob() + Dispatchers.IO)` | ✅ Erledigt |
| **GAP-AND2** | Android Best Practice | `exportSchema = true` (Schemas v5–v12), explizite Migrationen `4→12` und Entfernung von `fallbackToDestructiveMigration` | ✅ Erledigt |
| **GAP-AND3** | Android Best Practice | Lifecycle-bewusstes `collectAsStateWithLifecycle()` in allen Screens | ✅ Erledigt |
| **GAP-AND4** | Android Best Practice | SQL-`LEFT JOIN` im Ranking-DAO und Vorberechnung der Kreuztabellen-Zeilen im ViewModel | ✅ Erledigt |
| **GAP-AND5** | Android Best Practice | `NetworkSyncObserver` (`ConnectivityManager.NetworkCallback`) für Auto-Sync bei Verbindungsrückkehr | ✅ Erledigt |

---

## 2. Clean Architecture: Aktueller Soll- = Ist-Zustand

```mermaid
flowchart TD
    subgraph UI ["UI Layer (ui.*)"]
        Screens["Compose Screens"]
        VMs["ViewModels (Root, Setup, Crosstable, Ranking, Settings)"]
    end

    subgraph Domain ["Domain Layer (domain.*)"]
        UseCases["Use Cases & Utilities (QrSetupParser, PlayerNameFormatter)"]
        Interfaces["Interfaces (Repositories, TournamentSyncService, TournamentPdfExporter, DiagnosticsProvider)"]
        Models["Domain Models & BackendApiException"]
    end

    subgraph Infra ["Infrastructure Layer (infrastructure.*)"]
        RepoImpl["Repository & Service Impl (Room, Retrofit, DataStore, PDF, Diagnostics, Dumps)"]
        SyncMgr["TournamentSyncManager & NetworkSyncObserver"]
    end

    Screens --> VMs
    VMs --> UseCases
    VMs --> Interfaces
    UseCases --> Interfaces
    RepoImpl -.->|implements| Interfaces
    SyncMgr -.->|implements| Interfaces
```

Die Einhaltung dieser Schichtenregeln wird bei jedem Testlauf automatisch durch [`ArchitectureLayerTest`](../app/src/test/java/de/kindermaenner/monatsblitz/ArchitectureLayerTest.kt) verifiziert.
