# 2. Technische Anforderungen - Monatsblitz Android App

Dieses Dokument beschreibt die technischen Details, Datenstrukturen und Algorithmen zur Umsetzung der funktionalen Anforderungen.

## 2.1 Domain-Modell: Player
Das Modell für Spieler unterstützt die Identifikation, Anzeige und Synchronisation mit dem WordPress-Backend.

| Feld | Typ | Beschreibung |
| :--- | :--- | :--- |
| `id` | Long | Eindeutige Kennung in der lokalen Room-Datenbank (Primary Key). |
| `remoteId` | Long? | ID des Spielers in der WordPress-Datenbank (`null` bei lokalen bzw. noch nicht synchronisierten Spielern). |
| `vorname` | String | Vorname des Spielers. |
| `name` | String | Nachname des Spielers. |
| `rufname` | String? | Optionaler Rufname / Spitzname zur Unterscheidung namensgleicher Spieler und für kompakte Darstellungen. |
| `dirty` | Boolean | Gibt an, ob lokale Änderungen noch an den Server übertragen werden müssen. |
| `isLocal` | Boolean | Kennzeichnet rein lokale Spieler (Offline-/Lokal-Turniere), die erst bei Teilnahme an einem Online-Turnier auf den Server übertragen werden. |
| `lastParticipated` | String? | Datum der letzten Turnierteilnahme (`YYYY-MM-DD`) für den Aktivitätsfilter. |

### Namenseindeutigkeit (Constraint & Validierung)
*   **Eindeutigkeit:** Es darf keine zwei Spieler mit identischer Kombination aus `vorname`, `name` und `rufname` geben. Dadurch sind mehrere Personen mit gleichem Vor- und Nachnamen über ihren `rufname` eindeutig unterscheidbar.
*   **Validierung:**
    *   Vor dem Anlegen oder Aktualisieren eines Spielers werden `vorname`, `name` und `rufname` getrimmt (führende/nachfolgende Whitespaces entfernt).
    *   Die Eindeutigkeitsprüfung erfolgt case-insensitive über `(vorname, name, rufname)`.
    *   In der lokalen Room-Datenbank wird ab Version 12 ein eindeutiger Index `Index(value = ["vorname", "name", "rufname"], unique = true)` mit `COLLATE NOCASE` geführt.
    *   Sowohl in `AddPlayerUseCase` als auch in `UpdatePlayerUseCase` wird vor dem Speichern geprüft, ob bereits ein anderer Spieler mit identischer Kombination existiert. Bei Duplikaten wird die Operation abgewiesen.

## 2.1b Domain-Modell: GameMode & Modus-Katalog
Turniermodi werden über ein zweigeteiltes Prinzip verwaltet:
1. **Katalog (`modes`-Tabelle in Room und WordPress):** Dient als Auswahlliste und Vorrat dauerhaft angebotener Modi.
2. **Snapshot im Turnier (`tournaments.mode`):** Turniere speichern den Modus als unveränderliche Zeichenkette (z. B. `"3+2"`, `"5+0"` oder einen One-Shot-Namen wie `"Jubiläumsblitz"`).

| Feld | Typ | Beschreibung |
| :--- | :--- | :--- |
| `id` | Long | Lokale Room-ID (PK). |
| `remoteId` | Long? | ID in der WordPress-Tabelle `wp_monatsblitz_modes`. |
| `name` | String | Eindeutiger Name des Modus (z. B. `3+2`, `5+0`, `10+0`). |
| `dirty` | Boolean | Gibt an, ob der Modus noch an den Server übertragen werden muss. |

* **Katalog vs. One-Shot:**
  * Wird ein Modus als **dauerhaft** angelegt, wird er in Room persistiert und an `POST /mode` übertragen.
  * Wird ein Modus als **One-Shot** markiert, wird er nicht in der Modus-Tabelle abgelegt, sondern lediglich temporär dem aktuellen Turnier zugewiesen.

## 2.1c Domain-Modell: Tournament
| Feld | Typ | Beschreibung |
| :--- | :--- | :--- |
| `id` | Long | Lokale Room-ID (PK). |
| `mode` | GameMode | Gespeicherter Modus-Snapshot. |
| `date` | LocalDate | Turnierdatum (`YYYY-MM-DD`). |
| `rounds` | Int | Anzahl Runden (`1` = Einfachrunde, `2` = Doppelrunde). |
| `players` | List<Player> | Teilnehmende Spieler. |
| `games` | Map<Long, Game> | Kanonisch gespeicherte Partien. |
| `withdrawnPlayerIds` | Set<Long> | IDs vorzeitig zurückgetretener Spieler (`hasLeft = true` in `tournament_player_cross_ref`). |
| `isLocalOnly` | Boolean | Kennzeichnet rein lokale Turniere ohne Server-Sync / Veröffentlichung. |
| `countsForRanking` | Boolean | Gibt an, ob das Turnier in die Jahreswertung einfließt (Standard: `true`). |
| `label` | String | Optionale Turnierbezeichnung (z. B. für freie/Sonderturniere). |

