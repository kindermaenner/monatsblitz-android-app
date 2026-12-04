# 1. Funktionale Anforderungen - Monatsblitz Android App

Dieses Dokument beschreibt die funktionalen Anforderungen an die Monatsblitz Android App zur Durchführung von Schachturnieren.

## 1.1 Übersicht
Die App dient als mobiles Werkzeug für Turnierleiter, um monatliche Blitzschachturniere vor Ort durchzuführen, Ergebnisse zu erfassen und diese final an eine WordPress-Instanz zu übertragen. Ein Fokus liegt auf der vollen Offline-Fähigkeit (inkl. dauerhaftem Standalone-Offline-Modus ohne Server) sowie der nahtlosen Übernahme offener Turniere bei einem Gerätewechsel.

## 1.2 Turnier-Lebenszyklus

### Phase 1: Turniervorbereitung (Setup)
*   **Spielerauswahl, Suche, Filter & Sortierung:**
    *   Der Turnierleiter wählt Teilnehmer aus der lokal synchronisierten Spielerliste aus.
    *   **Suche:** Umlaut-tolerante Volltextsuche über Vorname, Nachname und Rufname (`ä↔ae/a`, `ö↔oe/o`, `ü↔ue/u`, `ß↔ss`).
    *   **Filter:** Umschaltbar zwischen *Aktiv* (Teilnahme innerhalb der konfigurierbaren Zeitspanne `activePlayersCutoffMonths`, Standard 12 Monate), *Ausgewählt* und *Alle*.
    *   **Sortierung:** Nach Vorname oder Nachname, auf- oder absteigend (`A–Z` / `Z–A`), dauerhaft in den Einstellungen gespeichert.
*   **Spieler-Synchronisation:** Die Liste der bestehenden Spieler (inkl. `rufname` und `lastParticipated`) wird automatisch und bei Bedarf manuell (Sync-Button in der TopBar) mit dem WordPress-Backend synchronisiert.
*   **Spielerneuanlage:**
    *   Turnierleiter können neue Spieler manuell in der App anlegen (Vorname, Nachname, optionaler Rufname). Diese werden lokal gespeichert und bei Online-Turnieren an WordPress übertragen.
    *   **Namenseindeutigkeit:** Es darf keine zwei Spieler mit identischem Tripel aus `(vorname, name, rufname)` geben (getrimmt, case-insensitive). Namensgleiche Personen werden über ihren Rufnamen eindeutig unterschieden. Die Neuanlage eines Duplikats wird mit einer Fehlermeldung unterbunden.
*   **Spielerdaten bearbeiten & löschen:**
    *   **Bearbeiten (jederzeit möglich):** Über das 3-Punkte-Menü neben einem Spieler im Setup können Vorname, Nachname und Rufname jederzeit korrigiert werden. Rein lokale Spieler werden nur lokal aktualisiert; Online-Spieler werden lokal gespeichert und mit dem Server synchronisiert (`PUT /player/{id}`).
    *   **Löschen (nur außerhalb von Turnieren):** Über das 3-Punkte-Menü im Setup ist die Option *„Löschen“* nur sichtbar, wenn sie erlaubt ist:
        *   Rein lokale (sowie noch nicht synchronisierte) Spieler dürfen von jedem Nutzer gelöscht werden.
        *   Synchronisierte Online-Spieler dürfen ausschließlich im **Admin-Modus** (`X-MB-Maintenance-Key`) bei aktiver Serververbindung gelöscht werden und nur dann, wenn der Spieler auf dem Server nirgends (Turniere, Partien, Ergebnisse) referenziert wird (`DELETE /player/{id}`, sonst `409 Conflict`).
        *   Auf dem Server gelöschte Spieler werden beim nächsten Spieler-Sync automatisch auch lokal auf anderen Geräten bereinigt.
