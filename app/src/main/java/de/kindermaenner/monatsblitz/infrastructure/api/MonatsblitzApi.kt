package de.kindermaenner.monatsblitz.infrastructure.api

import de.kindermaenner.monatsblitz.infrastructure.api.dto.AddTournamentPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.AddTournamentPlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGameDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateModeResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateResultDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateResultsDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateTournamentResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateYearPageDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.DeletePlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.FinalizeRequestDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.FinalizeResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.GameDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ModeDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.NewModeDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.NewPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.NewTournamentDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerBatchItemDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerBatchResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.RecreatePostsDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ReopenTournamentRequestDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ReopenTournamentResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ResultBatchItemDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ResultBatchResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ResultDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.TournamentDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdateGameDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdatePlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.UpdatePlayerResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.VerifyAuthResponseDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.WithdrawPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.WithdrawPlayerResponseDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface MonatsblitzApi {

    companion object {
        const val API_VERSION: Int = 1
    }

    // Player interface
    @GET("players")
    suspend fun getPlayers(): List<PlayerDto>

    @POST("player")
    suspend fun createPlayer(
        @Body request: NewPlayerDto
    ): PlayerBatchItemDto

    @POST("player")
    suspend fun createPlayers(
        @Body request: List<NewPlayerDto>
    ): PlayerBatchResponseDto

    @PUT("player/{id}")
    suspend fun updatePlayer(
        @Path("id") id: Long,
        @Body request: UpdatePlayerDto
    ): UpdatePlayerResponseDto

    @DELETE("player/{id}")
    suspend fun deletePlayer(
        @Path("id") id: Long,
        @Header("X-MB-Maintenance-Key") maintenanceKey: String
    ): DeletePlayerResponseDto

    // Mode interface
    @GET("modes")
    suspend fun getModes(): List<ModeDto>

    @POST("mode")
    suspend fun createMode(
        @Body request: NewModeDto
    ): CreateModeResponseDto

    // tournament interface

    @GET(value = "tournaments")
    suspend fun getTournaments(): List<TournamentDto>

    @GET("tournament/{id}")
    suspend fun getTournament(
        @Path("id") id: Int
    ): TournamentDto

    @POST("tournament")
    suspend fun createTournament(
        @Body request: NewTournamentDto
    ): CreateTournamentResponseDto


    @GET(value = "games/{tournament_id}")
    suspend fun getGames(
        @Path("tournament_id") tournamentId: Int
    ): List<GameDto>

    // Game Interface

    @POST(value = "game")
    suspend fun createGame(
        @Body request: CreateGameDto
    ): GameDto

    @POST(value = "game")
    suspend fun updateGame(
        @Body request: UpdateGameDto
    ): GameDto

    @PUT(value = "game")
    suspend fun updateGamePut(
        @Body request: UpdateGameDto
    ): GameDto

    @POST(value = "game")
    suspend fun createGames(
        @Body request: CreateGamesDto
    ): CreateGamesResponseDto

    // Result Interface

    @GET(value = "results/{tournament_id}")
    suspend fun getResults(
        @Path("tournament_id") tournamentId: Int
    ): List<ResultDto>

    @POST(value = "result")
    suspend fun createResult(
        @Body request: CreateResultDto
    ): ResultBatchItemDto

    @POST(value = "result")
    suspend fun createResults(
        @Body request: CreateResultsDto
    ): ResultBatchResponseDto


    // Finalizeation Interface

    @POST(value = "finalize")
    suspend fun finalize(
        @Body request: FinalizeRequestDto
    ): FinalizeResponseDto

    @POST(value = "buildYearPage")
    suspend fun createYearPage(
        @Body request: CreateYearPageDto
    ): CreateYearPageDto

    @POST(value = "recreatePosts")
    suspend fun recreatePosts(): RecreatePostsDto

    @POST(value = "tournament/withdraw")
    suspend fun withdrawPlayer(
        @Body request: WithdrawPlayerDto
    ): WithdrawPlayerResponseDto

    @POST(value = "tournament/player")
    suspend fun addTournamentPlayer(
        @Body request: AddTournamentPlayerDto
    ): AddTournamentPlayerResponseDto

    @GET("auth/verify")
    suspend fun verifyMaintenanceAuth(
        @Header("X-MB-Maintenance-Key") maintenanceKey: String
    ): VerifyAuthResponseDto

    @POST("tournament/reopen")
    suspend fun reopenTournament(
        @Header("X-MB-Maintenance-Key") maintenanceKey: String,
        @Body request: ReopenTournamentRequestDto
    ): ReopenTournamentResponseDto

    @POST("recreatePosts")
    suspend fun recreatePostsWithKey(
        @Header("X-MB-Maintenance-Key") maintenanceKey: String
    ): RecreatePostsDto
}
