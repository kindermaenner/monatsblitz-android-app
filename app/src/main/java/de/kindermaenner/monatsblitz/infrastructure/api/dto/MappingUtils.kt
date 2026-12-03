package de.kindermaenner.monatsblitz.infrastructure.api.dto

import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.NewPlayer
import de.kindermaenner.monatsblitz.domain.model.NewTournament
import de.kindermaenner.monatsblitz.infrastructure.persistence.room.entity.PlayerEntity
import java.util.Locale

fun String.toGameResult(): GameResult {
    val s = trim().replace(',', '.').replace(" ", "").lowercase(Locale.getDefault())
    return when (s) {
        "1:0" -> GameResult.Win
        "0:1" -> GameResult.Loss
        "0.5:0.5" -> GameResult.Remis
        "+:-" -> GameResult.ForfeitWin
        "-:+" -> GameResult.ForfeitLoss
        "=:=", "=" -> GameResult.ForfeitDraw
        else -> GameResult.Open
    }
}

fun GameResult.toResultString(): String = when (this) {
    GameResult.Win -> "1:0"
    GameResult.Loss -> "0:1"
    GameResult.Remis -> "0.5:0.5"
    GameResult.ForfeitWin -> "+:-"
    GameResult.ForfeitLoss -> "-:+"
    GameResult.ForfeitDraw -> "=:="
    GameResult.Open -> "offen"
}

fun NewPlayer.toDto(): NewPlayerDto = NewPlayerDto(
    forename = vorname,
    surname = name,
    rufname = rufname
)

fun NewTournament.toDto() : NewTournamentDto = NewTournamentDto(
    date = date.toString(),
    mode = mode.displayName,
    roundCount = rounds,
    label = label,
    countsForRanking = countsForRanking,
    confirmParallel = true
)

fun PlayerEntity.toNewPlayerDto() : NewPlayerDto =
    NewPlayerDto(
        forename = vorname,
        surname = name,
        rufname = rufname.takeIf { it.isNotBlank() }
    )

fun PlayerEntity.toUpdatePlayerDto() : UpdatePlayerDto =
    UpdatePlayerDto(
        forename = vorname,
        surname = name,
        rufname = rufname
    )

fun PlayerDto.toEntity() : PlayerEntity =
    PlayerEntity(
        remoteId = id,
        name = surname,
        vorname = forename,
        rufname = rufname ?: "",
        dirty = false,
        lastParticipated = lastParticipated
    )
