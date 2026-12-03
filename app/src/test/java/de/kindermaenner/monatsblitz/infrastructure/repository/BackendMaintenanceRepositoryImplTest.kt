package de.kindermaenner.monatsblitz.infrastructure.repository

import de.kindermaenner.monatsblitz.domain.repository.ConnectionTestResult
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import de.kindermaenner.monatsblitz.infrastructure.api.MonatsblitzApi
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.RecreatePostsDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ReopenTournamentRequestDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ReopenTournamentResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.VerifyAuthResponseDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class BackendMaintenanceRepositoryImplTest {

    private val api = mockk<MonatsblitzApi>()
    private val tournamentStorage = mockk<TournamentStorage>(relaxed = true)
    private val repository = BackendMaintenanceRepositoryImpl(
        monatsblitzApi = api,
        tournamentStorage = tournamentStorage,
        apiFactory = { _, _ -> api }
    )

    @Test
    fun `testConnection returns error when url is blank`() = runTest {
        val result = repository.testConnection("   ", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Bitte gib eine Server-Adresse ein.", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns error when apiKey is blank`() = runTest {
        val result = repository.testConnection("https://example.com", "")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Bitte gib einen API-Schlüssel ein.", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns success with playerCount when api returns players`() = runTest {
        coEvery { api.getPlayers() } returns listOf(
            PlayerDto(id = 1, surname = "Meier", forename = "Alice"),
            PlayerDto(id = 2, surname = "Mueller", forename = "Bob")
        )

        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Success)
        assertEquals(2, (result as ConnectionTestResult.Success).playerCount)
    }

    @Test
    fun `testConnection returns error when api throws 401 HttpException`() = runTest {
        val response = Response.error<List<PlayerDto>>(401, "".toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "invalid-key")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("API-Schlüssel ungültig"))
    }

    @Test
    fun `testConnection returns error when api throws 403 HttpException`() = runTest {
        val response = Response.error<List<PlayerDto>>(403, "".toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "forbidden-key")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("403"))
    }

    @Test
    fun `testConnection returns error when api throws 404 HttpException`() = runTest {
        val response = Response.error<List<PlayerDto>>(404, "".toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("404"))
    }

    @Test
    fun `testConnection returns error when api throws 426 HttpException with json message in body`() = runTest {
        val errorJson = """{"code":"rest_api_version_mismatch","message":"Plugin erwartet API-Version 2"}"""
        val response = Response.error<List<PlayerDto>>(426, errorJson.toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Plugin erwartet API-Version 2", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns fallback error when api throws 426 HttpException with empty body`() = runTest {
        val response = Response.error<List<PlayerDto>>(426, "".toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("Inkompatible API-Version"))
    }

    @Test
    fun `testConnection returns error when 500 http exception occurs`() = runTest {
        val response = Response.error<List<PlayerDto>>(500, "".toResponseBody(null))
        coEvery { api.getPlayers() } throws HttpException(response)

        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("Server meldete HTTP 500"))
    }

    @Test
    fun `testConnection returns error when host unknown`() = runTest {
        coEvery { api.getPlayers() } throws UnknownHostException("unknown host")

        val result = repository.testConnection("https://unknown.invalid", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Server nicht gefunden. Bitte Adresse prüfen.", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns error when connect exception occurs`() = runTest {
        coEvery { api.getPlayers() } throws ConnectException("connection refused")
        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Verbindung fehlgeschlagen. Bitte Server-Adresse und Netzwerk prüfen.", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns error when timeout occurs`() = runTest {
        coEvery { api.getPlayers() } throws SocketTimeoutException("timeout")
        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertEquals("Zeitüberschreitung bei Verbindung zum Server.", (result as ConnectionTestResult.Error).message)
    }

    @Test
    fun `testConnection returns error when io exception occurs`() = runTest {
        coEvery { api.getPlayers() } throws IOException("disk error")
        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("Netzwerkfehler: disk error"))
    }

    @Test
    fun `testConnection returns error when other generic exception occurs`() = runTest {
        coEvery { api.getPlayers() } throws IllegalStateException("unexpected state")
        val result = repository.testConnection("https://example.com", "key123")
        assertTrue(result is ConnectionTestResult.Error)
        assertTrue((result as ConnectionTestResult.Error).message.contains("Fehler: unexpected state"))
    }

    @Test
    fun `verifyMaintenanceKey returns validity from api`() = runTest {
        coEvery { api.verifyMaintenanceAuth("valid_key") } returns VerifyAuthResponseDto(valid = true)
        coEvery { api.verifyMaintenanceAuth("bad_key") } returns VerifyAuthResponseDto(valid = false)

        assertTrue(repository.verifyMaintenanceKey("valid_key"))
        assertFalse(repository.verifyMaintenanceKey("bad_key"))
    }

    @Test
    fun `reopenTournament updates tournamentStorage on success`() = runTest {
        coEvery { api.reopenTournament("admin_key", ReopenTournamentRequestDto(42L)) } returns
            ReopenTournamentResponseDto(success = true, message = "Wieder geöffnet")

        val result = repository.reopenTournament("admin_key", 42L)

        assertTrue(result.success)
        assertEquals("Wieder geöffnet", result.message)
        coVerify { tournamentStorage.saveTournamentState(42L, false) }
    }

    @Test
    fun `reopenTournament does not update tournamentStorage on failure`() = runTest {
        coEvery { api.reopenTournament("admin_key", ReopenTournamentRequestDto(42L)) } returns
            ReopenTournamentResponseDto(success = false, message = "Nicht gefunden")

        val result = repository.reopenTournament("admin_key", 42L)

        assertFalse(result.success)
        coVerify(exactly = 0) { tournamentStorage.saveTournamentState(any(), any()) }
    }

    @Test
    fun `recreatePosts returns counts from api`() = runTest {
        coEvery { api.recreatePostsWithKey("admin_key") } returns
            RecreatePostsDto(processed = 10, succeeded = 9, failed = 1, success = true)

        val result = repository.recreatePosts("admin_key")

        assertEquals(10, result.processed)
        assertEquals(9, result.succeeded)
        assertEquals(1, result.failed)
    }

    @Test
    fun `default constructor initializes successfully`() {
        val defaultRepo = BackendMaintenanceRepositoryImpl()
        assertNotNull(defaultRepo)
    }
}
