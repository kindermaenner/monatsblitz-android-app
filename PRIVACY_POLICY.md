# Datenschutzerklärung für die App „Monatsblitz“

**Stand:** Dezember 2026

Diese Datenschutzerklärung informiert dich darüber, wie die Android-App **Monatsblitz** (`de.kindermaenner.monatsblitz`) mit Daten umgeht.

## 1. Verantwortlicher / Entwickler

**kindermaenner**  
E-Mail: [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)  
Website: https://kindermaenner.de

## 2. Grundsatz: Keine eigenen Server, kein Tracking, keine Werbung

Die Entwickler von **Monatsblitz** betreiben **keine eigenen Server**, auf denen Daten aus der App gesammelt oder gespeichert werden. Die App enthält:

* **keine** Werbenetzwerke,
* **keine** Analyse- oder Tracking-Dienste,
* **keine** automatische Übermittlung von Absturz- oder Nutzungsdaten an die Entwickler.

## 3. Lokal gespeicherte Daten auf dem Gerät

Zur Durchführung von Schachturnieren speichert die App Daten ausschließlich lokal auf deinem Gerät (in einer lokalen Room-Datenbank sowie in den App-Einstellungen via Android DataStore):

* Spielernamen (z. B. Vor- und Nachname) und Teilnahme- bzw. Rücktrittsstatus,
* Turnierdaten (Datum, Spielmodus, Rundenanzahl, Partieergebnisse, Ranglisten),
* App-Einstellungen (z. B. Anzeigeoptionen, Offline-Modus),
* optional (nur bei Nutzung eines Vereins-Backends): die konfigurierte Server-URL sowie die zugehörigen API-Schlüssel,
* optional lokal erzeugte Turnier-Exporte (PDF-/Dump-Dateien).

Im **dauerhaften Offline-Modus** verlassen keinerlei Daten das Gerät.

## 4. Optionale Synchronisation mit einem Vereins-Server (WordPress-Plugin)

Nur wenn du in den Einstellungen (manuell oder per QR-Code) aktiv einen eigenen Vereins-Server mit dem Monatsblitz-WordPress-Plugin verbindest, überträgt die App per verschlüsselter HTTPS-Verbindung:

* Spielerdaten (Vor- und Nachname),
* Turnierdaten, Spielmodi, Partieergebnisse und Endtabellen,
* den konfigurierten API-Schlüssel zur Authentifizierung.

Die Daten werden ausschließlich an den **von dir bzw. deinem Verein selbst konfigurierten Server** übertragen. Für die Verarbeitung, Speicherung und Veröffentlichung der Daten auf diesem Server ist der jeweilige Betreiber des Servers (z. B. der Schachverein) datenschutzrechtlich verantwortlich.

## 5. Optionale Funktionen

* **QR-Code-Scanner (Server-Einrichtung):** Zum optionalen Einscannen der Konfigurationsdaten nutzt die App den *Google Play Services Code Scanner*. Der Scan erfolgt direkt auf dem Gerät über die Google Play-Dienste; die App selbst fordert keine eigene Kamera-Berechtigung an und speichert keine Kamerabilder.
* **PDF-Export & Teilen:** Wenn du eine Turnierauswertung exportierst oder teilst, öffnet die App den Standard-Teilen-Dialog von Android. Erst durch deine aktive Auswahl werden Daten an die von dir gewählte Ziel-App übergeben.
* **Freiwillige Fehlerberichte:** Über „Fehler an Entwickler melden“ kannst du freiwillig eine vorbefüllte E-Mail an `monatsblitz@kindermaenner.de` in deiner E-Mail-App erstellen (inkl. Fehlermeldung, App-Version, Android-Version, Gerätemodell und ggf. Server-Adresse). Ein Versand erfolgt nur, wenn du die E-Mail selbst abschickst. Die übermittelten Angaben werden ausschließlich zur Fehleranalyse und Beantwortung deiner Anfrage verwendet und anschließend gelöscht.

## 6. Berechtigungen

Die App verwendet ausschließlich die Standardberechtigungen:

* `INTERNET` – für die optionale Synchronisation mit dem konfigurierten Vereins-Server über HTTPS,
* `ACCESS_NETWORK_STATE` – zur Erkennung der Internetverbindung für den automatischen Hintergrund-Sync.

## 7. Speicherdauer und Löschung

* **Lokale Daten:** Alle lokal gespeicherten Daten kannst du jederzeit über die Android-App-Einstellungen (*Speicher → Daten löschen*) oder durch Deinstallation der App vollständig entfernen.
* **Daten auf einem Vereins-Server:** Für Auskunft, Berichtigung oder Löschung von Daten, die an ein Vereins-Backend übertragen wurden, wende dich bitte direkt an den jeweiligen Verein als Betreiber des Servers.

## 8. Kontakt & Betroffenenrechte

Bei Fragen zum Datenschutz oder zu deinen Rechten nach der DSGVO (Auskunft, Berichtigung, Löschung, Einschränkung der Verarbeitung) erreichst du uns unter:

**E-Mail:** [monatsblitz@kindermaenner.de](mailto:monatsblitz@kindermaenner.de)
