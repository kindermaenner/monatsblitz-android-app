# 7. Verteilungssicht
Die Anwendung läuft als monolithische APK/AAB auf Android-Endgeräten (`usesCleartextTraffic="false"`). Die Kommunikation mit einem konfigurierbaren WordPress-Server (Setup per QR-Code oder Einstellungen) erfolgt verschlüsselt via HTTPS mit den Headern `X-MB-Key` und `X-MB-Api-Version: 1` (sowie `X-MB-Maintenance-Key` für geschützte Admin-Aktionen). Im Standalone-Offline-Modus erfolgt keinerlei Netzwerkkommunikation.

## Release und Verteilung
Ein Tag `vX.Y.Z` löst [release.yml](../../.github/workflows/release.yml) aus. Der Workflow nutzt das zentrale Template `kindermaenner/ci-templates/.github/workflows/android-release.yml` und führt aus:

1. Build und Signierung von APK und AAB mit dem Release-Keystore (`monatsblitz-android-app-release.jks`, GitHub Secrets `RELEASE_KEYSTORE_*`). Der `versionCode` wird aus dem Tag berechnet (`major*10000 + minor*100 + patch`, z. B. `v1.0.3` → `10003`) und muss bei jedem Release steigen.
2. GitHub Release mit APK, AAB und `mapping.txt`.
3. FTP-Upload nach `kindermaenner.de/app-downloads/monatsblitz`.
4. **Google Play Upload** (Package `de.kindermaenner.monatsblitz`): AAB und `mapping.txt` gehen in den Track `internal` mit Status `completed`. Die englischen Release Notes (Locale `en-US`, Parameter `play-release-notes-locale`) stammen aus der Beschreibung des GitHub Releases. Sie sind auf 500 Zeichen begrenzt, ein leerer oder längerer Text bricht den Upload ab.

Der Play-Upload authentifiziert sich über das Dienstkonto aus dem Secret `PLAY_SERVICE_ACCOUNT_JSON`. Das Dienstkonto muss in der Play Console für die App eingeladen sein und die Google Play Android Developer API muss im Google-Cloud-Projekt aktiviert sein. Der erste Release wurde manuell hochgeladen (`versionCode` 10002), der automatische Upload startet mit `v1.0.3`.
