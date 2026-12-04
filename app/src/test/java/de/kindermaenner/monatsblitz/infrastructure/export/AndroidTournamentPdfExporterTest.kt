package de.kindermaenner.monatsblitz.infrastructure.export

import android.content.Context
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.model.TournamentRankingItem
import de.kindermaenner.monatsblitz.ui.ranking.RankingRowData
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Test
import java.time.LocalDate

class AndroidTournamentPdfExporterTest {

    @Test
    fun `exportAndShare delegates mapped ranking rows to TournamentPdfGenerator`() {
        val context = mockk<Context>(relaxed = true)
        val exporter = AndroidTournamentPdfExporter(context)
        val tournament = Tournament(
            id = 1L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 12, 3),
            rounds = 1,
            players = listOf(Player(1L, "Berg", "Anna"))
        )
        val rankings = listOf(
            TournamentRankingItem(playerId = 1L, name = "Anna Berg", points = 2.5, rank = 1)
        )

        mockkObject(TournamentPdfGenerator)
        try {
            every { TournamentPdfGenerator.generateAndSharePdf(any(), any(), any()) } returns Unit

            exporter.exportAndShare(tournament, rankings)

            verify(exactly = 1) {
                TournamentPdfGenerator.generateAndSharePdf(
                    context = context,
                    tournament = tournament,
                    rankingRows = listOf(
                        RankingRowData(rank = 1, name = "Anna Berg", points = 2.5, playerId = 1L)
                    )
                )
            }
        } finally {
            unmockkObject(TournamentPdfGenerator)
        }
    }
}
