package de.kindermaenner.monatsblitz.ui.settings

import de.kindermaenner.monatsblitz.ui.components.HelpSection
import de.kindermaenner.monatsblitz.ui.components.HelpTopic

internal object SettingsHelpTopics {

    val operatingMode = HelpTopic(
        id = "operating_mode",
        title = "Betriebsmodus",
        sections = listOf(
            HelpSection(
                heading = "WordPress-Vereinswebsite",
                body = "Verbindet Monatsblitz mit dem Monatsblitz-Plugin auf eurer Vereinswebsite. Spieler, laufende Turniere und Endergebnisse werden automatisch synchronisiert und können auf der Website veröffentlicht werden."
            ),
            HelpSection(
                heading = "Dauerhafter Offline-Betrieb",
                body = "Für die Nutzung ganz ohne Website und Internetverbindung. Alle Spieler, Turniere und Ergebnisse bleiben ausschließlich auf diesem Gerät gespeichert – ideal für Vereinsfeste, Jugend- oder private Turniere."
            ),
            HelpSection(
                heading = "Einzelnes Turnier lokal austragen",
                body = "Auch bei verbundener Vereinswebsite kannst du im Turniersetup über „Nur lokal austragen“ einzelne Turniere rein auf diesem Gerät spielen. Der Betriebsmodus lässt sich jederzeit wieder umstellen."
            )
        )
    )

    val autoAdoptOpenTournament = HelpTopic(
        id = "auto_adopt_open_tournament",
        title = "Offene Server-Turniere fortsetzen",
        sections = listOf(
            HelpSection(
                body = "Solange ein Vereinsturnier noch nicht abgeschlossen ist, liegt es als offenes Turnier auf der Vereinswebsite. Das ist besonders praktisch bei einem Gerätewechsel während des Turnierabends oder wenn ein anderes Smartphone einspringt."
            ),
            HelpSection(
                bullets = listOf(
                    "Aus (Standard): Beim App-Start fragt Monatsblitz nach, ob du das laufende Turnier übernehmen oder ein neues starten möchtest.",
                    "An: Das laufende Vereinsturnier wird beim App-Start direkt ohne Rückfrage geöffnet."
                )
            )
        )
    )

    val syncIndicators = HelpTopic(
        id = "sync_indicators",
        title = "Übertragungsstatus in der Tabelle",
        sections = listOf(
            HelpSection(
                heading = "Punkte in der Kreuztabelle",
                bullets = listOf(
                    "Orange: Ergebnis wurde lokal gespeichert, aber noch nicht an die Vereinswebsite übertragen. Die App holt das automatisch nach, sobald wieder Empfang besteht.",
                    "Grün: Ergebnis ist sicher mit der Vereinswebsite synchronisiert."
                )
            ),
            HelpSection(
                heading = "Symbole in der oberen Leiste",
                bullets = listOf(
                    "Wolke mit Haken: Alle Ergebnisse sind aktuell.",
                    "Warnsymbol: Übertragung fehlgeschlagen – durch Tippen startest du einen neuen Versuch.",
                    "Schloss: Das Turnier ist abgeschlossen und schreibgeschützt."
                )
            )
        )
    )

    val modePreselection = HelpTopic(
        id = "mode_preselection",
        title = "Turnier-Vorauswahl",
        sections = listOf(
            HelpSection(
                body = "Bestimmt, welcher Spielmodus beim Erstellen eines neuen Turniers automatisch vorgeschlagen wird. Du kannst den Vorschlag vor dem Turnierstart jederzeit manuell ändern."
            ),
            HelpSection(
                bullets = listOf(
                    "Keine: Du wählst den Spielmodus vor jedem Turnier selbst aus.",
                    "Fester Modus: Es wird immer derselbe Standard-Modus vorgeschlagen.",
                    "Rotation: Die App wechselt automatisch in deiner festgelegten Reihenfolge (z. B. abwechselnd 3+2 und 5+0). Anhand des letzten Turniers auf der Vereinswebsite erkennt sie den nächsten Modus – einmalige Sonderturniere werden dabei übersprungen."
                )
            ),
            HelpSection(
                body = "Die Reihenfolge in der Rotation legst du einfach durch An- und Abhaken der gewünschten Modi fest."
            )
        )
    )

    val tournamentBackup = HelpTopic(
        id = "tournament_backup",
        title = "Turnier-Datensicherung",
        sections = listOf(
            HelpSection(
                body = "Kurz bevor ein Turnier abgeschlossen wird, speichert Monatsblitz automatisch eine vollständige Sicherheitskopie aller Spieler und Partien lokal auf diesem Gerät."
            ),
            HelpSection(
                heading = "Wofür ist „Teilen“ gedacht?",
                body = "Falls bei der Übertragung an die Vereinswebsite ein Problem auftritt, kannst du die Sicherungsdatei über „Teilen“ an den Vereins-Admin senden. Über den Wartungsbereich lässt sich das Turnier daraus wiederherstellen."
            )
        )
    )
}