*   **Modus-Konfiguration & Dynamische Modi:**
    *   **Auswahlliste:** Dropdown mit allen bekannten Modi (z. B. `"3+2"`, `"5+0"`, `"10+0"`).
    *   **Neuen Modus hinzufügen:** Über *„+ Neuer Modus“* im Dropdown können direkt neue Modi angelegt werden:
        *   **Dauerhaft speichern (Standard):** Nach Bestätigungsabfrage wird der Modus in der lokalen DB gesichert und via `POST /mode` mit dem WordPress-Server synchronisiert.
        *   **Einmalig (One-Shot):** Ohne Serverübertragung oder dauerhafte Speicherung direkt für das aktuelle Turnier verwendbar (z. B. *„Jubiläumsblitz“*, *„Weihnachtsturnier“*).
    *   **Automatische Vorabauswahl (in den Einstellungen konfigurierbar):**
        *   *Keine:* Dropdown startet unselektiert.
        *   *Fester Modus:* Immer derselbe Modus ist standardmäßig vorausgewählt.
        *   *Rotation:* Wechselt automatisch zyklisch durch eine Liste konfigurierter Modi (z. B. alternierend `3+2` und `5+0`). Die Ermittlung des letzten Modus erfolgt anhand der jüngsten Turniere auf dem WordPress-Server (Single Source of Truth), wodurch auch Gerätewechsel fehlerfrei unterstützt werden. One-Shot-Turniere werden bei der Rotationsermittlung automatisch übersprungen.
    *   **Turnier-Optionen:**
        *   **Format:** Einrundig oder Doppelrundig (Round Robin).
        *   **Lokal-Modus pro Turnier (`isLocalOnly`):** Einzelne Turniere können auch bei konfiguriertem Server rein lokal ohne Website-Veröffentlichung gespielt werden.
        *   **Jahreswertung & Bezeichnung:** Option *„Zählt für Jahreswertung“* (`countsForRanking`) sowie optionales Turnier-Label (`label`, z. B. für freie/Sonderturniere).
        *   **Parallele Turniere am selben Tag:** Existiert am gewählten Datum bereits ein offenes Turnier auf dem Server, fragt ein Bestätigungsdialog (*„Paralleles Turnier starten?“*), bevor ein weiteres Turnier angelegt wird (`confirm_parallel`).
*   **Turnierstart:** Mit dem Start werden alle notwendigen Paarungen (jeder gegen jeden) initial ohne Ergebnis erzeugt. Werden rein lokale Spieler in ein Online-Turnier aufgenommen, werden sie automatisch für den Server-Sync hochgestuft (`promoteLocalPlayer`).

### Phase 2: Durchführung (Aktiv)
*   **Ergebniserfassung (Kreuztabelle):**
    *   Anzeige aller Paarungen in einer Matrix-Ansicht (Crosstable); bei Doppelrunden Umschaltung zwischen *Runde 1* und *Runde 2*.
    *   Eingabe von Ergebnissen (`1:0`, `0:1`, `½:½`, `+:-`, `-:+`, `=:=`) sowie Zurücksetzen auf `offen`.
    *   Ergebnisse werden sofort in der lokalen Datenbank persistiert (Single Source of Truth).
*   **Spieler-Aktionen während des Turniers (Bearbeiten & Vorzeitiger Rücktritt):**
    *   Durch Klick auf den Spielernamen in der Kreuztabelle öffnet sich ein Aktionsmenü mit *„Spielerdaten bearbeiten“* (jederzeit im offenen Turnier, inkl. direkter Übernahme in Kreuztabelle/Rangliste und Sync für Online-Spieler) sowie – für aktive Spieler – *„Spieler zurückziehen“*. Das Löschen von Spielern ist während eines Turniers nicht möglich.
    *   Automatische Wertung offener Partien bei Rücktritt nach Auswahl:
        *   Ungespieltes Remis (`=:=`, 0.5 Punkte für beide Spieler, *Kulanz / Jugend*).
        *   Kampflose Niederlage (`-:+`, 0 Punkte für den Aussteigenden, 1 Punkt für Gegner, *Standard*).
    *   Kennzeichnung ausgetretener Spieler mit `(z)` (*zurückgetreten*) in Kreuztabelle, Rangliste, PDF-Export und WordPress-Beiträgen.
*   **Turnier im laufenden Betrieb anpassen (Overflow-Menü):**
    *   **Spieler nachträglich hinzufügen:** Bestehende oder neu angelegte Spieler können in ein laufendes Turnier nachgemeldet werden (`POST /tournament/player`); fehlende Paarungen werden automatisch ergänzt.
    *   **Rundenanzahl wechseln:** Ein laufendes Turnier kann von Einfachrunde auf Doppelrunde erweitert oder (mit Warnhinweis bei bereits gespielten Runde-2-Partien) auf Einfachrunde reduziert werden.
