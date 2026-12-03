package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository

class DeletePlayerUseCase(private val playerRepository: PlayerRepository) {

    suspend operator fun invoke(id: Long) {
        playerRepository.deletePlayer(id)
    }
}
