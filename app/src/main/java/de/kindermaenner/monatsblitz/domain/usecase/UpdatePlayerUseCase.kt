package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository

class UpdatePlayerUseCase(private val playerRepository: PlayerRepository) {

    suspend operator fun invoke(
        id: Long,
        vorname: String,
        name: String,
        rufname: String? = null
    ): Player {
        val trimmedVorname = vorname.trim()
        val trimmedName = name.trim()
        val trimmedRufname = rufname?.trim()?.takeIf { it.isNotBlank() }

        require(trimmedVorname.isNotBlank() && trimmedName.isNotBlank()) {
            "Vorname und Nachname dürfen nicht leer sein."
        }

        val existingPlayers = playerRepository.findPlayersByNameAndRufname(
            trimmedVorname,
            trimmedName,
            trimmedRufname ?: ""
        ).filter { it.id != id }

        require(existingPlayers.isEmpty()) {
            val rufnameInfo = trimmedRufname?.let { " (Rufname: $it)" } ?: ""
            "Ein anderer Spieler mit dem Namen '$trimmedVorname $trimmedName'$rufnameInfo existiert bereits."
        }

        return playerRepository.updatePlayer(
            id = id,
            vorname = trimmedVorname,
            name = trimmedName,
            rufname = trimmedRufname
        )
    }
}