*   **Live-Ranking:**
    *   Aufruf der aktuellen Rangliste jederzeit während des laufenden Turniers.
    *   Berechnung nach Punkten (Sieg = 1.0, Remis = 0.5, Niederlage = 0.0).
    *   Verwendung von **Standard Competition Ranking** (mit Platz-Lücken bei Punktgleichheit, z. B. 1, 1, 3, 4).
    *   Keine Verwendung von Feinwertungen (wie Sonneborn-Berger).
*   **Synchronisation während der Durchführung:**
    *   Automatischer, nicht-blockierender Hintergrund-Sync nach Turnierstart, jeder Ergebniseingabe sowie bei Rückkehr der Netzwerkverbindung (`NetworkSyncObserver`).
    *   Manuelles Auslösen per Tippen auf das Status-Icon in der TopBar (insbesondere im Zustand `FAILED`).
    *   Visuelle Rückmeldung über den aktuellen Synchronisationsstatus (`SYNCED`, `SYNCING`, `FAILED`, `FINALIZED`).

### Phase 3: Abschluss (Finalisierung)
*   **Vollständigkeitsregel:** Ein Turnier darf per Definition erst abgeschlossen werden, wenn **alle Partien gespielt oder gewertet** sind (`openGamesCount == 0`). Erst dann ist die Schaltfläche *„Turnier abschließen“* im Ranglisten-Screen verfügbar.
*   **Automatisches Backup vor Finalisierung:** Vor der Übertragung an den Server (bzw. dem lokalen Abschluss) legt die App automatisch einen JSON-Dump des kompletten Turniers ab.
*   **Manueller Abschluss & Datenübertragung:** Der Turnierleiter löst den Abschluss explizit nach Bestätigungsdialog aus. Bei Online-Turnieren werden ggf. noch ausstehende Spieler, Turnierdaten und Partien synchronisiert (inkl. Pre-Finalize-Prüfung auf ungesyncte Partien), anschließend die Gesamtergebnisse (`POST /result`) und die Finalisierung (`POST /finalize`) an WordPress gesendet.
*   **Schreibschutz:** Nach erfolgreichem Abschluss ist das Turnier in der App und auf dem Server abgeschlossen (Read-only).
*   **PDF-Export:**
    *   Turnierergebnisse können jederzeit aus der Ranglisten-Ansicht (sowie im Erfolgsdialog nach dem Abschluss) als A4-PDF exportiert und geteilt/gedruckt werden.
    *   Das PDF enthält den Turnierkopf, den Endstand (Rangliste) sowie die Kreuztabelle(n) mit einheitlichen vollen Spielernamen (`Vorname Nachname`) und `(z)`-Kennzeichnung für zurückgetretene Spieler.
    *   Die Kreuztabelle ist nach der Rangliste sortiert (eindeutige Zuordnung über `playerId`). Bei Doppelrunden (`rounds == 2`) wird je Runde eine eigene Kreuztabelle mit Rundenpunkten erzeugt, bei Bedarf automatisch auf mehreren Seiten.

## 1.3 Startverhalten, Sitzungsmanagement & Gerätewechsel
*   **Erststart-Routing:** Ist weder ein WordPress-Server (URL + API-Key) noch der dauerhafte Offline-Modus konfiguriert, startet die App direkt in den **Einstellungen**, sodass der Nutzer per QR-Code, manueller Eingabe oder Ein-Klick-Offline-Modus starten kann.
*   **Status-Prüfung:** Beim App-Start wird der Zustand des letzten Turniers aus dem lokalen Speicher (`TournamentStorage`) ermittelt und – im Online-Betrieb – gegen den Serverstatus abgeglichen.
*   **Automatisches Fortsetzen lokaler Turniere:**
    *   Existiert ein lokales, nicht finalisiertes Turnier (und ist es im Online-Betrieb auf dem Server noch `open`), startet die App direkt in **Phase 2 (Kreuztabelle)**.
    *   Ist kein offenes Turnier vorhanden oder wurde es bereits finalisiert, startet die App in **Phase 1 (Setup)**.
