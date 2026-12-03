package de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.PlayerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayerDao {

    @Query("SELECT * FROM players")
    fun observePlayers(): Flow<List<PlayerEntity>>

    @Query("SELECT * FROM players")
    suspend fun getAllPlayers(): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE id IN (:ids)")
    suspend fun getPlayersByIds(ids: List<Long>): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE id == :id")
    suspend fun getPlayerById(id : Long) : PlayerEntity?

    @Query("SELECT * FROM players WHERE id == :id")
    fun observePlayer(id: Long): Flow<PlayerEntity?>

    @Query("SELECT * FROM players WHERE LOWER(vorname) = LOWER(:vorname) AND LOWER(name) = LOWER(:name)")
    suspend fun findPlayersByName(vorname: String, name: String): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE LOWER(vorname) = LOWER(:vorname) AND LOWER(name) = LOWER(:name) AND LOWER(rufname) = LOWER(:rufname)")
    suspend fun findPlayersByNameAndRufname(vorname: String, name: String, rufname: String): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE remoteId == :remoteId")
    suspend fun getPlayerByRemoteId(remoteId : Long) : PlayerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(players: List<PlayerEntity>) : List<Long>

    @Upsert
    suspend fun upsertAll(players: List<PlayerEntity>) : List<Long>

    @Update
    suspend fun update(player: PlayerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(player: PlayerEntity) : Long

    @Query("SELECT * FROM players WHERE dirty = 1 AND isLocal = 0")
    suspend fun getDirtyPlayers(): List<PlayerEntity>

    @Query("""
    UPDATE players
    SET dirty = 0
    WHERE id = :playerId
""")
    suspend fun markPlayerAsClean(playerId: Long)

    @Query("""
    UPDATE players
    SET dirty = 0, remoteId = :remoteId, isLocal = 0
    WHERE id = :playerId
""")
    suspend fun setRemoteId(playerId :Long, remoteId : Long )

    @Query("""
    UPDATE players
    SET isLocal = 0, dirty = 1
    WHERE id = :playerId
""")
    suspend fun promoteLocalPlayer(playerId: Long)

    @Query("DELETE FROM players WHERE id = :playerId")
    suspend fun deleteById(playerId: Long)

    @Query("DELETE FROM players WHERE id IN (:playerIds)")
    suspend fun deleteByIds(playerIds: List<Long>)
}