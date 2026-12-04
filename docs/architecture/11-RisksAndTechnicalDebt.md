# 11. Risiken und technische Schulden

*   **Kein gleichzeitiger Multi-Device-Konfliktmerge:** Die App unterstützt die geordnete Turnierübernahme bei Gerätewechsel (*„Turnier fortsetzen“*), aber kein gleichzeitiges paralleles Schreiben zweier Geräte in dasselbe Turnier (Last-Write-Wins via Upsert). Für den Vereinsbetrieb ist das aktuell ausreichend; bei künftigem Bedarf wäre ein Read-before-Write-Merge (V2+) erforderlich.
*   **Unterschiedliche Detail-Coverage bei komplexen Compose-Screens:** Die Kernlogik, Repositories und Dialoge sind umfangreich per Unit- und Robolectric-Tests abgedeckt; bei größeren UI-Erweiterungen (z. B. `CrosstableScreen`, `TournamentSetupScreen`) sollte die Testabdeckung weiter parallel mitgepflegt werden.
*   **Manuelle Diagramm-Generierung:** Die PlantUML-SVGs unter `docs/architecture/out/` müssen nach Änderungen an `docs/architecture/src/*.puml` neu gerendert werden.