## 2.2 Zustandsmodell der App
Der Turnier-Lifecycle wird über Zustände gesteuert, die im `TournamentStorage` (DataStore) und in der lokalen Room-Datenbank persistiert werden.

| Zustand | Trigger | Auswirkung |
| :--- | :--- | :--- |
| **Unconfigured** | Erststart ohne Server-Konfiguration und ohne Standalone-Offline-Modus | Direkte Navigation auf `SettingsScreen`. |
| **Setup** | App-Start ohne aktives offenes Turnier | Anzeige `TournamentSetupScreen`, Spieler-/Modus-Sync und Prüfung auf offenes Server-Turnier aktiv. |
| **Running** | Klick *„Turnier starten“*, lokales Fortsetzen oder Übernahme (`adoptRemoteTournament`) | Schreibzugriff auf Kreuztabelle, automatischer und manueller Hintergrund-Sync aktiv (sofern nicht lokal/offline). |
| **Finalized** | Erfolgreicher Abschluss (alle Partien gespielt, `POST /finalize` bzw. lokaler Abschluss) oder `HTTP 403` vom Server | Schreibschutz (`Read-only`), PDF-Export und Rückkehr zum Setup möglich. |
| *(Optional V2+: Conflict)* | *(Nur bei gleichzeitigem Schreiben mehrerer Geräte — bewusst nicht Teil von V1)* | *(Konflikt-Dialog mit Force Read / Force Write / Abbruch.)* |

## 2.3 Algorithmen

### 2.3.1 Paarungs-Generierung & Kanonische Speicherung (Round Robin)
Bei Turnierstart werden alle Paarungen nach dem Prinzip „Jeder-gegen-Jeden“ erzeugt.
*   **Einrundig:** `n * (n - 1) / 2` Spiele (`leg = 1`).
*   **Doppelrundig:** `n * (n - 1)` Spiele (`leg = 1` und `leg = 2`).
*   **Kanonisches Datenmodell:** Jede Paarung wird pro Runde (`leg`) als genau **ein** kanonischer Datensatz mit `player1Id < player2Id` in Room persistiert und mit dem WordPress-Backend synchronisiert. Für die Gegenrichtung (`player1Id > player2Id`) wird das Ergebnis in der Domäne (`Tournament.findGame`, `CalculatePlayerPointsUseCase`) automatisch gespiegelt (`result.opposite()`).
*   **Ergebnisnotationen:** Unterstützt werden `1:0`, `0:1`, `0.5:0.5`, `+:-`, `-:+`, `offen` sowie für vorzeitigen Rücktritt `=:=` (ungespieltes Remis). Beim Einlesen wird die Altschreibweise `=` tolerant zu `=:=` normalisiert.
*   **Initialer Sync-Status:** Neu generierte, noch ungespielte Partien (`GameResult.Open`) werden mit `dirty = false` angelegt und erst bei der ersten Ergebniseingabe (`result != GameResult.Open`) oder beim Zurücksetzen einer bereits synchronisierten Partie (`remoteId != null`) auf `dirty = true` gesetzt.
*   Die Generierung erfolgt initial im `CreateNewGamesUseCase`. Bei Nachmeldung eines Spielers (`addPlayerToTournament`) oder Erweiterung auf Doppelrunde (`updateTournamentRounds`) werden fehlende Paarungen analog kanonisch ergänzt.

### 2.3.2 Turnierübernahme bei Gerätewechsel (`adoptRemoteTournament`)
Beim Wechsel auf ein anderes Gerät während eines offenen Turniers übernimmt die App den Serverstand vollständig in Room:
1.  **Spielerabgleich:** Abruf aller Remote-Spieler (`GET /players`) und Aktualisierung bzw. Zuordnung in der lokalen Room-DB.
2.  **Turnier- & Partiedaten:** Abruf von `GET /tournament/{id}` (inkl. `player_ids`, `withdrawn_player_ids`, `mode`, `round_count`, `date`) und `GET /games/{tournament_id}`.
3.  **Transaktionale Rekonstruktion:** Anlegen/Aktualisieren von Turnier, Teilnehmer-Verknüpfungen (inkl. `hasLeft`) und Abgleich der generierten Grundpaarungen mit den Remote-Ergebnissen (`dirty = false`, `remoteId` gesetzt).
4.  **Sitzungsaktivierung:** Speichern der lokalen `tournamentId` (`finalized = false`) im `TournamentStorage` und Navigation zur Kreuztabelle.

