package de.kindermaenner.monatsblitz.infrastructure.sync

import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.SyncStatus
import de.kindermaenner.monatsblitz.domain.usecase.SyncGameResultsUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncPlayersUseCase
import de.kindermaenner.monatsblitz.domain.usecase.SyncTournamentUseCase
import de.kindermaenner.monatsblitz.infrastructure.TournamentState
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.GameDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.TournamentDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.GameEntity
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.TournamentEntity
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.relation.TournamentWithDetails
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import io.mockk.mockkStatic
import io.mockk.every
import android.util.Log
import retrofit2.HttpException
import retrofit2.Response
import java.time.LocalDate

class TournamentSyncManagerTest {

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0
    }

    private val tournamentStorage = mockk<TournamentStorage>(relaxed = true)
    private val tournamentDao = mockk<TournamentDao>(relaxed = true)
    private val gameDao = mockk<GameDao>(relaxed = true)
    private val syncTournamentUseCase = mockk<SyncTournamentUseCase>(relaxed = true)
    private val syncGameResultsUseCase = mockk<SyncGameResultsUseCase>(relaxed = true)
    private val syncPlayersUseCase = mockk<SyncPlayersUseCase>(relaxed = true)

    private val syncManager = TournamentSyncManager(
        tournamentStorage = tournamentStorage,
        tournamentDao = tournamentDao,
        gameDao = gameDao,
        syncTournamentUseCase = syncTournamentUseCase,
        syncGameResultsUseCase = syncGameResultsUseCase,
        syncPlayersUseCase = syncPlayersUseCase
    )

    @Test
    fun `checkInitialStatus sets FINALIZED when tournamentStorage is finalized`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = true))

        syncManager.checkInitialStatus(1L)

        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
    }

    @Test
    fun `checkInitialStatus triggers sync and sets FAILED when dirty games remain unsynced`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val syncedTournament = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = 100L)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedTournament, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns listOf(mockk<GameEntity>())

        syncManager.checkInitialStatus(1L)

        coVerify { syncGameResultsUseCase() }
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
    }

    @Test
    fun `checkInitialStatus triggers initial sync for new unsynced tournament and sets SYNCED on success`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()
        val unsyncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = null)
        val syncedEntity = unsyncedEntity.copy(remoteId = 500L)
        coEvery { tournamentDao.getTournament(1L) } returnsMany listOf(
            TournamentWithDetails(unsyncedEntity, emptyList(), emptyList()),
            TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        )

        syncManager.checkInitialStatus(1L)

        coVerify { syncPlayersUseCase() }
        coVerify { syncTournamentUseCase() }
        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
    }

    @Test
    fun `checkInitialStatus sets FAILED when initial tournament sync fails to obtain remoteId`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()
        val unsyncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = null)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(unsyncedEntity, emptyList(), emptyList())

        syncManager.checkInitialStatus(1L)

        coVerify { syncTournamentUseCase() }
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
    }

    @Test
    fun `checkInitialStatus sets SYNCED without triggering network sync when tournament is already synced and no dirty games exist`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val syncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = 100L)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()

        syncManager.checkInitialStatus(1L)

        coVerify(exactly = 0) { syncTournamentUseCase() }
        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync returns early when status is already FINALIZED`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = true))
        syncManager.checkInitialStatus(1L)

        syncManager.triggerSync(1L)

        coVerify(exactly = 0) { syncPlayersUseCase() }
    }

    @Test
    fun `triggerSync transitions to FINALIZED when state is finalized inside lock`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = true))

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
        coVerify(exactly = 0) { syncPlayersUseCase() }
    }

    @Test
    fun `triggerSync performs full sync and transitions to SYNCED`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val syncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = 100L)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()

        syncManager.triggerSync(1L)

        coVerify { syncPlayersUseCase() }
        coVerify { syncTournamentUseCase() }
        coVerify { syncGameResultsUseCase() }
        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync transitions to FAILED when remaining dirty games exist`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns listOf(mockk<GameEntity>())

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync transitions to FAILED when an exception is thrown`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { syncGameResultsUseCase() } throws RuntimeException("Network error")

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync transitions to FINALIZED when HTTP 403 occurs`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val errorResponse = Response.error<Any>(
            403,
            "Forbidden".toResponseBody("application/json".toMediaType())
        )
        coEvery { syncGameResultsUseCase() } throws HttpException(errorResponse)

        syncManager.triggerSync(1L)

        coVerify { tournamentStorage.finalizeTournament() }
        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync transitions to FAILED when HTTP error is 500`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val errorResponse = Response.error<Any>(
            500,
            "Internal Server Error".toResponseBody("application/json".toMediaType())
        )
        coEvery { syncGameResultsUseCase() } throws HttpException(errorResponse)

        syncManager.triggerSync(1L)

        coVerify(exactly = 0) { tournamentStorage.finalizeTournament() }
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync completes in syncScope even when caller coroutine is cancelled`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val syncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = 100L)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()

        val startedGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val finishGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { syncPlayersUseCase() } coAnswers {
            startedGate.complete(Unit)
            finishGate.await()
        }

        val callerJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            syncManager.triggerSync(1L)
        }

        startedGate.await()
        callerJob.cancel()
        finishGate.complete(Unit)

        // Wait briefly for syncScope to finish
        val deadline = System.currentTimeMillis() + 2000
        while (syncManager.syncStatus.value == SyncStatus.SYNCING && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(10)
        }

        coVerify { syncTournamentUseCase() }
        coVerify { syncGameResultsUseCase() }
        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
    }

    @Test
    fun `triggerSync populates lastSyncError on HTTP 500 and clears it on success`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val errorResponse = Response.error<Any>(
            500,
            "Internal Server Error".toResponseBody("application/json".toMediaType())
        )
        coEvery { syncGameResultsUseCase() } throws HttpException(errorResponse)

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        org.junit.Assert.assertNotNull(syncManager.lastSyncError.value)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("500"))

        // Now simulate success
        val syncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = 100L)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()
        coEvery { syncGameResultsUseCase() } returns Unit

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
        org.junit.Assert.assertNull(syncManager.lastSyncError.value)
    }

    @Test
    fun `triggerSync populates lastSyncError on UnknownHostException`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { syncPlayersUseCase() } throws java.net.UnknownHostException("Unable to resolve host")

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        org.junit.Assert.assertEquals("Server nicht erreichbar. Bitte Internetverbindung und Server-Adresse prüfen.", syncManager.lastSyncError.value)
    }

    @Test
    fun `triggerSync populates lastSyncError on ConnectException and SocketTimeoutException`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { syncPlayersUseCase() } throws java.net.ConnectException("Connection refused")

        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Verbindung fehlgeschlagen. Bitte Server-Adresse und Netzwerk prüfen.", syncManager.lastSyncError.value)

        coEvery { syncPlayersUseCase() } throws java.net.SocketTimeoutException("Timeout")
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Zeitüberschreitung bei Verbindung zum Server.", syncManager.lastSyncError.value)
    }

    @Test
    fun `triggerSync populates lastSyncError on HTTP 401, 404, 409, 426 and generic error`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))

        // 401
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(401, "".toResponseBody(null)))
        syncManager.triggerSync(1L)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("401"))

        // 404
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(404, "".toResponseBody(null)))
        syncManager.triggerSync(1L)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("404"))

        // 409 with message
        val json409 = """{"message":"Already exists"}"""
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(409, json409.toResponseBody(null)))
        syncManager.triggerSync(1L)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("Already exists"))

        // 426
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(426, "".toResponseBody(null)))
        syncManager.triggerSync(1L)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("Inkompatible API-Version"))

        // 426 with plugin message
        val json426 = """{"message":"Version 2.0 erforderlich"}"""
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(426, json426.toResponseBody(null)))
        syncManager.triggerSync(1L)
        assertEquals("Version 2.0 erforderlich", syncManager.lastSyncError.value)

        // 409 without message
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(409, "".toResponseBody(null)))
        syncManager.triggerSync(1L)
        assertEquals("Turnier existiert bereits oder Konflikt auf dem Server (HTTP 409).", syncManager.lastSyncError.value)

        // 500 with custom body
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(500, "Database failure".toResponseBody(null)))
        syncManager.triggerSync(1L)
        assertEquals("Server meldete HTTP 500: Database failure", syncManager.lastSyncError.value)

        // Generic Exception
        coEvery { syncPlayersUseCase() } throws IllegalStateException("Custom failure")
        syncManager.triggerSync(1L)
        org.junit.Assert.assertTrue(syncManager.lastSyncError.value!!.contains("Custom failure"))
    }

    @Test
    fun `triggerSync with HTTP 403 sets FINALIZED status and error message`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val regularTournament = TournamentEntity(id = 1L, remoteId = 10L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, isLocalOnly = false)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(regularTournament, emptyList(), emptyList())
        coEvery { syncPlayersUseCase() } throws HttpException(Response.error<Any>(403, "".toResponseBody(null)))

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
        assertEquals("Turnier ist auf dem Server bereits abgeschlossen (HTTP 403).", syncManager.lastSyncError.value)
    }

    @Test
    fun `checkInitialStatus with isLocalOnly tournament sets SYNCED immediately without triggering sync`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val localOnlyTournament = TournamentEntity(
            id = 1L,
            remoteId = null,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            isLocalOnly = true
        )
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(localOnlyTournament, emptyList(), emptyList())

        syncManager.checkInitialStatus(1L)

        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
        coVerify(exactly = 0) { syncPlayersUseCase() }
        coVerify(exactly = 0) { syncTournamentUseCase() }
        coVerify(exactly = 0) { syncGameResultsUseCase() }
    }

    @Test
    fun `triggerSync with isLocalOnly tournament sets SYNCED immediately without executing sync steps`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 2L, finalized = false))
        val localOnlyTournament = TournamentEntity(
            id = 2L,
            remoteId = null,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            isLocalOnly = true
        )
        coEvery { tournamentDao.getTournament(2L) } returns TournamentWithDetails(localOnlyTournament, emptyList(), emptyList())

        syncManager.triggerSync(2L)

        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)
        coVerify(exactly = 0) { syncPlayersUseCase() }
    }

    @Test
    fun `triggerSync when storage finalized returns FINALIZED`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = true))
        val regularTournament = TournamentEntity(id = 1L, remoteId = null, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, isLocalOnly = false)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(regularTournament, emptyList(), emptyList())

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
        coVerify(exactly = 0) { syncPlayersUseCase() }
    }

    @Test
    fun `triggerSync handles UnknownHostException and sets FAILED status with network error message`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val regularTournament = TournamentEntity(id = 1L, remoteId = null, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, isLocalOnly = false)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(regularTournament, emptyList(), emptyList())
        coEvery { syncPlayersUseCase() } throws java.net.UnknownHostException("Unable to resolve host")

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Server nicht erreichbar. Bitte Internetverbindung und Server-Adresse prüfen.", syncManager.lastSyncError.value)
    }

    @Test
    fun `resolvePostSyncStatus sets default error when tournament not synced and no prior error`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val unsyncedEntity = TournamentEntity(id = 1L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, remoteId = null)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(unsyncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()
        coEvery { syncPlayersUseCase() } returns Unit
        coEvery { syncTournamentUseCase() } returns Unit
        coEvery { syncGameResultsUseCase() } returns Unit

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Turnier konnte nicht mit dem Server abgeglichen werden.", syncManager.lastSyncError.value)
    }

    @Test
    fun `triggerSync extracts plugin message for HTTP 409, 426, and 500 and handles null exception message`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val tournament = TournamentEntity(id = 1L, remoteId = 10L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(tournament, emptyList(), emptyList())

        val jsonType = "application/json".toMediaType()

        // HTTP 409 with plugin message
        coEvery { syncPlayersUseCase() } throws HttpException(
            Response.error<Any>(409, """{"code":"conflict","message":"Paralleles Turnier existiert"}""".toResponseBody(jsonType))
        )
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Konflikt (HTTP 409): Paralleles Turnier existiert", syncManager.lastSyncError.value)

        // HTTP 426 with plugin message
        coEvery { syncPlayersUseCase() } throws HttpException(
            Response.error<Any>(426, """{"code":"upgrade","message":"Bitte App aktualisieren"}""".toResponseBody(jsonType))
        )
        syncManager.triggerSync(1L)
        assertEquals("Bitte App aktualisieren", syncManager.lastSyncError.value)

        // HTTP 500 with plugin message
        coEvery { syncPlayersUseCase() } throws HttpException(
            Response.error<Any>(500, """{"code":"err","message":"Datenbankfehler"}""".toResponseBody(jsonType))
        )
        syncManager.triggerSync(1L)
        assertEquals("Server meldete HTTP 500: Datenbankfehler", syncManager.lastSyncError.value)

        // Generic exception with null message falls back to simpleName
        coEvery { syncPlayersUseCase() } throws IllegalStateException()
        syncManager.triggerSync(1L)
        assertEquals("Synchronisierung fehlgeschlagen: IllegalStateException", syncManager.lastSyncError.value)
    }

    @Test
    fun `resolvePostSyncStatus handles missing tournament as synced and remaining dirty games as failed`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        coEvery { syncPlayersUseCase() } returns Unit
        coEvery { syncTournamentUseCase() } returns Unit
        coEvery { syncGameResultsUseCase() } returns Unit

        // Tournament missing from DB + no dirty games -> SYNCED
        coEvery { tournamentDao.getTournament(1L) } returns null
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns emptyList()
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.SYNCED, syncManager.syncStatus.value)

        // Synced tournament + dirty games remaining -> FAILED with game error message
        val syncedEntity = TournamentEntity(id = 1L, remoteId = 10L, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(syncedEntity, emptyList(), emptyList())
        coEvery { gameDao.getDirtyGamesForTournament(1L) } returns listOf(
            GameEntity(
                id = 1L, tournamentId = 1L, player1Id = 1L, player2Id = 2L, leg = 1, result = de.kindermaenner.monatsblitz.domain.model.GameResult.Win, dirty = true
            )
        )
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Einige Spielergebnisse konnten nicht synchronisiert werden.", syncManager.lastSyncError.value)
    }

    @Test
    fun `checkInitialStatus and triggerSync skip all sync steps when standaloneOfflineMode is enabled`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>()
        every { settingsRepo.standaloneOfflineMode } returns flowOf(true)
        val offlineSyncManager = TournamentSyncManager(
            tournamentStorage = tournamentStorage,
            tournamentDao = tournamentDao,
            gameDao = gameDao,
            syncTournamentUseCase = syncTournamentUseCase,
            syncGameResultsUseCase = syncGameResultsUseCase,
            syncPlayersUseCase = syncPlayersUseCase,
            settingsRepository = settingsRepo
        )
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))

        offlineSyncManager.checkInitialStatus(1L)
        offlineSyncManager.triggerSync(1L)

        assertEquals(SyncStatus.SYNCED, offlineSyncManager.syncStatus.value)
        coVerify(exactly = 0) { syncPlayersUseCase() }
        coVerify(exactly = 0) { syncTournamentUseCase() }
        coVerify(exactly = 0) { syncGameResultsUseCase() }
    }

    @Test
    fun `triggerSync handles BackendApiException 403 and finalizes tournament`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val regularTournament = TournamentEntity(id = 1L, remoteId = null, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, isLocalOnly = false)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(regularTournament, emptyList(), emptyList())
        coEvery { syncGameResultsUseCase() } throws de.kindermaenner.monatsblitz.domain.model.BackendApiException(403, "HTTP 403: finalized")

        syncManager.triggerSync(1L)

        assertEquals(SyncStatus.FINALIZED, syncManager.syncStatus.value)
        assertEquals("Turnier ist auf dem Server bereits abgeschlossen (HTTP 403).", syncManager.lastSyncError.value)
        coVerify { tournamentStorage.finalizeTournament() }
    }

    @Test
    fun `triggerSync handles BackendApiException 401 and 404 and generic codes`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 1L, finalized = false))
        val regularTournament = TournamentEntity(id = 1L, remoteId = null, mode = GameMode.BLITZ_3_2, date = LocalDate.now(), rounds = 1, isLocalOnly = false)
        coEvery { tournamentDao.getTournament(1L) } returns TournamentWithDetails(regularTournament, emptyList(), emptyList())

        coEvery { syncGameResultsUseCase() } throws de.kindermaenner.monatsblitz.domain.model.BackendApiException(401, "HTTP 401")
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Authentifizierungsfehler (HTTP 401). Bitte API-Schlüssel in Einstellungen prüfen.", syncManager.lastSyncError.value)

        coEvery { syncGameResultsUseCase() } throws de.kindermaenner.monatsblitz.domain.model.BackendApiException(404, "HTTP 404")
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("Server-Endpunkt nicht gefunden (HTTP 404). Bitte Server-Adresse in Einstellungen prüfen.", syncManager.lastSyncError.value)

        coEvery { syncGameResultsUseCase() } throws de.kindermaenner.monatsblitz.domain.model.BackendApiException(500, "HTTP 500: boom")
        syncManager.triggerSync(1L)
        assertEquals(SyncStatus.FAILED, syncManager.syncStatus.value)
        assertEquals("HTTP 500: boom", syncManager.lastSyncError.value)
    }
}
