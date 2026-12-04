# monatsblitz-android-app

![Coverage](https://raw.githubusercontent.com/kindermaenner/sonar-badges/main/badges/monatsblitz-android/coverage.svg)
![Bugs](https://raw.githubusercontent.com/kindermaenner/sonar-badges/main/badges/monatsblitz-android/bugs.svg)
![Code Smells](https://raw.githubusercontent.com/kindermaenner/sonar-badges/main/badges/monatsblitz-android/code_smells.svg)
![Security Hotspots](https://raw.githubusercontent.com/kindermaenner/sonar-badges/main/badges/monatsblitz-android/security_hotspots.svg)

The android app for blitz chess tournaments which are stored in the  WordPress database and uses the plugins REST api to store the results and create a post for them.

## Motivation
The motivation and overall project context are documented in the [Monatsblitz WordPress plugin](https://github.com/kindermaenner/monatsblitz-wp-plugin) repository. This README focuses solely on the Android application and its technical implementation.

## Project Overview
**Monatsblitz** is a specialized Android application designed for chess clubs (specifically SG Königslutter) to manage their monthly blitz chess tournaments. It serves as a mobile client that operates primarily offline during tournaments and synchronizes data with a central WordPress-based backend.

## Key Features
*   **Player Management:** Browse, select, edit, and delete participants synchronized via the WordPress REST API. Player details (first name, last name, optional nickname) can be edited at any time—including during an active tournament—using the appropriate source (local Room DB or server sync). Deletion is restricted to outside of tournaments: local players can be deleted by any user, while synchronized online players can only be deleted in Admin Mode (`X-MB-Maintenance-Key`) if unreferenced across all tournaments, games, and results.
*   **Flexible Tournament Setup & Dynamic Modes:**
    *   Dynamic game mode catalog synchronized with WordPress (`wp_monatsblitz_modes`).
    *   Add new modes directly from the app, either permanently with server synchronization or as a one-shot tournament (e.g., club anniversary blitz).
    *   Automated mode pre-selection: None, Fixed mode, or cyclic Rotation (e.g., alternating 3+2 and 5+0) backed by recent server tournaments as the Single Source of Truth.
    *   Support for single and double round-robin formats.
*   **Interactive Crosstable & Mid-Tournament Flexibility:** A central matrix view for entering game results (Win, Loss, Draw, Forfeits) with immediate local persistence. Supports adding late players mid-tournament (`POST /tournament/player`), switching between single and double round-robin during an active tournament, and parallel tournaments on the same day (with optional ranking inclusion flag and custom label).
*   **Early Tournament Exit (Player Withdrawal):** Tournament directors can mark players who leave the tournament early (e.g., youth players having school the next morning) by clicking their name in the crosstable. Open games are automatically scored according to selection:
    *   Remaining unplayed games are scored as unplayed draw (`=:=`, 0.5 points for both players).
    *   Remaining unplayed games are scored as forfeit loss (`-`, 0 points for the leaving player, `+` / 1 point for opponents).
    *   Withdrawn players are marked with `(z)` (*zurückgetreten*) across the crosstable, rankings, and published WordPress results.
*   **Remote Tournament Adoption ("Turnier fortsetzen") & UX Lifecycle:**
    *   Automatic detection of open tournaments on the WordPress server upon app launch or entering setup.
    *   Clean 2-phase start: initial check (*„Prüfe auf laufendes Turnier…“*) prevents abrupt UI popups over an active setup form.
    *   Prompt dialog displaying metadata, game mode, and participant count, with one-tap adoption into the local database or option to create a fresh tournament.
    *   Optional auto-adopt setting (`autoAdoptOpenTournament`) for instant continuation.
    *   Modal fullscreen loading overlay with touch and back-navigation lock during adoption and tournament generation to prevent race conditions.
    *   Seamless reconciliation of all existing games, participant lists, and match results.
*   **Detailed Cell Sync Indicators (Detaillierte Sync-Indikatoren):**
    *   Configurable visual indicator dots in each crosstable result cell: **Green** for server-synchronized games, **Orange/Tertiary** for local/pending changes.
*   **Developer Error Reporting ("Fehler an Entwickler melden"):**
    *   Maximum error transparency combining local exception details and backend response bodies.
    *   Integrated error reporting in dialogs (e.g., Finalize, Adopt) and Settings (*Hilfe & Feedback*), generating pre-filled emails to `monatsblitz@kindermaenner.de` with clipboard fallback.
*   **Real-time Rankings:** Automatic calculation of tournament standings based on entered results.
*   **Offline-First Approach & Standalone Offline Mode:**
    *   Full offline capability ensures tournaments can be conducted without reliable internet access. The local Room database serves as the Single Source of Truth (SSoT).
    *   **Standalone Offline Mode ("Dauerhafter Offline-Betrieb"):** Complete operation without any server or WordPress configuration (ideal for plush toy tournaments, home tournaments, or chess events without website publication).
    *   **First-Time Routing:** If neither server nor offline mode is configured, the app opens the Settings screen directly, allowing the user to configure the backend or enable offline mode with a single tap. Once configured or set to offline mode, the app starts directly into Tournament Setup.
    *   **Per-Tournament Local Mode:** Even with a configured WordPress server, individual tournaments can be run locally ("Nur lokal spielen") without website publication or background sync.
    *   **Local Player Management & Merge:** Local players created during offline tournaments persist in the Room DB and remain reusable. If a local player is later used in an online tournament, they are automatically merged and promoted to the server without duplicate entries.
*   **PDF Export, JSON Backups & Admin Maintenance:**
    *   Export tournament results directly from the ranking screen as clean A4 PDF documents (header, final standings, and crosstable matrix per round) and share or print via the Android system share sheet.
    *   Automatic local JSON tournament backups (dumps) before finalization with configurable retention cleanup, sharing, and one-tap restore in Admin Mode.
    *   Admin / Maintenance Mode (`X-MB-Maintenance-Key`, verified via `GET /auth/verify`) for reopening finalized tournaments, regenerating WordPress posts, restoring JSON dumps, and deleting unreferenced online players.
*   **QR Code Setup:** Instant configuration of server URL, API key, and club-wide default tournament mode preselection (fixed or rotation) by scanning the QR code in WordPress Admin.
*   **Automatic Live Sync & Status:** Non-blocking background synchronization after every result change with batched retry, upsert support for score corrections, an interactive TopAppBar status indicator, and configurable cell-level indicators.
*   **WordPress Integration:** Automatic synchronization of players from the club website and publishing final results back to the WordPress plugin to generate news posts.

## Tech Stack
*   **UI:** Jetpack Compose with **Material 3** Design System.
*   **Navigation:** Type-safe Jetpack Navigation Component.
*   **Architecture:** Clean Architecture with a strict separation of UI, Domain, and Infrastructure layers.
*   **Persistence:** **Room** for structured data and **Jetpack DataStore** for session management.
*   **Networking:** Retrofit for REST API communication.

## License
This project is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE) (free for noncommercial use, clubs, and personal projects; commercial use and resale are excluded).

Required Notice: Copyright 2026 kindermaenner (https://kindermaenner.de)