*   **Übernahme offener Server-Turniere bei Gerätewechsel (*„Turnier fortsetzen“*):**
    *   Liegt auf dem WordPress-Server ein offenes Turnier vor, das lokal noch nicht geführt wird:
        *   **2-Phasen-Start (Setup-Screen):** Der Setup-Screen prüft initial kurz den Serverzustand (*„Prüfe auf laufendes Turnier…“*). Erst nach negativem Befund wird die Eingabemaske freigeschaltet.
        *   **Übernahme-Dialog:** Liegt ein offenes Turnier vor, wird ein Info-Dialog mit Datum, Modus und tatsächlicher Teilnehmeranzahl angezeigt. Der Nutzer kann das Turnier samt Teilnehmerliste, Rücktritten und allen bisherigen Ergebnissen auf das Gerät übernehmen oder stattdessen ein neues Turnier starten.
        *   **Automatisches Übernehmen (Einstellung):** Über `autoAdoptOpenTournament` kann festgelegt werden, dass offene Server-Turniere beim Start ohne Rückfrage direkt übernommen werden.
        *   **Lade-Sperre:** Während des Übernahme- und Vorbereitungsvorgangs sperrt ein modales Vollbild-Overlay alle Touches und Zurück-Eingaben.

## 1.4 Synchronisation und Live-Status
*   **Hintergrund-Synchronisation:** Nach jeder Ergebniseingabe werden geänderte Partien automatisch im Hintergrund (Application-weiter Scope im `TournamentSyncManager`) übertragen. Die UI bleibt jederzeit bedienbar. Bei Verbindungsrückkehr stößt der `NetworkSyncObserver` den Abgleich automatisch an.
*   **Status-Visualisierung:**
    *   Ein Symbol in der Kopfzeile (`TopAppBar`) visualisiert jederzeit den aktuellen Zustand: `SYNCED` (Wolke mit Haken), `SYNCING` (Ladekreis), `FAILED` (Warnung) und `FINALIZED` (Schloss). Im lokalen / Offline-Modus wird das Symbol ausgeblendet.
    *   Tippen auf das Symbol im Zustand `FAILED` löst einen manuellen Synchronisationsversuch aus.
    *   **Detaillierte Zellen-Indikatoren:** Jede Zelle mit erfasstem Ergebnis zeigt einen farbigen Statuspunkt: **Grün** signalisiert eine erfolgreich synchronisierte Partie (`!dirty`), **Orange / Terziär** eine lokale, noch ausstehende Änderung (`dirty`). Diese Anzeige ist in den Einstellungen konfigurierbar (`showDetailedSyncIndicators`, Standard: aktiviert).
*   **Korrekturfreundlichkeit:** Vor der Finalisierung können Ergebnisse jederzeit korrigiert oder zurückgesetzt werden. Das Backend führt nahtlose Upserts ohne Fehler durch.
*   **Abgrenzung Multi-Device:**
    *   **Unterstützt:** Nahtloser **Gerätewechsel** (Übergabe eines offenen Turniers auf ein anderes Gerät via *„Turnier fortsetzen“*).
    *   **Bewusst nicht Teil von V1:** Gleichzeitiges paralleles Schreiben mehrerer Geräte in dasselbe Turnier inkl. Konfliktlösungsdialog (`Conflict` / Read-before-Write-Merge). Dieser Anwendungsfall ist für die Vereinspraxis nicht relevant (ggf. V2+).

## 1.5 Datenintegrität, Offline-Betrieb & Backups
*   **Offline-First:** Alle Aktionen während Phase 1 und Phase 2 sind vollständig ohne aktive Internetverbindung möglich. Die lokale Room-Datenbank ist die Single Source of Truth.
*   **Standalone-Offline-Modus (*„Dauerhafter Offline-Betrieb“*):** Vollständiger Betrieb ohne Server-/WordPress-Konfiguration (keine Netzwerkanfragen, lokale Spieler bleiben dauerhaft lokal, PDF-Export nach Turnierende).
*   **Per-Turnier-Lokalmodus:** Auch bei konfiguriertem Server kann jedes einzelne Turnier lokal gespielt werden (`isLocalOnly`).
*   **Turnier-Backups (JSON-Dumps):** Vor jeder Finalisierung wird ein vollständiger JSON-Dump lokal gespeichert. In den Einstellungen lassen sich vorhandene Dumps einsehen, teilen und automatisch bereinigen (`autoCleanupDumps`, `dumpRetentionMonths`, Standard 3 Monate).

