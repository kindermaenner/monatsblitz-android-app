package de.kindermaenner.monatsblitz.domain.repository

import de.kindermaenner.monatsblitz.domain.model.NewPlayer
import de.kindermaenner.monatsblitz.domain.model.Player
import kotlinx.coroutines.flow.Flow

interface PlayerRepository {
    fun observePlayers(): Flow<List<Player>>

    fun observePlayer(id: Long): Flow<Player?>

    suspend fun findPlayersByName(vorname: String, name: String): List<Player>

    suspend fun findPlayersByNameAndRufname(vorname: String, name: String, rufname: String): List<Player>

    suspend fun createPlayer(newPlayer: NewPlayer) : Player

    suspend fun getPlayerById(id: Long): Player? = null

    suspend fun updatePlayer(id: Long, vorname: String, name: String, rufname: String?): Player {
        throw UnsupportedOperationException("updatePlayer not implemented")
    }

    suspend fun deletePlayer(id: Long) {
        throw UnsupportedOperationException("deletePlayer not implemented")
    }

    suspend fun promotePlayer(id: Long)

    suspend fun syncPlayers()
}