*(Hinweis: Ein gleichzeitiger Read-before-Write-Konfliktmerge für parallel schreibende Geräte ist für V1 bewusst nicht umgesetzt.)*

## 2.4 API-Schnittstellen (WordPress Plugin)
Alle regulären Anfragen senden die Header `X-MB-Key` und `X-MB-Api-Version: 1` (bei Inkompatibilität meldet das Plugin `HTTP 426`). Admin-Endpunkte erfordern zusätzlich `X-MB-Maintenance-Key`.

*   **Spieler-Endpunkte:**
    *   `GET /players`: Liefert alle registrierten Spieler (`id`, `forename`, `surname`, `rufname`, `last_participated`).
    *   `POST /player`: Erstellt neue Spieler (`forename`, `surname`, `rufname`). Lehnt Duplikate ab.
    *   `PUT /player/{id}`: Aktualisiert `forename`, `surname`, `rufname` eines Spielers (HTTP 400/404/409 bei Fehlern).
    *   `DELETE /player/{id}` *(Admin)*: Löscht einen unreferenzierten Spieler dauerhaft (HTTP 409 falls noch referenziert).
*   **Turnier- & Partien-Endpunkte:**
    *   `GET /tournaments`: Liefert alle Turniere inkl. `status`, `date`, `mode`, `round_count`, `daily_number`, `label`, `counts_for_ranking`, `player_ids`, `withdrawn_player_ids`.
    *   `GET /tournament/{id}`: Liefert Turnier-Details inkl. `player_ids` und `withdrawn_player_ids`.
    *   `POST /tournament`: Erstellt ein Turnier (`date`, `mode`, `round_count`, `label`, `counts_for_ranking`, `confirm_parallel`, `player_ids`).
    *   `POST /tournament/withdraw`: Markiert einen Spieler serverseitig als zurückgetreten (`has_left = 1`).
    *   `POST /tournament/player`: Meldet einen Spieler nachträglich zu einem laufenden Turnier an.
    *   `GET /games/{tournament_id}`: Liefert alle Spiele und aktuellen Ergebnisse eines Turniers (für Turnierübernahme).
    *   `POST /game`: Erstellt oder aktualisiert Spiele/Ergebnisse im Batch (Upsert). Bei finalisiertem Turnier `HTTP 403`.
    *   `POST /result`: Speichert die finalen Turnierergebnisse (`player_id`, `points`, `rank`) im Batch.
    *   `POST /finalize`: Setzt den Turnierstatus serverseitig auf `finalized`, erzeugt/aktualisiert den WordPress-Beitrag und die Jahresseite.
*   **Modus-Endpunkte:**
    *   `GET /modes`: Liefert alle im Katalog hinterlegten Modi (`id`, `name`).
    *   `POST /mode`: Legt einen neuen Modus an (oder liefert die bestehende ID zurück).
*   **Admin- / Wartungs-Endpunkte (`X-MB-Maintenance-Key`):**
    *   `GET /auth/verify`: Verifiziert den Wartungs-API-Key.
    *   `POST /tournament/reopen`: Öffnet ein abgeschlossenes Turnier serverseitig wieder.
    *   `POST /recreatePosts`: Generiert alle Turnier-Beiträge auf dem Server neu.

## 2.5 Datenfluss, Dirty-Flags, Backups & Fehlerberichterstattung
Änderungen an Partien werden in Room sofort mit einem `dirty`-Flag (`dirty = 1`) versehen. Der Abgleich mit dem WordPress-Backend folgt einem nicht-blockierenden Hintergrund-Konzept:

1.  **Sync-Trigger:**
    *   **Automatisch (Auto-Sync):** Direkt beim Öffnen eines ungesyncten Turniers (`checkInitialStatus`), nach jeder lokalen Ergebniseingabe (`TournamentSyncManager.triggerSync`) sowie automatisch bei Rückkehr der Netzwerkverbindung (`NetworkSyncObserver` via `ConnectivityManager.NetworkCallback`).
    *   **Manuell (On-Demand):** Tippen auf das Sync-Icon in der TopAppBar im Zustand `FAILED`.
2.  **Abhängigkeiten-Auflösung & Serialisierung:**
    *   `TournamentSyncManager` läuft in einem Application-weiten `CoroutineScope(SupervisorJob() + Dispatchers.IO)` (unabhängig vom `viewModelScope`) und serialisiert alle Aufrufe über eine `Mutex`.
    *   Reihenfolge: `SyncPlayersUseCase` → `SyncTournamentUseCase` → `SyncGameResultsUseCase`.
