package de.kindermaenner.monatsblitz.infrastructure.repository

import android.util.Log
import androidx.room.withTransaction
import de.kindermaenner.monatsblitz.domain.model.BackendApiException
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.PlayerWithdrawRule
import de.kindermaenner.monatsblitz.domain.model.NewTournament
import de.kindermaenner.monatsblitz.domain.model.PlayerRankingEntry
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.TournamentRankingItem
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.TournamentRepository
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import de.kindermaenner.monatsblitz.infrastructure.api.MonatsblitzApi
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateGamesDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.AddTournamentPlayerDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.CreateResultsDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.FinalizeRequestDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.GameDtoData
import de.kindermaenner.monatsblitz.infrastructure.api.dto.NewTournamentDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.ResultDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.WithdrawPlayerDto
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.repository.RemoteOpenTournamentInfo
import de.kindermaenner.monatsblitz.domain.usecase.CreateNewGamesUseCase
import de.kindermaenner.monatsblitz.infrastructure.api.dto.GameDto
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toDetailedErrorMessage
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toEntity
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toGameResult
import de.kindermaenner.monatsblitz.infrastructure.api.dto.toResultString
import java.time.LocalDate
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.AppDatabase
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.GameDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.PlayerDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.TournamentDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.dao.TournamentPlayerDao
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.GameEntity
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.relation.TournamentWithDetails
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.PlayerEntity
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.TournamentPlayerCrossRef
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.mapper.toDomain
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.mapper.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

