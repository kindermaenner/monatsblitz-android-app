package de.kindermaenner.monatsblitz.domain.export

import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.TournamentRankingItem

fun interface TournamentPdfExporter {
    fun exportAndShare(tournament: Tournament, rankings: List<TournamentRankingItem>)
}