3.  **Batch-Upload & Upsert:**
    *   Alle ausstehenden Partien (`dirty = 1` mit Ergebnis oder bestehender `remoteId`) werden gebündelt an `POST /game` gesendet.
    *   Das WordPress-Plugin führt bei existierender Paarung `(tournament_id, player1_id, player2_id, leg_type)` ein nahtloses Update aus (`updateSingle`).
4.  **Erfolg & Bestätigung:**
    *   Nach Bestätigung wird `dirty = 0` und die `remoteId` gespeichert. Der Status wechselt auf `SYNCED`, sobald `tournament.remoteId != null` und keine `dirty`-Partien mehr offen sind.
5.  **Fehlerbehandlung & Offline-Betrieb:**
    *   HTTP-Fehler werden an der Repository-Grenze in `BackendApiException(httpCode, detailedMessage)` übersetzt.
    *   Bei Netzwerkproblemen verbleiben Spiele auf `dirty = 1` und der Status wechselt auf `FAILED`.
    *   Bei `HTTP 403 Forbidden` (Turnier serverseitig bereits finalisiert) wird das Turnier lokal finalisiert und gesperrt (`SyncStatus.FINALIZED`).
6.  **Zellen-Indikatoren & Präferenzen:**
    *   Erfasste Zellen zeigen einen farbigen Punkt: **Grün** (`0xFF2E7D32`) für synchronisierte Partien (`!dirty`), **Orange / Terziär** für lokal geänderte, noch ungesyncte Partien (`dirty`).
    *   Konfigurierbar über `AppSettingsStorage` (`show_detailed_sync_indicators`, Standard: aktiviert).
7.  **Turnier-Dumps (JSON-Backup & Restore):**
    *   `CreateTournamentDumpUseCase` / `TournamentDumpRepositoryImpl` serialisieren das komplette Turnier als JSON unter `filesDir/tournament_dumps/` (automatisch als Schritt 0 in `FinalizeTournamentUseCase`, inkl. optionaler Bereinigung nach `dump_retention_months`).
    *   Über den Admin-Bereich kann ein JSON-Dump in Room wiederhergestellt und im `TournamentStorage` reaktiviert werden.
8.  **Fehlerberichterstattung & Crash-Diagnose:**
    *   `CrashReportStore` installiert beim App-Start einen `UncaughtExceptionHandler` und legt Absturzberichte lokal ab; `AppLogCollector` liest bereinigte App-Logs.
    *   `ErrorReportSender` bezieht diese Daten über das Domain-Interface `DiagnosticsProvider`, hängt `monatsblitz-diagnose.txt` via `FileProvider` an den E-Mail-Intent (`monatsblitz@kindermaenner.de`) an und bietet Zwischenablage-Fallback.
9.  **QR-Setup:**
    *   `QrSetupParser` (`domain/util/`) parst JSON- oder URI-Payloads (`url`, `key`, optional `mode_type`, `fixed_mode`, `rotation_modes`) aus dem Google Play Services Code Scanner (`GmsBarcodeScanning`, ohne eigene Kamera-Berechtigung).

## 2.6 Modus-Vorabauswahl & Rotations-Algorithmus
Die App unterstützt die automatische Vorauswahl des Spielmodus im `TournamentSetupScreen`:

### 2.6.1 Vorabauswahl-Typen (`ModePreselectionType`)
* `NONE`: Das Modus-Dropdown startet leer; der Benutzer muss manuell wählen.
* `FIXED`: Immer derselbe in den Einstellungen gewählte Modus (z. B. `3+2`) ist vorausgewählt.
* `ROTATION`: Zyklischer Wechsel durch eine geordnete Liste von $N$ Modi (z. B. `["3+2", "5+0"]`).

### 2.6.2 Rotations-Algorithmus (Server als Single Source of Truth)
Zur zuverlässigen Funktion auch bei Gerätewechseln ermittelt die App den nächsten Rotationsmodus anhand der tatsächlichen Turnierhistorie:
1. **Server-Abfrage:** Beim Öffnen des Setup-Screens ruft die App die letzten Turniere vom Server ab (`GET /tournaments`). Im Offline-Zustand wird auf die lokalen Room-Turniere zurückgegriffen.
2. **One-Shot-Filterung:** Die Liste der jüngsten Turniere wird chronologisch rückwärts nach dem ersten Turnier durchsucht, dessen Modus in der konfigurierten `rotationModes`-Liste vorkommt. One-Shot-Sonderturniere (z. B. *„Jubiläumsblitz“*) werden automatisch ignoriert.
3. **Zyklischer Vorschub:**
   $$index_{next} = (index_{letzter} + 1) \pmod N$$
   Wurde kein passendes Turnier gefunden (z. B. Neuinstallation), startet die Rotation beim ersten Eintrag der Liste ($index = 0$).
