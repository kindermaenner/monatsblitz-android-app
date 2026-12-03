# Privacy Policy / Datenschutzerklärung – Monatsblitz

[Deutsch](#deutsch) | [English](#english)

---

<a id="deutsch"></a>
## Datenschutzerklärung für die App „Monatsblitz“

**Stand:** Dezember 2026

Diese Datenschutzerklärung informiert dich darüber, wie die Android-App **Monatsblitz** (`de.kindermaenner.monatsblitz`) mit Daten umgeht.

### 1. Verantwortlicher / Entwickler

**kindermaenner**  
E-Mail: [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)  
Website: https://kindermaenner.de

### 2. Grundsatz: Keine eigenen Server, kein Tracking, keine Werbung

Die Entwickler von **Monatsblitz** betreiben **keine eigenen Server**, auf denen Daten aus der App gesammelt oder gespeichert werden. Die App enthält:

* **keine** Werbenetzwerke,
* **keine** Analyse- oder Tracking-Dienste,
* **keine** automatische Übermittlung von Absturz- oder Nutzungsdaten an die Entwickler.

### 3. Lokal gespeicherte Daten auf dem Gerät

Zur Durchführung von Schachturnieren speichert die App Daten ausschließlich lokal auf deinem Gerät (in einer lokalen Room-Datenbank sowie in den App-Einstellungen via Android DataStore):

* Spielernamen (z. B. Vor- und Nachname) und Teilnahme- bzw. Rücktrittsstatus,
* Turnierdaten (Datum, Spielmodus, Rundenanzahl, Partieergebnisse, Ranglisten),
* App-Einstellungen (z. B. Anzeigeoptionen, Offline-Modus),
* optional (nur bei Nutzung eines Vereins-Backends): die konfigurierte Server-URL sowie die zugehörigen API-Schlüssel,
* optional lokal erzeugte Turnier-Exporte (PDF-/Dump-Dateien).

Im **dauerhaften Offline-Modus** verlassen keinerlei Daten das Gerät.

### 4. Optionale Synchronisation mit einem Vereins-Server (WordPress-Plugin)

Nur wenn du in den Einstellungen (manuell oder per QR-Code) aktiv einen eigenen Vereins-Server mit dem Monatsblitz-WordPress-Plugin verbindest, überträgt die App per verschlüsselter HTTPS-Verbindung:

* Spielerdaten (Vor- und Nachname),
* Turnierdaten, Spielmodi, Partieergebnisse und Endtabellen,
* den konfigurierten API-Schlüssel zur Authentifizierung.

Die Daten werden ausschließlich an den **von dir bzw. deinem Verein selbst konfigurierten Server** übertragen. Für die Verarbeitung, Speicherung und Veröffentlichung der Daten auf diesem Server ist der jeweilige Betreiber des Servers (z. B. der Schachverein) datenschutzrechtlich verantwortlich.

### 5. Optionale Funktionen

* **QR-Code-Scanner (Server-Einrichtung):** Zum optionalen Einscannen der Konfigurationsdaten nutzt die App den *Google Play Services Code Scanner*. Der Scan erfolgt direkt auf dem Gerät über die Google Play-Dienste; die App selbst fordert keine eigene Kamera-Berechtigung an und speichert keine Kamerabilder.
* **PDF-Export & Teilen:** Wenn du eine Turnierauswertung exportierst oder teilst, öffnet die App den Standard-Teilen-Dialog von Android. Erst durch deine aktive Auswahl werden Daten an die von dir gewählte Ziel-App übergeben.
* **Freiwillige Fehlerberichte:** Über „Fehler an Entwickler melden“ kannst du freiwillig eine vorbefüllte E-Mail an `monatsblitz@kindermaenner.de` in deiner E-Mail-App erstellen (inkl. Fehlermeldung, App-Version, Android-Version, Gerätemodell und ggf. Server-Adresse). Ein Versand erfolgt nur, wenn du die E-Mail selbst abschickst. Die übermittelten Angaben werden ausschließlich zur Fehleranalyse und Beantwortung deiner Anfrage verwendet und anschließend gelöscht.

### 6. Berechtigungen

Die App verwendet ausschließlich die Standardberechtigungen:

* `INTERNET` – für die optionale Synchronisation mit dem konfigurierten Vereins-Server über HTTPS,
* `ACCESS_NETWORK_STATE` – zur Erkennung der Internetverbindung für den automatischen Hintergrund-Sync.

### 7. Speicherdauer und Löschung

* **Lokale Daten:** Alle lokal gespeicherten Daten kannst du jederzeit über die Android-App-Einstellungen (*Speicher → Daten löschen*) oder durch Deinstallation der App vollständig entfernen.
* **Daten auf einem Vereins-Server:** Für Auskunft, Berichtigung oder Löschung von Daten, die an ein Vereins-Backend übertragen wurden, wende dich bitte direkt an den jeweiligen Verein als Betreiber des Servers.

### 8. Kontakt & Betroffenenrechte

Bei Fragen zum Datenschutz oder zu deinen Rechten nach der DSGVO (Auskunft, Berichtigung, Löschung, Einschränkung der Verarbeitung) erreichst du uns unter:

**E-Mail:** [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)

---

<a id="english"></a>
## Privacy Policy for the "Monatsblitz" App

**Last updated:** December 2026

This privacy policy explains how the Android app **Monatsblitz** (`de.kindermaenner.monatsblitz`) handles data.

### 1. Developer / Contact

**kindermaenner**  
Email: [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)  
Website: https://kindermaenner.de

### 2. Core Principle: No Developer Servers, No Tracking, No Ads

The developers of **Monatsblitz** do **not** operate any servers that collect or store data from the app. The app contains:

* **no** advertising SDKs,
* **no** analytics or tracking services,
* **no** automatic transmission of crash or usage data to the developers.

### 3. Data Stored Locally on Your Device

To run chess tournaments, the app stores data exclusively on your device (in a local Room database and Android DataStore preferences):

* Player names (e.g. first and last name) and participation/withdrawal status,
* Tournament data (date, game mode, round count, game results, rankings),
* App settings (e.g. display preferences, offline mode),
* Optional (only when using a club backend): the configured server URL and associated API keys,
* Optional locally generated tournament exports (PDF/dump files).

In **standalone offline mode**, no data ever leaves your device.

### 4. Optional Synchronization with a Club Server (WordPress Plugin)

Only if you actively configure a club server running the Monatsblitz WordPress plugin (manually or via QR code) does the app transmit the following data over an encrypted HTTPS connection:

* Player data (first and last name),
* Tournament data, game modes, game results, and final rankings,
* The configured API key for authentication.

This data is sent exclusively to the **server configured by you or your club**. The operator of that server (e.g. your chess club) is solely responsible for the processing, storage, and publication of data on that server.

### 5. Optional Features

* **QR Code Scanner (Server Setup):** For optional setup via QR code, the app uses the *Google Play Services Code Scanner*. Scanning is performed on-device via Google Play Services; the app does not request a camera permission of its own and does not store camera images.
* **PDF Export & Sharing:** When you export or share tournament results, the app opens Android's standard share sheet. Data is only passed to the target app you actively select.
* **Voluntary Error Reports:** Using "Report error to developer" opens a pre-filled email draft to `monatsblitz@kindermaenner.de` in your email app (containing the error message, app version, Android version, device model, and server URL if applicable). Nothing is sent unless you actively send the email. Any information you send is used solely to diagnose the issue and respond to your inquiry, and is deleted afterwards.

### 6. Permissions

The app uses only standard network permissions:

* `INTERNET` – for optional synchronization with your configured club server over HTTPS,
* `ACCESS_NETWORK_STATE` – to detect network connectivity for automatic background sync.

### 7. Data Retention and Deletion

* **Local data:** You can delete all locally stored data at any time via Android's app settings (*Storage → Clear data*) or by uninstalling the app.
* **Data on a club server:** To request access, correction, or deletion of data synchronized to a club backend, please contact the respective club operating that server.

### 8. Contact & Data Subject Rights

If you have any questions about privacy or wish to exercise your rights under the GDPR (access, rectification, erasure, restriction of processing), please contact us at:

**Email:** [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)
