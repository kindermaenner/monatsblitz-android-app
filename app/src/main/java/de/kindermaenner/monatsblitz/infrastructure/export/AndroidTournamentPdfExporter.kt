package de.kindermaenner.monatsblitz.infrastructure.export

import android.content.Context
import de.kindermaenner.monatsblitz.domain.export.TournamentPdfExporter
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.TournamentRankingItem
import de.kindermaenner.monatsblitz.ui.ranking.RankingRowData

class AndroidTournamentPdfExporter(
    private val context: Context
) : TournamentPdfExporter {

    override fun exportAndShare(tournament: Tournament, rankings: List<TournamentRankingItem>) {
        TournamentPdfGenerator.generateAndSharePdf(
            context = context,
            tournament = tournament,
            rankingRows = rankings.map {
                RankingRowData(
                    rank = it.rank,
                    name = it.name,
                    points = it.points,
                    playerId = it.playerId
                )
            }
        )
    }
}
