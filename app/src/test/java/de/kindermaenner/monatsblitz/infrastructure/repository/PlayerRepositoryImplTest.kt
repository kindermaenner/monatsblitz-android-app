package de.kindermaenner.monatsblitz.infrastructure.repository

import de.kindermaenner.monatsblitz.domain.model.NewPlayer
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.infrastructure.api.PlayerRemoteDataSource
import de.kindermaenner.monatsblitz.infrastructure.api.dto.DeletePlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerBatchItemDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdatePlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.PlayerDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.PlayerEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class PlayerRepositoryImplTest {

    private val playerDao = mockk<PlayerDao>(relaxed = true)
    private val remoteDataSource = mockk<PlayerRemoteDataSource>()
    private val repository = PlayerRepositoryImpl(playerDao, remoteDataSource)

    @Test
    fun `observePlayers returns mapped domain players`() = runTest {
        val entities = listOf(
            PlayerEntity(id = 1, name = "Carlsen", vorname = "Magnus", dirty = false),
            PlayerEntity(id = 2, name = "Nakamura", vorname = "Hikaru", dirty = false)
        )
        coEvery { playerDao.observePlayers() } returns flowOf(entities)

        val result = repository.observePlayers().first()

        assertEquals(2, result.size)
        assertEquals("Magnus Carlsen", result[0].fullName)
        assertEquals("Hikaru Nakamura", result[1].fullName)
    }

    @Test
    fun `observePlayer returns mapped domain player or null`() = runTest {
        val entity = PlayerEntity(id = 1, name = "Carlsen", vorname = "Magnus", dirty = false)
        coEvery { playerDao.observePlayer(1) } returns flowOf(entity)
        coEvery { playerDao.observePlayer(2) } returns flowOf(null)

        val result1 = repository.observePlayer(1).first()
        val result2 = repository.observePlayer(2).first()

        assertEquals("Magnus", result1?.vorname)
        assertEquals(null, result2)
    }

    @Test
    fun `createPlayer inserts entity and returns domain player`() = runTest {
        val newPlayer = NewPlayer(name = "Ding", vorname = "Liren", isLocal = true)
        coEvery { playerDao.insert(any()) } returns 3L

        val result = repository.createPlayer(newPlayer)

        assertEquals(3L, result.id)
        assertEquals("Liren Ding", result.fullName)
        assertEquals(true, result.isLocal)
        coVerify { playerDao.insert(match { it.name == "Ding" && it.vorname == "Liren" && it.isLocal }) }
    }

    @Test
    fun `findPlayersByName returns mapped domain players`() = runTest {
        val entities = listOf(
            PlayerEntity(id = 10, name = "Meier", vorname = "Alice", dirty = false)
        )
        coEvery { playerDao.findPlayersByName("Alice", "Meier") } returns entities

        val result = repository.findPlayersByName("Alice", "Meier")

        assertEquals(1, result.size)
        assertEquals("Alice Meier", result[0].fullName)
    }

    @Test
    fun `syncPlayers syncs dirty players to remote and remote players to local`() = runTest {
        val dirtyPlayer = PlayerEntity(id = 1, remoteId = null, name = "N1", vorname = "V1", dirty = true, isLocal = false)
        coEvery { playerDao.getDirtyPlayers() } returns listOf(dirtyPlayer)
        coEvery { remoteDataSource.createPlayer(any()) } returns PlayerBatchItemDto(success = true, playerId = 100L)

        val remotePlayerDto = PlayerDto(id = 200L, surname = "N2", forename = "V2")
        coEvery { remoteDataSource.getPlayers() } returns listOf(remotePlayerDto)
        coEvery { playerDao.getPlayerByRemoteId(200L) } returns null
        coEvery { playerDao.findPlayersByNameAndRufname("V2", "N2", "") } returns emptyList()

        repository.syncPlayers()

        coVerify { remoteDataSource.createPlayer(match { it.forename == "V1" && it.surname == "N1" }) }
        coVerify { playerDao.setRemoteId(1, 100L) }
        coVerify { playerDao.insert(match { it.remoteId == 200L && it.vorname == "V2" && !it.isLocal }) }
    }

    @Test
    fun `syncPlayers updates local player when remote player exists by remoteId`() = runTest {
        coEvery { playerDao.getDirtyPlayers() } returns emptyList()
        val remoteDto = PlayerDto(id = 300L, surname = "Mustermann", forename = "Max")
        coEvery { remoteDataSource.getPlayers() } returns listOf(remoteDto)
        val existingLocal = PlayerEntity(id = 5, remoteId = 300L, name = "Alt", vorname = "Max", dirty = false)
        coEvery { playerDao.getPlayerByRemoteId(300L) } returns existingLocal

        repository.syncPlayers()

        coVerify { playerDao.update(match { it.id == 5L && it.remoteId == 300L && it.name == "Mustermann" }) }
        coVerify(exactly = 0) { playerDao.insert(any()) }
    }

    @Test
    fun `syncPlayers links remoteId and clears isLocal when local player exists by name but has no remoteId`() = runTest {
        coEvery { playerDao.getDirtyPlayers() } returns emptyList()
        val remoteDto = PlayerDto(id = 400L, surname = "Schmidt", forename = "Erika")
        coEvery { remoteDataSource.getPlayers() } returns listOf(remoteDto)
        coEvery { playerDao.getPlayerByRemoteId(400L) } returns null
        val existingByName = PlayerEntity(id = 12, remoteId = null, name = "Schmidt", vorname = "Erika", dirty = false, isLocal = true)
        coEvery { playerDao.findPlayersByNameAndRufname("Erika", "Schmidt", "") } returns listOf(existingByName)

        repository.syncPlayers()

        coVerify {
            playerDao.update(
                match { it.id == 12L && it.remoteId == 400L && !it.isLocal && !it.dirty }
            )
        }
        coVerify(exactly = 0) { playerDao.insert(any()) }
    }

    @Test
    fun `syncPlayers falls back to findPlayersByName when rufname differs and updates existing player without duplicate`() = runTest {
        coEvery { playerDao.getDirtyPlayers() } returns emptyList()
        val remoteDto = PlayerDto(id = 405L, surname = "Berger", forename = "Andreas", rufname = "Andy", lastParticipated = "2026-12-01")
        coEvery { remoteDataSource.getPlayers() } returns listOf(remoteDto)
        coEvery { playerDao.getPlayerByRemoteId(405L) } returns null
        coEvery { playerDao.findPlayersByNameAndRufname("Andreas", "Berger", "Andy") } returns emptyList()
        val existingLocal = PlayerEntity(id = 15L, remoteId = null, name = "Berger", vorname = "Andreas", rufname = "", dirty = false, isLocal = true)
        coEvery { playerDao.findPlayersByName("Andreas", "Berger") } returns listOf(existingLocal)

        repository.syncPlayers()

        coVerify {
            playerDao.update(
                match {
                    it.id == 15L &&
                        it.remoteId == 405L &&
                        it.rufname == "Andy" &&
                        it.lastParticipated == "2026-12-01" &&
                        !it.isLocal &&
                        !it.dirty
                }
            )
        }
        coVerify(exactly = 0) { playerDao.insert(any()) }
    }

    @Test
    fun `promotePlayer delegates to playerDao promoteLocalPlayer`() = runTest {
        repository.promotePlayer(42L)

        coVerify { playerDao.promoteLocalPlayer(42L) }
    }

    @Test
    fun `findPlayersByNameAndRufname returns mapped domain players`() = runTest {
        val entities = listOf(
            PlayerEntity(id = 20, name = "Klein", vorname = "Tim", rufname = "Timmy", dirty = false)
        )
        coEvery { playerDao.findPlayersByNameAndRufname("Tim", "Klein", "Timmy") } returns entities

        val result = repository.findPlayersByNameAndRufname("Tim", "Klein", "Timmy")

        assertEquals(1, result.size)
        assertEquals("Tim", result[0].vorname)
        assertEquals("Klein", result[0].name)
        assertEquals("Timmy", result[0].rufname)
    }

    @Test(expected = IllegalStateException::class)
    fun `syncPlayers throws IllegalStateException when remoteDataSource is null`() = runTest {
        val localRepo = PlayerRepositoryImpl(playerDao, null)
        localRepo.syncPlayers()
    }

    @Test
    fun `syncPlayers does not set remoteId when createPlayer returns failure`() = runTest {
        val dirtyPlayer = PlayerEntity(id = 1, remoteId = null, name = "N1", vorname = "V1", dirty = true, isLocal = false)
        coEvery { playerDao.getDirtyPlayers() } returns listOf(dirtyPlayer)
        coEvery { remoteDataSource.createPlayer(any()) } returns PlayerBatchItemDto(success = false, playerId = null)
        coEvery { remoteDataSource.getPlayers() } returns emptyList()

        repository.syncPlayers()

        coVerify(exactly = 0) { playerDao.setRemoteId(any(), any()) }
    }

    @Test
    fun `syncPlayers does nothing when standaloneOfflineMode is enabled`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>()
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns kotlinx.coroutines.flow.flowOf(true)
        val offlineRepo = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)

        offlineRepo.syncPlayers()

        coVerify(exactly = 0) { remoteDataSource.createPlayer(any()) }
        coVerify(exactly = 0) { remoteDataSource.getPlayers() }
    }

    @Test
    fun `updatePlayer updates local player without calling remote`() = runTest {
        val local = PlayerEntity(id = 7L, remoteId = null, vorname = "Alt", name = "Name", isLocal = true, dirty = false)
        coEvery { playerDao.getPlayerById(7L) } returns local

        val updated = repository.updatePlayer(7L, "Neu", "Nachname", "Spitz")

        assertEquals("Neu", updated.vorname)
        assertEquals("Nachname", updated.name)
        assertEquals("Spitz", updated.rufname)
        assertFalse(updated.dirty)
        coVerify { playerDao.update(match { it.id == 7L && it.vorname == "Neu" && it.name == "Nachname" && it.rufname == "Spitz" && !it.dirty }) }
        coVerify(exactly = 0) { remoteDataSource.updatePlayer(any(), any()) }
    }

    @Test
    fun `updatePlayer pushes online player update to server and marks clean`() = runTest {
        val existing = PlayerEntity(id = 8L, remoteId = 88L, vorname = "Max", name = "Alt", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(8L) } returns existing
        coEvery { remoteDataSource.updatePlayer(88L, any()) } returns UpdatePlayerResponseDto(success = true, playerId = 88L)

        val updated = repository.updatePlayer(8L, "Maximilian", "Mustermann", "Max")

        assertEquals("Maximilian", updated.vorname)
        assertFalse(updated.dirty)
        coVerify { remoteDataSource.updatePlayer(88L, match { it.forename == "Maximilian" && it.surname == "Mustermann" && it.rufname == "Max" }) }
        coVerify { playerDao.markPlayerAsClean(8L) }
    }

    @Test
    fun `updatePlayer rolls back local update when server rejects with 409`() = runTest {
        val existing = PlayerEntity(id = 8L, remoteId = 88L, vorname = "Max", name = "Alt", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(8L) } returns existing
        val errorBody = """{"code":"duplicate_player","message":"Duplikat auf Server"}""".toResponseBody("application/json".toMediaType())
        coEvery { remoteDataSource.updatePlayer(88L, any()) } throws HttpException(Response.error<Any>(409, errorBody))

        try {
            repository.updatePlayer(8L, "Erika", "Muster", null)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals("Duplikat auf Server", e.message)
        }

        coVerify { playerDao.update(existing) }
    }

    @Test
    fun `updatePlayer keeps dirty true when remote push fails with network error`() = runTest {
        val existing = PlayerEntity(id = 8L, remoteId = 88L, vorname = "Max", name = "Alt", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(8L) } returns existing
        coEvery { remoteDataSource.updatePlayer(88L, any()) } throws RuntimeException("No network")

        val updated = repository.updatePlayer(8L, "Max", "Neu", null)

        assertTrue(updated.dirty)
        coVerify(exactly = 0) { playerDao.markPlayerAsClean(8L) }
    }

    @Test
    fun `deletePlayer deletes local player directly without remote call`() = runTest {
        val local = PlayerEntity(id = 3L, remoteId = null, vorname = "Lokal", name = "Spieler", isLocal = true, dirty = false)
        coEvery { playerDao.getPlayerById(3L) } returns local

        repository.deletePlayer(3L)

        coVerify { playerDao.deleteById(3L) }
        coVerify(exactly = 0) { remoteDataSource.deletePlayer(any(), any()) }
    }

    @Test
    fun `deletePlayer deletes online player using maintenance key`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(false)
        every { settingsRepo.maintenanceApiKey } returns flowOf("admin-secret")
        val repoWithSettings = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)

        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Online", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online
        coEvery { remoteDataSource.deletePlayer(44L, "admin-secret") } returns DeletePlayerResponseDto(success = true, playerId = 44L, deleted = true)

        repoWithSettings.deletePlayer(4L)

        coVerify { remoteDataSource.deletePlayer(44L, "admin-secret") }
        coVerify { playerDao.deleteById(4L) }
    }

    @Test
    fun `deletePlayer fails for online player when admin key is missing`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(false)
        every { settingsRepo.maintenanceApiKey } returns flowOf("")
        val repoWithSettings = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)

        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Online", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online

        try {
            repoWithSettings.deletePlayer(4L)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Admin-Modus"))
        }

        coVerify(exactly = 0) { playerDao.deleteById(any()) }
    }

    @Test
    fun `deletePlayer surfaces 409 conflict message and keeps local player`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(false)
        every { settingsRepo.maintenanceApiKey } returns flowOf("admin-secret")
        val repoWithSettings = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)

        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Online", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online
        val errorBody = """{"code":"player_referenced","message":"Spieler wird noch referenziert."}""".toResponseBody("application/json".toMediaType())
        coEvery { remoteDataSource.deletePlayer(44L, "admin-secret") } throws HttpException(Response.error<Any>(409, errorBody))

        try {
            repoWithSettings.deletePlayer(4L)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("Spieler wird noch referenziert.", e.message)
        }

        coVerify(exactly = 0) { playerDao.deleteById(any()) }
    }

    @Test
    fun `syncPlayers pushes dirty edited player with remoteId and removes players deleted on server`() = runTest {
        val dirtyEdited = PlayerEntity(id = 1L, remoteId = 10L, vorname = "Neu", name = "Name", isLocal = false, dirty = true)
        val deletedOnServer = PlayerEntity(id = 2L, remoteId = 20L, vorname = "Weg", name = "Spieler", isLocal = false, dirty = false)
        val localOnly = PlayerEntity(id = 3L, remoteId = null, vorname = "Lokal", name = "Bleibt", isLocal = true, dirty = false)

        coEvery { playerDao.getDirtyPlayers() } returns listOf(dirtyEdited)
        coEvery { remoteDataSource.updatePlayer(10L, any()) } returns UpdatePlayerResponseDto(success = true, playerId = 10L)
        coEvery { remoteDataSource.getPlayers() } returns listOf(PlayerDto(id = 10L, forename = "Neu", surname = "Name"))
        coEvery { playerDao.getPlayerByRemoteId(10L) } returns dirtyEdited.copy(dirty = false)
        coEvery { playerDao.getAllPlayers() } returns listOf(dirtyEdited.copy(dirty = false), deletedOnServer, localOnly)

        repository.syncPlayers()

        coVerify { remoteDataSource.updatePlayer(10L, match { it.forename == "Neu" && it.surname == "Name" }) }
        coVerify { playerDao.markPlayerAsClean(1L) }
        coVerify { playerDao.deleteByIds(listOf(2L)) }
    }

    @Test
    fun `updatePlayer in standaloneOfflineMode keeps online player dirty without calling remote`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(true)
        val offlineRepo = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)
        val existing = PlayerEntity(id = 8L, remoteId = 88L, vorname = "Max", name = "Alt", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(8L) } returns existing

        val updated = offlineRepo.updatePlayer(8L, "Max", "OfflineEdit", "Maxi")

        assertTrue(updated.dirty)
        assertEquals("OfflineEdit", updated.name)
        coVerify(exactly = 0) { remoteDataSource.updatePlayer(any(), any()) }
        coVerify(exactly = 0) { playerDao.markPlayerAsClean(any()) }
    }

    @Test
    fun `updatePlayer for unsynced online player without remoteId stays dirty and skips PUT`() = runTest {
        val existing = PlayerEntity(id = 9L, remoteId = null, vorname = "Neu", name = "Online", isLocal = false, dirty = true)
        coEvery { playerDao.getPlayerById(9L) } returns existing

        val updated = repository.updatePlayer(9L, "Neu", "Geaendert", null)

        assertTrue(updated.dirty)
        assertEquals("Geaendert", updated.name)
        coVerify(exactly = 0) { remoteDataSource.updatePlayer(any(), any()) }
    }

    @Test
    fun `updatePlayer rolls back on HTTP 400 and keeps dirty on HTTP 500`() = runTest {
        val existing = PlayerEntity(id = 8L, remoteId = 88L, vorname = "Max", name = "Alt", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(8L) } returns existing

        val badRequestBody = """{"message":"Ungültiger Name"}""".toResponseBody("application/json".toMediaType())
        coEvery { remoteDataSource.updatePlayer(88L, any()) } throws HttpException(Response.error<Any>(400, badRequestBody))
        try {
            repository.updatePlayer(8L, "Max", "Bad", null)
            fail("Expected IllegalArgumentException on HTTP 400")
        } catch (e: IllegalArgumentException) {
            assertEquals("Ungültiger Name", e.message)
        }
        coVerify { playerDao.update(existing) }

        val serverErrorBody = "".toResponseBody("application/json".toMediaType())
        coEvery { remoteDataSource.updatePlayer(88L, any()) } throws HttpException(Response.error<Any>(500, serverErrorBody))
        val updated = repository.updatePlayer(8L, "Max", "RetryLater", null)
        assertTrue(updated.dirty)
        assertEquals("RetryLater", updated.name)
        coVerify(exactly = 0) { playerDao.markPlayerAsClean(8L) }
    }

    @Test
    fun `syncPlayers preserves locally edited dirty player when PUT fails and server returns stale name`() = runTest {
        val dirtyEdited = PlayerEntity(id = 1L, remoteId = 10L, vorname = "LokalNeu", name = "Name", isLocal = false, dirty = true)
        coEvery { playerDao.getDirtyPlayers() } returns listOf(dirtyEdited)
        coEvery { remoteDataSource.updatePlayer(10L, any()) } throws RuntimeException("Server unreachable")
        coEvery { remoteDataSource.getPlayers() } returns listOf(PlayerDto(id = 10L, forename = "ServerAlt", surname = "Name"))
        coEvery { playerDao.getPlayerByRemoteId(10L) } returns dirtyEdited
        coEvery { playerDao.getAllPlayers() } returns listOf(dirtyEdited)

        repository.syncPlayers()

        coVerify(exactly = 0) { playerDao.markPlayerAsClean(1L) }
        coVerify(exactly = 0) { playerDao.update(any()) }
        coVerify(exactly = 0) { playerDao.deleteByIds(any()) }
    }

    @Test
    fun `deletePlayer rejects online player deletion in standaloneOfflineMode`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(true)
        val offlineRepo = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)
        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Online", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online

        try {
            offlineRepo.deletePlayer(4L)
            fail("Expected IllegalStateException in offline mode")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Offline-Modus"))
        }

        coVerify(exactly = 0) { remoteDataSource.deletePlayer(any(), any()) }
        coVerify(exactly = 0) { playerDao.deleteById(any()) }
    }

    @Test
    fun `deletePlayer cleans up locally when server returns HTTP 404`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(false)
        every { settingsRepo.maintenanceApiKey } returns flowOf("admin-secret")
        val repoWithSettings = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)
        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Weg", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online
        coEvery { remoteDataSource.deletePlayer(44L, "admin-secret") } throws HttpException(
            Response.error<Any>(404, "".toResponseBody("application/json".toMediaType()))
        )

        repoWithSettings.deletePlayer(4L)

        coVerify { playerDao.deleteById(4L) }
    }

    @Test
    fun `deletePlayer fails and keeps local player on HTTP 401 and on success false`() = runTest {
        val settingsRepo = mockk<SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(false)
        every { settingsRepo.maintenanceApiKey } returns flowOf("wrong-key")
        val repoWithSettings = PlayerRepositoryImpl(playerDao, remoteDataSource, settingsRepo)
        val online = PlayerEntity(id = 4L, remoteId = 44L, vorname = "Online", name = "Spieler", isLocal = false, dirty = false)
        coEvery { playerDao.getPlayerById(4L) } returns online

        coEvery { remoteDataSource.deletePlayer(44L, "wrong-key") } throws HttpException(
            Response.error<Any>(401, "".toResponseBody("application/json".toMediaType()))
        )
        try {
            repoWithSettings.deletePlayer(4L)
            fail("Expected IllegalStateException on HTTP 401")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Admin-Authentifizierung"))
        }

        coEvery { remoteDataSource.deletePlayer(44L, "wrong-key") } returns
            DeletePlayerResponseDto(success = false, playerId = 44L, deleted = false, message = "Löschen verweigert")
        try {
            repoWithSettings.deletePlayer(4L)
            fail("Expected IllegalStateException on success=false")
        } catch (e: IllegalStateException) {
            assertEquals("Löschen verweigert", e.message)
        }

        coVerify(exactly = 0) { playerDao.deleteById(any()) }
    }

    @Test
    fun `deletePlayer deletes unsynced online player without remoteId directly without admin key`() = runTest {
        val unsyncedOnline = PlayerEntity(id = 5L, remoteId = null, vorname = "Neu", name = "Ungesynct", isLocal = false, dirty = true)
        coEvery { playerDao.getPlayerById(5L) } returns unsyncedOnline

        repository.deletePlayer(5L)

        coVerify { playerDao.deleteById(5L) }
        coVerify(exactly = 0) { remoteDataSource.deletePlayer(any(), any()) }
    }
}
