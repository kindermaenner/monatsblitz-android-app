package de.kindermaenner.monatsblitz.infrastructure.repository

import android.util.Log
import de.kindermaenner.monatsblitz.domain.model.NewPlayer
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.infrastructure.api.PlayerRemoteDataSource
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ApiErrorDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toEntity
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toNewPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toUpdatePlayerDto
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.PlayerDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.mapper.toDomain
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.mapper.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

class PlayerRepositoryImpl(
    private val playerDao: PlayerDao,
    private val remoteDataSource: PlayerRemoteDataSource? = null,
    private val settingsRepository: SettingsRepository? = null
) : PlayerRepository {

    companion object {
        private const val TAG = "PlayerRepositoryImpl"
    }

    override fun observePlayers(): Flow<List<Player>> =
        playerDao.observePlayers()
            .map { entities ->
                entities.map { it.toDomain() }
            }

    override fun observePlayer(id: Long): Flow<Player?> =
        playerDao.observePlayer(id)
            .map { entity ->
                entity?.toDomain()
            }

    override suspend fun getPlayerById(id: Long): Player? =
        playerDao.getPlayerById(id)?.toDomain()

    override suspend fun findPlayersByName(vorname: String, name: String): List<Player> =
        playerDao.findPlayersByName(vorname, name).map { it.toDomain() }

    override suspend fun findPlayersByNameAndRufname(vorname: String, name: String, rufname: String): List<Player> =
        playerDao.findPlayersByNameAndRufname(vorname, name, rufname).map { it.toDomain() }

    override suspend fun createPlayer(newPlayer: NewPlayer): Player {
        val e = newPlayer.toEntity()
        val id = playerDao.insert(e)
        return e.copy(id = id).toDomain()
    }

    override suspend fun updatePlayer(
        id: Long,
        vorname: String,
        name: String,
        rufname: String?
    ): Player {
        val existing = playerDao.getPlayerById(id)
            ?: throw IllegalArgumentException("Spieler nicht gefunden.")

        val updatedEntity = existing.copy(
            vorname = vorname,
            name = name,
            rufname = rufname ?: "",
            dirty = if (existing.isLocal) false else true
        )
        playerDao.update(updatedEntity)

        val isOfflineMode = runCatching { settingsRepository?.standaloneOfflineMode?.first() }.getOrNull() == true
        val remoteId = updatedEntity.remoteId
        if (!updatedEntity.isLocal && remoteId != null && !isOfflineMode && remoteDataSource != null) {
            try {
                val result = remoteDataSource.updatePlayer(remoteId, updatedEntity.toUpdatePlayerDto())
                if (result.success) {
                    playerDao.markPlayerAsClean(id)
                    return updatedEntity.copy(dirty = false).toDomain()
                }
            } catch (e: HttpException) {
                val code = e.code()
                if (code == 400 || code == 409) {
                    // Server rejected update (e.g. duplicate name) -> rollback local edit and surface error
                    playerDao.update(existing)
                    val rawBody = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
                    val serverMsg = ApiErrorDto.extractMessage(rawBody)
                        ?: "Aktualisierung vom Server abgelehnt (HTTP $code)."
                    throw IllegalArgumentException(serverMsg, e)
                }
                Log.w(TAG, "updatePlayer: remote push failed (HTTP $code), keeping dirty=true for later sync", e)
            } catch (e: Exception) {
                Log.w(TAG, "updatePlayer: remote push failed, keeping dirty=true for later sync", e)
            }
        }

        return updatedEntity.toDomain()
    }

    override suspend fun deletePlayer(id: Long) {
        val existing = playerDao.getPlayerById(id) ?: return

        if (existing.isLocal || existing.remoteId == null) {
            playerDao.deleteById(id)
            return
        }

        val isOfflineMode = runCatching { settingsRepository?.standaloneOfflineMode?.first() }.getOrNull() == true
        if (isOfflineMode) {
            throw IllegalStateException("Online-Spieler können im Offline-Modus nicht gelöscht werden.")
        }

        val remote = remoteDataSource
            ?: throw IllegalStateException("Serververbindung ist nicht konfiguriert.")

        val maintenanceKey = runCatching { settingsRepository?.maintenanceApiKey?.first() }
            .getOrNull()
            ?.trim()
            .orEmpty()
        if (maintenanceKey.isEmpty()) {
            throw IllegalStateException("Zum Löschen von Online-Spielern ist der Admin-Modus erforderlich.")
        }

        try {
            val result = remote.deletePlayer(existing.remoteId, maintenanceKey)
            if (result.success) {
                playerDao.deleteById(id)
            } else {
                throw IllegalStateException(result.message ?: "Spieler konnte auf dem Server nicht gelöscht werden.")
            }
        } catch (e: HttpException) {
            if (e.code() == 404) {
                // Already deleted on server -> remove locally as well
                playerDao.deleteById(id)
                return
            }
            val rawBody = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
            val serverMsg = ApiErrorDto.extractMessage(rawBody)
                ?: when (e.code()) {
                    401, 403 -> "Admin-Authentifizierung fehlgeschlagen. Bitte Wartungs-API-Key in den Einstellungen prüfen."
                    409 -> "Spieler kann nicht gelöscht werden, da er noch in Turnieren oder Partien referenziert wird."
                    else -> "Fehler beim Löschen auf dem Server (HTTP ${e.code()})."
                }
            throw IllegalStateException(serverMsg, e)
        }
    }

    override suspend fun promotePlayer(id: Long) {
        playerDao.promoteLocalPlayer(id)
    }

    override suspend fun syncPlayers() {
        if (runCatching { settingsRepository?.standaloneOfflineMode?.first() }.getOrNull() == true) {
            Log.i(TAG, "syncPlayers: skipped in standalone offline mode")
            return
        }
        val remote = remoteDataSource
            ?: throw IllegalStateException("PlayerRemoteDataSource ist nicht konfiguriert")

        val dirtyPlayers = playerDao.getDirtyPlayers()
        Log.i(TAG, "syncPlayers: ${dirtyPlayers.size} dirty players to sync")
        dirtyPlayers.forEach { player ->
            val remoteId = player.remoteId
            if (remoteId == null) {
                Log.i(TAG, "syncPlayers: creating player on server: ${player.vorname} ${player.name}")
                val result = remote.createPlayer(player.toNewPlayerDto())
                Log.i(TAG, "syncPlayers: server result: $result")
                if (result.success && result.playerId != null) {
                    playerDao.setRemoteId(
                        playerId = player.id,
                        remoteId = result.playerId
                    )
                }
            } else {
                Log.i(TAG, "syncPlayers: updating player $remoteId on server: ${player.vorname} ${player.name}")
                runCatching {
                    val result = remote.updatePlayer(remoteId, player.toUpdatePlayerDto())
                    if (result.success) {
                        playerDao.markPlayerAsClean(player.id)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "syncPlayers: failed to update player $remoteId on server, keeping dirty=true", err)
                }
            }
        }

        val remotePlayers = remote.getPlayers().map { it.toEntity() }
        Log.i(TAG, "syncPlayers: fetched ${remotePlayers.size} remote players")
        val remoteIds = remotePlayers.mapNotNull { it.remoteId }.toSet()

        remotePlayers.forEach { remotePlayer ->
            val remoteId = remotePlayer.remoteId ?: return@forEach
            val existingByRemoteId = playerDao.getPlayerByRemoteId(remoteId)
            if (existingByRemoteId != null) {
                if (existingByRemoteId.dirty) {
                    Log.i(TAG, "syncPlayers: skipping overwrite for still-dirty player id=${existingByRemoteId.id}")
                    return@forEach
                }
                playerDao.update(
                    existingByRemoteId.copy(
                        name = remotePlayer.name.trim(),
                        vorname = remotePlayer.vorname.trim(),
                        rufname = remotePlayer.rufname.trim(),
                        lastParticipated = remotePlayer.lastParticipated,
                        dirty = false,
                        isLocal = false
                    )
                )
            } else {
                val existingByName = playerDao.findPlayersByNameAndRufname(
                    remotePlayer.vorname.trim(),
                    remotePlayer.name.trim(),
                    remotePlayer.rufname.trim()
                ).firstOrNull() ?: playerDao.findPlayersByName(
                    remotePlayer.vorname.trim(),
                    remotePlayer.name.trim()
                ).firstOrNull()
                if (existingByName != null) {
                    playerDao.update(
                        existingByName.copy(
                            remoteId = remoteId,
                            name = remotePlayer.name.trim(),
                            vorname = remotePlayer.vorname.trim(),
                            rufname = remotePlayer.rufname.trim(),
                            lastParticipated = remotePlayer.lastParticipated,
                            dirty = false,
                            isLocal = false
                        )
                    )
                } else {
                    playerDao.insert(
                        remotePlayer.copy(
                            name = remotePlayer.name.trim(),
                            vorname = remotePlayer.vorname.trim(),
                            rufname = remotePlayer.rufname.trim(),
                            dirty = false,
                            isLocal = false
                        )
                    )
                }
            }
        }

        // Remove locally cached clean online players that were deleted on the server
        val localPlayers = playerDao.getAllPlayers()
        val deletedIds = localPlayers
            .filter { !it.isLocal && !it.dirty && it.remoteId != null && it.remoteId !in remoteIds }
            .map { it.id }
        if (deletedIds.isNotEmpty()) {
            Log.i(TAG, "syncPlayers: removing ${deletedIds.size} players deleted on server")
            playerDao.deleteByIds(deletedIds)
        }
    }
}
