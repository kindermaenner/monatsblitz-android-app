# 1. Einführung und Ziele

Monatsblitz ist eine Android-Anwendung zur Durchführung von Blitzschachturnieren im Vereins- und Privatbetrieb. Sie ermöglicht die Verwaltung von Spielern, flexible Turnierkonfigurationen, Ergebniserfassung in einer Kreuztabelle, Live-Ranglisten, PDF-Export sowie die optionale Synchronisation und Veröffentlichung über das Monatsblitz WordPress-Plugin.

### 1.1 Aufgabenstellung
*   Verwaltung von Spielern (lokal und synchronisiert via WordPress REST API inkl. Bearbeiten, Admin-Löschen und Rufnamen).
*   Durchführung von Turnieren mit dynamischem Modus-Katalog, One-Shot-Modi, automatischer Modus-Vorabauswahl (Fix/Rotation), Einzel-/Doppelrunden, Nachmelden und vorzeitigem Rücktritt.
*   Live-Berechnung von Ranglisten und A4-PDF-Export zum Teilen oder Drucken.
*   Offline-First-Betrieb (inkl. dauerhaftem Standalone-Offline-Modus ohne Server) sowie automatischer Hintergrund-Sync, Turnierübernahme bei Gerätewechsel und JSON-Turnier-Backups.