## 1.6 Fehlerbehandlung, Crash-Diagnose und Fehlerberichte
*   **Transparente Fehlerinformation:** Fehlermeldungen bei Serverinteraktionen kombinieren HTTP-Status und die genauen Fehlermeldungen des WordPress-Plugins (`WP_Error`-Body).
*   **Absturz- und Log-Diagnose:** Ein globaler `UncaughtExceptionHandler` (`CrashReportStore`) speichert Absturzberichte lokal; `AppLogCollector` erfasst aktuelle, bereinigte App-Logs.
*   **Fehler an Entwickler melden:** In relevanten Fehlerdialogen (Finalisierung, Turnierübernahme) sowie in den Einstellungen (*Hilfe & Feedback*) erzeugt `ErrorReportSender` eine vorbefüllte E-Mail an `monatsblitz@kindermaenner.de` samt optionalem Diagnose-Anhang (`monatsblitz-diagnose.txt` via `FileProvider`) und Zwischenablage-Fallback.

## 1.7 Konfiguration, QR-Setup & Admin- / Wartungsmodus
*   **QR-Code-Setup:** Scannen des QR-Codes aus dem WordPress-Admin-Bereich übernimmt Server-URL, API-Key und optional die Vereins-Vorabauswahl für Turniermodi (`NONE`, `FIXED`, `ROTATION`), testet die Verbindung und startet initialen Spieler-/Modus-Sync.
*   **Verbindungstest & API-Versionierung:** Beim Testen und Speichern prüft die App die Verbindung gegen `GET /players` inkl. API-Versions-Header (`X-MB-Api-Version: 1`, dedizierte Meldung bei `HTTP 426`).
*   **Admin- / Wartungsmodus (`X-MB-Maintenance-Key`):**
    *   Freischaltung in den Einstellungen nach serverseitiger Verifizierung (`GET /auth/verify`), jederzeit wieder sperrbar.
    *   Ermöglicht geschützte Wartungsaktionen:
        *   **Online-Spieler löschen** (`DELETE /player/{id}`, nur unreferenziert).
        *   **Abgeschlossenes Turnier wieder öffnen** (`POST /tournament/reopen`) und lokal reaktivieren.
        *   **Alle WordPress-Turnierbeiträge neu generieren** (`POST /recreatePosts`).
        *   **Turnier-Backup (JSON-Dump) wiederherstellen** (Import in die lokale Datenbank zur erneuten Synchronisation/Bearbeitung).

## 1.8 Nutzerführung & Kontextbezogene Hilfe
*   **Grundsatz:** Die App verzichtet bewusst auf ein Erststart-Tutorial und eine zentrale FAQ-Rubrik. Jede Einstellung wird einzeln auf ihren tatsächlichen Erklärungsbedarf geprüft, sodass die Oberfläche übersichtlich bleibt.
*   **Kontextbezogene Hilfe via Bottom Sheet:** Bei komplexeren Einstellungen öffnet ein dezentes `?`-Icon neben der Überschrift ein Material-3-`ModalBottomSheet` mit einer kurzen, praxisnahen Erklärung aus Sicht eines Schachturnierleiters.
*   **Gezielte Hilfepunkte in den Einstellungen:**
    *   **Betriebsmodus:** Unterschied zwischen *WordPress-Vereinswebsite*, *Dauerhafter Offline-Betrieb* und dem lokalen Austragen eines einzelnen Turniers; Hinweis auf jederzeitigen Wechsel.
    *   **WordPress & QR-Code:** Kompakter Hinweis direkt am Button *„QR-Code scannen“*, wo der Code im WordPress-Admin zu finden ist.
    *   **Offene Server-Turniere automatisch fortsetzen:** Erklärung, wann offene Server-Turniere entstehen (z. B. Gerätewechsel) und wie sich die App bei deaktivierter Automatik verhält.
    *   **Übertragungsstatus / Sync-Indikatoren:** Kurze Legende zu den Statussymbolen und -punkten in der Kreuztabelle.
    *   **Turnier-Vorauswahl (insb. Rotation):** Funktionsweise von *Keine*, *Fester Modus* und *Rotation* inkl. Reihenfolge, Server-Abgleich und Überschreibbarkeit beim Turnierstart.
    *   **Turnier-Datensicherung:** Zweck der automatischen Sicherung vor dem Abschließen und der Teilen-Funktion.
*   **Sprache & Klarheit:** Einheitliche, verständliche Begriffe (*Abschließen*, *Sicherungen*, *Vereinswebsite*) und ausschließlich generische Beispielnamen in Hinweistexten. Admin-/Wartungsfunktionen werden klar als *„für den normalen Turnierbetrieb nicht erforderlich“* abgegrenzt.
