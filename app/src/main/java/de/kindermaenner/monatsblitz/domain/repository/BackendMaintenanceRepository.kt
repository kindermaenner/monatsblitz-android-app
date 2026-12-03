package de.kindermaenner.monatsblitz.domain.repository

sealed interface ConnectionTestResult {
    data class Success(val playerCount: Int) : ConnectionTestResult
    data class Error(val message: String) : ConnectionTestResult
}

data class ReopenTournamentResult(
    val success: Boolean,
    val message: String
)

data class RecreatePostsResult(
    val processed: Int,
    val succeeded: Int,
    val failed: Int
)

interface BackendMaintenanceRepository {
    suspend fun testConnection(rawUrl: String, rawApiKey: String): ConnectionTestResult
    suspend fun verifyMaintenanceKey(maintenanceKey: String): Boolean
    suspend fun reopenTournament(maintenanceKey: String, tournamentId: Long): ReopenTournamentResult
    suspend fun recreatePosts(maintenanceKey: String): RecreatePostsResult
}
