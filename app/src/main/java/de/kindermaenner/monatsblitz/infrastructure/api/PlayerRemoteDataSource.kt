package de.kindermaenner.monatsblitz.infrastructure.api

import de.kindermaenner.monatsblitz.infrastructure.api.dto.DeletePlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.NewPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerBatchItemDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdatePlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdatePlayerResponseDto

class PlayerRemoteDataSource (private val api : MonatsblitzApi) {
    suspend fun getPlayers(): List<PlayerDto> {
        return api.getPlayers()
    }
    suspend fun createPlayer (playerDto : NewPlayerDto) : PlayerBatchItemDto {
        return api.createPlayer(playerDto)
    }
    suspend fun updatePlayer(remoteId: Long, playerDto: UpdatePlayerDto): UpdatePlayerResponseDto {
        return api.updatePlayer(remoteId, playerDto)
    }
    suspend fun deletePlayer(remoteId: Long, maintenanceKey: String): DeletePlayerResponseDto {
        return api.deletePlayer(remoteId, maintenanceKey)
    }
}
