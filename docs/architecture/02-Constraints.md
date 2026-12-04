# 2. Randbedingungen
*   **Plattform:** Android (`minSdk 26`, `targetSdk 36`, `compileSdk 37`).
*   **Sprache & Build:** Kotlin `2.4.x`, Java 17 Toolchain, KSP.
*   **UI-Framework:** Jetpack Compose mit **Material 3** (verbindlicher Design-Standard, siehe ADR-004).
*   **Navigation:** Typsichere Jetpack Navigation Compose (`@Serializable` Routen, siehe ADR-003).
*   **Persistenz:** Room Database (aktuell Schema-Version 12 mit expliziten Migrationen ohne destruktiven Fallback) sowie Jetpack DataStore (Preferences).
*   **Netzwerk & Serialisierung:** Retrofit 3 mit OkHttp 5 und Kotlinx Serialization (HTTPS erzwungen, `usesCleartextTraffic="false"`).
*   **QR-Setup:** Google Play Services Code Scanner (`play-services-code-scanner`, keine eigene `CAMERA`-Berechtigung erforderlich).