class TournamentRepositoryImpl(
    private val tournamentDao: TournamentDao,
    private val tournamentPlayerDao: TournamentPlayerDao,
    private val gameDao: GameDao,
    private val database: AppDatabase,
    private val tournamentStorage: TournamentStorage,
    private val playerDao: PlayerDao? = null,
    private val monatsblitzApi: MonatsblitzApi? = null,
    private val createNewGamesUseCase: CreateNewGamesUseCase = CreateNewGamesUseCase(),
    private val settingsRepository: SettingsRepository? = null
) : TournamentRepository {

    private suspend fun isStandaloneOffline(): Boolean =
        runCatching { settingsRepository?.standaloneOfflineMode?.first() }.getOrNull() == true

    override fun observeTournaments(): Flow<List<Tournament>> {
        return tournamentDao.observeTournaments()
            .map { entities ->
                entities.map { it.toDomain() }
            }
    }

    override fun observeTournament(id: Long): Flow<Tournament?> {
        return tournamentDao.observeTournament(id)
            .map { it?.toDomain() }
    }

    override suspend fun getTournamentById(id: Long): Tournament? {
        val entity = tournamentDao.getTournament(id)
        return entity?.toDomain()
    }

    override suspend fun createTournament(request: NewTournament): Tournament {
        return database.withTransaction {
            val tournamentEntity = request.toEntity()
            val tournamentId = tournamentDao.insert(
                tournamentEntity
            )

            val gameEntities = request.games.map {
                it.toEntity(
                    tournamentId = tournamentId
                )
            }

            val gameIds = gameDao.insertAll(gameEntities)

            val savedGameEntities = gameEntities.mapIndexed { index, entity ->
                entity.copy(id = gameIds[index])
            }

            val playerRefs = request.players.map {
                TournamentPlayerCrossRef(
                    tournamentId = tournamentId,
                    playerId = it.id
                )
            }
            tournamentPlayerDao.insertAll(playerRefs)

            tournamentStorage.saveTournamentState(tournamentId, false)
            tournamentEntity
                .copy(id = tournamentId)
                .toDomain(savedGameEntities, players = request.players)
        }
    }

    override suspend fun updateGameResult(
        tournamentId: Long,
        playerId1: Long,
        playerId2: Long,
        leg: Int,
        result: GameResult
    ) {
        val minPlayerId = minOf(playerId1, playerId2)
        val maxPlayerId = maxOf(playerId1, playerId2)
        val canonicalResult = if (playerId1 <= playerId2) result else result.opposite()

        Log.i(TAG, "updateGameResult called with tournamentId=$tournamentId, playerId1=$minPlayerId, playerId2=$maxPlayerId, leg=$leg, result=$canonicalResult")
        val game = gameDao.getGameByPlayers(tournamentId, minPlayerId, maxPlayerId, leg)

        if (game != null) {
            val shouldBeDirty = canonicalResult != GameResult.Open || game.remoteId != null
            Log.i(TAG, "updateGameResult: Updating existing game: $game")
            gameDao.update(game.copy(result = canonicalResult, dirty = shouldBeDirty))
        } else {
            val newGame = GameEntity(
                tournamentId = tournamentId,
                player1Id = minPlayerId,
                player2Id = maxPlayerId,
                leg = leg,
                result = canonicalResult,
                dirty = canonicalResult != GameResult.Open
            )
            Log.i(TAG, "updateGameResult: Inserting new game: $newGame")
            gameDao.insert(newGame)
        }
    }

    override suspend fun resetTournament() {
        val currentState = tournamentStorage.getTournamentState().first()
        if (currentState != null && !currentState.finalized) {
            database.withTransaction {
                tournamentPlayerDao.deleteForTournament(currentState.tournamentId)
                tournamentDao.deleteById(currentState.tournamentId)
            }
        }
        tournamentStorage.resetAll()
    }

    override suspend fun saveRankings(rankings: List<PlayerRankingEntry>) {
        if (rankings.isEmpty()) {
            tournamentPlayerDao.upsertAll(emptyList())
            return
        }
        val existingHasLeftByTournament = rankings
            .map { it.tournamentId }
            .distinct()
            .associateWith { tournamentId ->
                tournamentPlayerDao.getRankingForTournament(tournamentId)
                    .associate { it.playerId to it.hasLeft }
            }
        val entities = rankings.map { entry ->
            val hasLeft = existingHasLeftByTournament[entry.tournamentId]?.get(entry.playerId) ?: false
            entry.toEntity().copy(hasLeft = hasLeft)
        }
        tournamentPlayerDao.upsertAll(entities)
    }

    override fun observeTournamentRanking(tournamentId: Long): Flow<List<TournamentRankingItem>> {
        return tournamentPlayerDao.observeRankingWithPlayers(tournamentId)
            .map { entries ->
                entries.map { entry ->
                    val fullName = if (entry.vorname != null && entry.name != null) {
                        "${entry.vorname} ${entry.name}"
                    } else {
                        "Unbekannt"
                    }
                    val displayName = if (entry.hasLeft) "$fullName (z)" else fullName
                    TournamentRankingItem(
                        playerId = entry.playerId,
                        name = displayName,
                        points = entry.points ?: 0.0,
                        rank = entry.rank
                    )
                }
            }
    }

    override suspend fun withdrawPlayer(
        tournamentId: Long,
        playerId: Long,
        rule: PlayerWithdrawRule
    ) {
        tournamentPlayerDao.setPlayerWithdrawn(tournamentId, playerId, true)

        val games = gameDao.getGamesForTournament(tournamentId)
        val openGamesToUpdate = games.filter { game ->
            (game.player1Id == playerId || game.player2Id == playerId) && game.result == GameResult.Open
        }

        openGamesToUpdate.forEach { game ->
            val newResult = when (rule) {
                PlayerWithdrawRule.YOUTH_DRAW -> GameResult.ForfeitDraw
                PlayerWithdrawRule.REGULAR_LOSS -> {
                    if (game.player1Id == playerId) {
                        GameResult.ForfeitLoss
                    } else {
                        GameResult.ForfeitWin
                    }
                }
            }
            gameDao.update(game.copy(result = newResult, dirty = true))
        }

        val tournament = tournamentDao.getTournament(tournamentId)
        val player = playerDao?.getPlayerById(playerId)
        val remoteTournamentId = tournament?.tournament?.remoteId
        val remotePlayerId = player?.remoteId
        if (!isStandaloneOffline() && remoteTournamentId != null && remotePlayerId != null && monatsblitzApi != null) {
            try {
                monatsblitzApi.withdrawPlayer(
                    WithdrawPlayerDto(
                        tournamentId = remoteTournamentId.toInt(),
                        playerId = remotePlayerId.toInt(),
                        hasLeft = 1
                    )
                )
            } catch (e: Exception) {
                Log.w(TAG, "withdrawPlayer: Failed to notify remote backend", e)
            }
        }
    }

    override suspend fun addPlayerToTournament(
        tournamentId: Long,
        playerId: Long
    ) {
        val tournamentWithDetails = tournamentDao.getTournament(tournamentId)
            ?: throw IllegalArgumentException("Turnier mit ID $tournamentId nicht gefunden")

        val existingPlayerIds = tournamentWithDetails.players.map { it.id }.toSet()
        if (playerId in existingPlayerIds) {
            return
        }

        val resolvedPlayerDao = requirePlayerDao()
        val playerEntity = resolvedPlayerDao.getPlayerById(playerId)
            ?: throw IllegalArgumentException("Spieler mit ID $playerId nicht gefunden")

        val isOffline = isStandaloneOffline()
        if (!tournamentWithDetails.tournament.isLocalOnly && !isOffline && playerEntity.isLocal) {
            resolvedPlayerDao.promoteLocalPlayer(playerId)
        }

        database.withTransaction {
            tournamentPlayerDao.insertAll(
                listOf(
                    TournamentPlayerCrossRef(
                        tournamentId = tournamentId,
                        playerId = playerId,
                        hasLeft = false
                    )
                )
            )

            val newGames = buildNewGamesForAddedPlayer(tournamentId, playerId, tournamentWithDetails)
            if (newGames.isNotEmpty()) {
                gameDao.insertAll(newGames)
            }
        }

        if (!tournamentWithDetails.tournament.isLocalOnly && !isOffline) {
            val updatedPlayerEntity = resolvedPlayerDao.getPlayerById(playerId) ?: playerEntity
            notifyRemoteAddPlayer(tournamentWithDetails.tournament.remoteId, updatedPlayerEntity.remoteId)
        }
    }

    private fun isPastForfeitDraw(playerId: Long, games: List<GameEntity>): Boolean {
        val playerGames = games.filter { it.player1Id == playerId || it.player2Id == playerId }
        val hasOwnForfeitLoss = playerGames.any { game ->
            (game.player1Id == playerId && game.result == GameResult.ForfeitLoss) ||
                (game.player2Id == playerId && game.result == GameResult.ForfeitWin)
        }
        if (hasOwnForfeitLoss) {
            return false
        }
        return playerGames.any { it.result == GameResult.ForfeitDraw }
    }

    private fun determineInitialResultForAddedPlayer(
        newPlayerId: Long,
        existingPlayerId: Long,
        isWithdrawn: Boolean,
        games: List<GameEntity>
    ): GameResult {
        if (!isWithdrawn) return GameResult.Open
        if (isPastForfeitDraw(existingPlayerId, games)) return GameResult.ForfeitDraw

        val minId = minOf(newPlayerId, existingPlayerId)
        return if (minId == newPlayerId) GameResult.ForfeitWin else GameResult.ForfeitLoss
    }

    private fun buildNewGamesForAddedPlayer(
        tournamentId: Long,
        newPlayerId: Long,
        tournamentWithDetails: TournamentWithDetails
    ): List<GameEntity> {
        val rounds = maxOf(1, tournamentWithDetails.tournament.rounds)
        val withdrawnPlayerIds = tournamentWithDetails.playerRefs
            .filter { it.hasLeft }
            .map { it.playerId }
            .toSet()

        val newGames = mutableListOf<GameEntity>()
        for (existingPlayer in tournamentWithDetails.players) {
            val isWithdrawn = withdrawnPlayerIds.contains(existingPlayer.id)
            val initialResult = determineInitialResultForAddedPlayer(
                newPlayerId = newPlayerId,
                existingPlayerId = existingPlayer.id,
                isWithdrawn = isWithdrawn,
                games = tournamentWithDetails.games
            )

            for (leg in 1..rounds) {
                newGames.add(
                    GameEntity(
                        tournamentId = tournamentId,
                        player1Id = minOf(newPlayerId, existingPlayer.id),
                        player2Id = maxOf(newPlayerId, existingPlayer.id),
                        leg = leg,
                        result = initialResult,
                        dirty = initialResult != GameResult.Open
                    )
                )
            }
        }
        return newGames
    }

    private suspend fun notifyRemoteAddPlayer(remoteTournamentId: Long?, remotePlayerId: Long?) {
        if (remoteTournamentId == null || remotePlayerId == null || monatsblitzApi == null) {
            return
        }
        try {
            monatsblitzApi.addTournamentPlayer(
                AddTournamentPlayerDto(
                    tournamentId = remoteTournamentId.toInt(),
                    playerId = remotePlayerId.toInt()
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "addPlayerToTournament: Failed to notify remote backend", e)
        }
    }

    override suspend fun updateTournamentRounds(tournamentId: Long, rounds: Int) {
        require(rounds in 1..2) { "Nur 1 oder 2 Runden werden unterstützt" }

        val tournamentWithDetails = tournamentDao.getTournament(tournamentId)
            ?: throw IllegalArgumentException("Turnier mit ID $tournamentId nicht gefunden")

        val currentRounds = tournamentWithDetails.tournament.rounds
        if (currentRounds == rounds) {
            return
        }

        database.withTransaction {
            if (rounds == 2) {
                val newGames = createMissingLeg2Games(tournamentId, tournamentWithDetails)
                if (newGames.isNotEmpty()) {
                    gameDao.insertAll(newGames)
                }
            } else {
                gameDao.deleteGamesForLegGreaterThan(tournamentId, 1)
            }

            tournamentDao.updateTournamentRounds(tournamentId, rounds)
        }

        syncTournamentRoundsUpdate(
            isLocalOnly = tournamentWithDetails.tournament.isLocalOnly,
            remoteId = tournamentWithDetails.tournament.remoteId
        )
    }

    private fun determineInitialResultForLeg2(
        minId: Long,
        maxId: Long,
        withdrawnPlayerIds: Set<Long>,
        pastGames: List<GameEntity>
    ): GameResult {
        val isP1Withdrawn = withdrawnPlayerIds.contains(minId)
        val isP2Withdrawn = withdrawnPlayerIds.contains(maxId)

        return when {
            isP1Withdrawn && isP2Withdrawn -> GameResult.ForfeitDraw
            isP1Withdrawn -> {
                if (isPastForfeitDraw(minId, pastGames)) GameResult.ForfeitDraw else GameResult.ForfeitLoss
            }
            isP2Withdrawn -> {
                if (isPastForfeitDraw(maxId, pastGames)) GameResult.ForfeitDraw else GameResult.ForfeitWin
            }
            else -> GameResult.Open
        }
    }

    private fun createMissingLeg2Games(
        tournamentId: Long,
        tournamentWithDetails: TournamentWithDetails
    ): List<GameEntity> {
        val withdrawnPlayerIds = tournamentWithDetails.playerRefs
            .filter { it.hasLeft }
            .map { it.playerId }
            .toSet()

        val existingLeg2Games = tournamentWithDetails.games.filter { it.leg == 2 }
        val newGames = mutableListOf<GameEntity>()
        val players = tournamentWithDetails.players

        for (i in players.indices) {
            for (j in i + 1 until players.size) {
                val minId = minOf(players[i].id, players[j].id)
                val maxId = maxOf(players[i].id, players[j].id)
                val alreadyExists = existingLeg2Games.any { it.player1Id == minId && it.player2Id == maxId }
                if (!alreadyExists) {
                    val initialResult = determineInitialResultForLeg2(
                        minId = minId,
                        maxId = maxId,
                        withdrawnPlayerIds = withdrawnPlayerIds,
                        pastGames = tournamentWithDetails.games
                    )
                    newGames.add(
                        GameEntity(
                            tournamentId = tournamentId,
                            player1Id = minId,
                            player2Id = maxId,
                            leg = 2,
                            result = initialResult,
                            dirty = initialResult != GameResult.Open
                        )
                    )
                }
            }
        }
        return newGames
    }

    private suspend fun syncTournamentRoundsUpdate(isLocalOnly: Boolean, remoteId: Long?) {
        if (!isLocalOnly && !isStandaloneOffline() && remoteId == null && monatsblitzApi != null) {
            try {
                syncDirtyTournaments()
            } catch (e: Exception) {
                Log.w(TAG, "updateTournamentRounds: Failed to sync tournament update to remote backend", e)
            }
        }
    }

    override suspend fun syncDirtyTournaments() {
        if (isStandaloneOffline()) {
            Log.i(TAG, "syncDirtyTournaments: skipped in standalone offline mode")
            return
        }
        val api = requireApi()

        val dirtyTournaments = tournamentDao.getDirtyTournaments()
        Log.i(TAG, "syncDirtyTournaments: found ${dirtyTournaments.size} dirty tournaments")
        dirtyTournaments.forEach {
            if (it.tournament.isLocalOnly) {
                tournamentDao.markTournamentAsClean(it.tournament.id)
                return@forEach
            }
            if (it.tournament.remoteId != null) {
                Log.i(TAG, "syncDirtyTournaments: Tournament ${it.tournament.id} already has remoteId=${it.tournament.remoteId}; skipping POST /tournament")
                tournamentDao.markTournamentAsClean(it.tournament.id)
                return@forEach
            }
            val dto = NewTournamentDto(
                date = it.tournament.date.toString(),
                mode = it.tournament.mode.displayName,
                roundCount = it.tournament.rounds,
                label = it.tournament.label,
                countsForRanking = it.tournament.countsForRanking,
                confirmParallel = true,
                playerIds = it.players.mapNotNull { player -> player.remoteId }
            )
            try {
                Log.i(TAG, "syncDirtyTournaments: Sending tournament to API: $dto")
                val response = api.createTournament(dto)
                Log.i(TAG, "syncDirtyTournaments: Response from API: $response")
                if (response.success) {
                    tournamentDao.updateTournamentRemoteId(it.tournament.id, response.tournamentId)
                }
            } catch (e: HttpException) {
                Log.e(TAG, "syncDirtyTournaments: HTTP error ${e.code()}", e)
                handleCreateTournamentConflict(api, it.tournament.id, it.tournament.date.toString(), e)
            }
        }
    }

    private inline fun <T> mapHttpErrors(block: () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw BackendApiException(
            httpCode = e.code(),
            message = e.toDetailedErrorMessage(),
            cause = e
        )
    }

    private suspend fun handleCreateTournamentConflict(
        api: MonatsblitzApi,
        localTournamentId: Long,
        tournamentDate: String,
        exception: HttpException
    ) {
        if (exception.code() != 409) {
            throw BackendApiException(
                httpCode = exception.code(),
                message = exception.toDetailedErrorMessage(),
                cause = exception
            )
        }
        val existingOpenTournament = mapHttpErrors { api.getTournaments() }.firstOrNull { remote ->
            remote.date == tournamentDate && remote.status.equals("open", ignoreCase = true)
        } ?: throw BackendApiException(
            httpCode = exception.code(),
            message = exception.toDetailedErrorMessage(),
            cause = exception
        )

        tournamentDao.updateTournamentRemoteId(localTournamentId, existingOpenTournament.id)
    }

    override suspend fun syncDirtyGames() {
        if (isStandaloneOffline()) {
            Log.i(TAG, "syncDirtyGames: skipped in standalone offline mode")
            return
        }
        val api = requireApi()

        val gamesByTournament = gameDao.getGamesForSync()
            .groupBy { it.tournamentRemoteId }
        gamesByTournament.forEach { (tournamentRemoteId, games) ->
            val data = games.map { syncData ->
                GameDtoData(
                    gameId = syncData.remoteGameId?.toInt(),
                    player1Id = syncData.player1Id.toInt(),
                    player2Id = syncData.player2Id.toInt(),
                    leg = syncData.leg,
                    result = syncData.result.toResultString()
                )
            }

            val response = mapHttpErrors {
                api.createGames(
                    CreateGamesDto(
                        tournamentId = tournamentRemoteId,
                        games = data
                    )
                )
            }
            if (response.success) {
                games.forEachIndexed { index, game ->
                    val remoteGameId = response.items.getOrNull(index)?.gameId ?: 0
                    if (remoteGameId > 0) {
                        gameDao.markGameAsSynced(game.localGameId, remoteGameId)
                    } else {
                        Log.e(TAG, "syncDirtyGames: Server returned invalid gameId ($remoteGameId) for game ${game.localGameId}")
                    }
                }
            }
        }
    }

    override suspend fun submitResultsAndFinalize(tournamentId: Long) {
        check(!isStandaloneOffline()) { "Finalisierung auf dem Server im dauerhaften Offline-Modus nicht verfügbar" }
        val api = requireApi()
        val resolvedPlayerDao = requirePlayerDao()

        val tournamentWithDetails = tournamentDao.getTournament(tournamentId)
            ?: throw IllegalStateException("Turnier mit ID $tournamentId nicht gefunden")

        val remoteId = tournamentWithDetails.tournament.remoteId
            ?: throw IllegalStateException("Turnier konnte nicht mit dem Server synchronisiert werden")

        val rankings = tournamentPlayerDao.getRankingForTournament(tournamentId)
        val playerEntities = resolvedPlayerDao.getPlayersByIds(rankings.map { it.playerId }).associateBy { it.id }

        val resultDtos = rankings.map { entry ->
            val player = playerEntities[entry.playerId]
                ?: throw IllegalStateException("Spieler mit ID ${entry.playerId} nicht gefunden")
            val playerRemoteId = player.remoteId
                ?: throw IllegalStateException("Spieler ${player.vorname} ${player.name} hat keine Remote-ID")

            ResultDto(
                playerId = playerRemoteId.toInt(),
                points = entry.points ?: 0.0,
                rank = entry.rank ?: 0
            )
        }

        val createResultsResponse = mapHttpErrors {
            api.createResults(
                CreateResultsDto(
                    tournamentId = remoteId.toInt(),
                    results = resultDtos
                )
            )
        }
        if (!createResultsResponse.success) {
            val errorMsg = createResultsResponse.errors?.joinToString() ?: "Ergebnisse konnten nicht übertragen werden"
            throw IllegalStateException(errorMsg)
        }

        val withdrawnPlayerRefs = tournamentPlayerDao.getRankingForTournament(tournamentId).filter { it.hasLeft }
        val withdrawnRemoteIds = withdrawnPlayerRefs.mapNotNull { ref ->
            playerEntities[ref.playerId]?.remoteId?.toInt()
        }

        val finalizeResponse = mapHttpErrors {
            api.finalize(
                FinalizeRequestDto(
                    tournamentId = remoteId.toInt(),
                    withdrawnPlayerIds = withdrawnRemoteIds.ifEmpty { null },
                    roundCount = tournamentWithDetails.tournament.rounds
                )
            )
        }
        check(finalizeResponse.success) { "Finalisierung auf dem Server fehlgeschlagen" }

        tournamentStorage.finalizeTournament()
    }

    override suspend fun finalizeLocalTournament(tournamentId: Long) {
        tournamentStorage.finalizeTournament()
    }

    override suspend fun getActiveOpenTournamentId(): Long? {
        val state = tournamentStorage.getTournamentState().first()
        if (state == null || state.finalized) {
            return null
        }

        if (isStandaloneOffline()) {
            return state.tournamentId
        }

        val api = monatsblitzApi ?: return state.tournamentId
        val isRemoteFinalized = try {
            val tournament = tournamentDao.getTournament(state.tournamentId)
            val remoteId = tournament?.tournament?.remoteId ?: return state.tournamentId
            val remoteTournament = api.getTournament(remoteId.toInt())
            val finalized = remoteTournament.status.equals("finalized", ignoreCase = true)
            if (finalized) {
                tournamentStorage.finalizeTournament()
            }
            finalized
        } catch (_: Exception) {
            false
        }

        return if (isRemoteFinalized) null else state.tournamentId
    }

    override suspend fun getRemoteOpenTournament(): RemoteOpenTournamentInfo? {
        if (isStandaloneOffline()) {
            return null
        }
        val api = monatsblitzApi ?: return null
        return try {
            val remoteList = api.getTournaments()
            val openSummary = remoteList.firstOrNull { it.status.equals("open", ignoreCase = true) } ?: return null

            val currentState = tournamentStorage.getTournamentState().first()
            if (currentState != null && !currentState.finalized) {
                val localTournament = tournamentDao.getTournament(currentState.tournamentId)
                if (localTournament?.tournament?.remoteId?.toInt() == openSummary.id) {
                    return null
                }
            }

            // In case the list endpoint did not include players or has partial data,
            // query the full tournament details to get the exact player IDs.
            val fullTournament = try {
                api.getTournament(openSummary.id)
            } catch (e: Exception) {
                Log.w(TAG, "getRemoteOpenTournament: could not fetch full tournament details: ${e.message}")
                openSummary
            }

            RemoteOpenTournamentInfo(
                id = fullTournament.id,
                date = fullTournament.date,
                mode = fullTournament.mode,
                roundCount = fullTournament.roundCount,
                playerCount = fullTournament.playerIds.size,
                dailyNumber = fullTournament.dailyNumber,
                label = fullTournament.label,
                countsForRanking = fullTournament.countsForRanking
            )
        } catch (e: Exception) {
            Log.e(TAG, "getRemoteOpenTournament failed: ${e.message}", e)
            null
        }
    }

    override suspend fun adoptRemoteTournament(remoteTournamentId: Int): Long {
        check(!isStandaloneOffline()) { "Übernahme von Server-Turnieren im dauerhaften Offline-Modus nicht verfügbar" }
        val api = requireApi()
        val resolvedPlayerDao = requirePlayerDao()

        // 1. Spielerliste vorab vollständig synchronisieren / auffrischen
        refreshPlayersBeforeAdopt(api, resolvedPlayerDao)

        // 2. Turnier- und Partiedaten laden
        val remoteTournament = mapHttpErrors { api.getTournament(remoteTournamentId) }
        val remoteGames = fetchRemoteGamesOrEmpty(api, remoteTournamentId)

        val remotePlayerIds = remoteTournament.playerIds
        val localPlayers = remotePlayerIds.mapNotNull { remoteId ->
            resolvedPlayerDao.getPlayerByRemoteId(remoteId)
        }
        if (localPlayers.size < remotePlayerIds.size) {
            val missing = remotePlayerIds.filter { remoteId -> resolvedPlayerDao.getPlayerByRemoteId(remoteId) == null }
            Log.e(TAG, "adoptRemoteTournament: Could not resolve all players locally. Missing remote IDs: $missing")
        }

        val domainPlayers = localPlayers.map { it.toDomain() }
        val mode = GameMode.fromString(remoteTournament.mode)
        val rounds = maxOf(1, remoteTournament.roundCount)
        val parsedDate = runCatching { LocalDate.parse(remoteTournament.date) }.getOrElse { LocalDate.now() }

        val localTournamentId = database.withTransaction {
            val tournamentId = upsertTournamentEntity(remoteTournamentId, mode, rounds, parsedDate)

            val withdrawnRemoteIds = remoteTournament.withdrawnPlayerIds.toSet()
            val playerRefs = localPlayers.map {
                val hasLeft = it.remoteId != null && withdrawnRemoteIds.contains(it.remoteId)
                TournamentPlayerCrossRef(
                    tournamentId = tournamentId,
                    playerId = it.id,
                    hasLeft = hasLeft
                )
            }
            tournamentPlayerDao.deleteForTournament(tournamentId)
            tournamentPlayerDao.insertAll(playerRefs)

            val baseGames = createNewGamesUseCase(domainPlayers, rounds)
            val gameEntities = reconcileGames(tournamentId, baseGames, remoteGames, resolvedPlayerDao)

            gameDao.deleteForTournament(tournamentId)
            gameDao.insertAll(gameEntities)

            val withdrawnLocalIds = localPlayers
                .filter { it.remoteId != null && withdrawnRemoteIds.contains(it.remoteId) }
                .map { it.id }
                .toSet()
            saveTournamentRankings(tournamentId, localPlayers, gameEntities, withdrawnLocalIds)

            tournamentStorage.saveTournamentState(tournamentId, false)
            tournamentId
        }

        return localTournamentId
    }

    private suspend fun refreshPlayersBeforeAdopt(api: MonatsblitzApi, resolvedPlayerDao: PlayerDao) {
        try {
            api.getPlayers().forEach { dto ->
                reconcileRemotePlayer(dto, resolvedPlayerDao)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "adoptRemoteTournament: could not refresh players from server: ${e.message}", e)
        }
    }

    private suspend fun reconcileRemotePlayer(
        dto: de.kindermaenner.monatsblitz.infrastructure.api.dto.PlayerDto,
        resolvedPlayerDao: PlayerDao
    ) {
        val remoteId = dto.id
        val forename = dto.forename.trim()
        val surname = dto.surname.trim()
        val rufname = (dto.rufname ?: "").trim()

        val existingByRemoteId = resolvedPlayerDao.getPlayerByRemoteId(remoteId)
        if (existingByRemoteId != null) {
            resolvedPlayerDao.update(
                existingByRemoteId.copy(
                    name = surname,
                    vorname = forename,
                    rufname = rufname,
                    lastParticipated = dto.lastParticipated,
                    dirty = false,
                    isLocal = false
                )
            )
            return
        }

        val existingByName = resolvedPlayerDao.findPlayersByNameAndRufname(forename, surname, rufname).firstOrNull()
            ?: resolvedPlayerDao.findPlayersByName(forename, surname).firstOrNull()

        if (existingByName != null) {
            resolvedPlayerDao.setRemoteId(playerId = existingByName.id, remoteId = remoteId)
        } else {
            resolvedPlayerDao.insert(
                dto.toEntity().copy(
                    name = surname,
                    vorname = forename,
                    rufname = rufname,
                    dirty = false,
                    isLocal = false
                )
            )
        }
    }

    private suspend fun fetchRemoteGamesOrEmpty(api: MonatsblitzApi, remoteTournamentId: Int): List<GameDto> {
        return try {
            api.getGames(remoteTournamentId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "adoptRemoteTournament: could not fetch games: ${e.message}", e)
            emptyList()
        }
    }

    private suspend fun upsertTournamentEntity(
        remoteTournamentId: Int,
        mode: GameMode,
        rounds: Int,
        parsedDate: LocalDate
    ): Long {
        val existingTournamentWithDetails = tournamentDao.getTournamentByRemoteId(remoteTournamentId)
        return if (existingTournamentWithDetails != null) {
            val tournamentId = existingTournamentWithDetails.tournament.id
            tournamentDao.update(
                existingTournamentWithDetails.tournament.copy(
                    mode = mode,
                    date = parsedDate,
                    rounds = rounds,
                    dirty = false
                )
            )
            tournamentId
        } else {
            val newEntity = de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.TournamentEntity(
                mode = mode,
                date = parsedDate,
                rounds = rounds,
                remoteId = remoteTournamentId.toLong(),
                dirty = false
            )
            tournamentDao.insert(newEntity)
        }
    }

    private data class ReconciledRemoteGame(
        val dto: GameDto,
        val localPlayer1Id: Long,
        val localPlayer2Id: Long
    )

    private suspend fun reconcileGames(
        tournamentId: Long,
        baseGames: List<de.kindermaenner.monatsblitz.domain.model.NewGame>,
        remoteGames: List<GameDto>,
        resolvedPlayerDao: PlayerDao
    ): List<GameEntity> {
        val remoteGameMap = mutableMapOf<Triple<Long, Long, Int>, ReconciledRemoteGame>()
        remoteGames.forEach { rg ->
            val lp1 = resolvedPlayerDao.getPlayerByRemoteId(rg.player1Id.toLong())?.id
            val lp2 = resolvedPlayerDao.getPlayerByRemoteId(rg.player2Id.toLong())?.id
            if (lp1 != null && lp2 != null) {
                remoteGameMap[Triple(minOf(lp1, lp2), maxOf(lp1, lp2), rg.leg)] = ReconciledRemoteGame(
                    dto = rg,
                    localPlayer1Id = lp1,
                    localPlayer2Id = lp2
                )
            }
        }

        return baseGames.map { bg ->
            val pMin = minOf(bg.player1Id, bg.player2Id)
            val pMax = maxOf(bg.player1Id, bg.player2Id)
            val remoteGame = remoteGameMap[Triple(pMin, pMax, bg.leg)]

            val (result, remoteGameId) = if (remoteGame != null) {
                val rawResult = remoteGame.dto.result.toGameResult()
                val canonicalResult = if (remoteGame.localPlayer1Id == pMin) rawResult else rawResult.opposite()
                val gameId = remoteGame.dto.resolvedId.takeIf { it > 0 }?.toLong()
                Pair(canonicalResult, gameId)
            } else {
                Pair(bg.result, null)
            }

            val isDirty = remoteGameId == null && result != GameResult.Open

            GameEntity(
                tournamentId = tournamentId,
                player1Id = pMin,
                player2Id = pMax,
                leg = bg.leg,
                result = result,
                remoteId = remoteGameId,
                dirty = isDirty
            )
        }
    }

    private suspend fun saveTournamentRankings(
        tournamentId: Long,
        localPlayers: List<PlayerEntity>,
        gameEntities: List<GameEntity>,
        withdrawnPlayerIds: Set<Long> = emptySet()
    ) {
        val playerPoints = mutableMapOf<Long, Double>()
        localPlayers.forEach { playerPoints[it.id] = 0.0 }

        gameEntities.forEach { game ->
            when (game.result) {
                GameResult.Win,
                GameResult.ForfeitWin -> {
                    playerPoints[game.player1Id] = (playerPoints[game.player1Id] ?: 0.0) + 1.0
                }
                GameResult.Loss,
                GameResult.ForfeitLoss -> {
                    playerPoints[game.player2Id] = (playerPoints[game.player2Id] ?: 0.0) + 1.0
                }
                GameResult.Remis,
                GameResult.ForfeitDraw -> {
                    playerPoints[game.player1Id] = (playerPoints[game.player1Id] ?: 0.0) + 0.5
                    playerPoints[game.player2Id] = (playerPoints[game.player2Id] ?: 0.0) + 0.5
                }
                GameResult.Open -> { /* 0.0 */ }
            }
        }

        val sorted = playerPoints.entries.sortedByDescending { it.value }
        var lastPoints: Double? = null
        var lastRank = 0
        var itemsProcessed = 0
        val updatedRefs = sorted.map { (playerId, points) ->
            itemsProcessed++
            val rank = if (lastPoints != null && points == lastPoints) lastRank else itemsProcessed
            lastPoints = points
            lastRank = rank
            TournamentPlayerCrossRef(
                tournamentId = tournamentId,
                playerId = playerId,
                points = points,
                rank = rank,
                hasLeft = withdrawnPlayerIds.contains(playerId)
            )
        }
        tournamentPlayerDao.upsertAll(updatedRefs)
    }

    override suspend fun getRecentTournamentModes(): List<String> {
        val api = monatsblitzApi
        if (!isStandaloneOffline() && api != null) {
            try {
                val remoteTournaments = api.getTournaments()
                if (remoteTournaments.isNotEmpty()) {
                    return remoteTournaments.filter { it.countsForRanking }.map { it.mode }
                }
            } catch (e: Exception) {
                Log.w(TAG, "getRecentTournamentModes: failed to fetch remote tournaments: ${e.message}")
            }
        }
        return try {
            val local = tournamentDao.observeTournaments().first()
            local.sortedByDescending { it.tournament.date }
                .filter { it.tournament.countsForRanking }
                .map { it.tournament.mode.name }
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun getUnsyncedGamesCount(tournamentId: Long): Int {
        val tournament = tournamentDao.getTournament(tournamentId) ?: return 0
        if (tournament.tournament.isLocalOnly) return 0
        return gameDao.getUnsyncedGamesCount(tournamentId, tournament.tournament.rounds)
    }

    private fun requireApi(): MonatsblitzApi =
        monatsblitzApi ?: throw IllegalStateException(ERROR_API_NOT_CONFIGURED)

    private fun requirePlayerDao(): PlayerDao =
        playerDao ?: throw IllegalStateException(ERROR_PLAYER_DAO_NOT_CONFIGURED)

    companion object {
        const val TAG = "TournamentRepository"
        private const val ERROR_API_NOT_CONFIGURED = "MonatsblitzApi ist nicht konfiguriert"
        private const val ERROR_PLAYER_DAO_NOT_CONFIGURED = "PlayerDao ist nicht konfiguriert"
    }

}
