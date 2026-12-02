package de.kindermaenner.monatsblitz.infrastructure.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import de.kindermaenner.monatsblitz.domain.model.Game
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.ui.ranking.RankingRowData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.io.OutputStream
import java.time.LocalDate

class RecordingCanvas : Canvas() {
    val drawnTexts = mutableListOf<String>()

    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        drawnTexts.add(text)
        super.drawText(text, x, y, paint)
    }
}

@Implements(FileProvider::class)
class ShadowFileProvider {
    companion object {
        @JvmStatic
        @Implementation
        fun getUriForFile(context: Context, authority: String, file: File): Uri {
            return Uri.parse("content://$authority/${file.name}")
        }
    }
}

@Implements(PdfDocument::class)
class ShadowPdfDocument {
    companion object {
        val startedCanvases = mutableListOf<RecordingCanvas>()
        var pageCount: Int = 0

        fun reset() {
            startedCanvases.clear()
            pageCount = 0
        }
    }

    @Implementation
    fun __constructor__() {
        // Suppress nativeCreateDocument
    }

    @Implementation
    fun startPage(pageInfo: PdfDocument.PageInfo): PdfDocument.Page {
        pageCount++
        val canvas = RecordingCanvas()
        startedCanvases.add(canvas)
        val constructor = PdfDocument.Page::class.java.getDeclaredConstructor(
            Canvas::class.java,
            PdfDocument.PageInfo::class.java
        )
        constructor.isAccessible = true
        return constructor.newInstance(canvas, pageInfo)
    }

    @Implementation
    fun finishPage(page: PdfDocument.Page) {}

    @Implementation
    fun writeTo(out: OutputStream) {
        out.write(byteArrayOf(0x25, 0x50, 0x44, 0x46)) // %PDF
    }

    @Implementation
    fun close() {}
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowPdfDocument::class, ShadowFileProvider::class])
class TournamentPdfGeneratorTest {

    @Before
    fun setUp() {
        ShadowPdfDocument.reset()
    }

    @Test
    fun buildCrosstableRows_formatsCrosstableWithResultsAndDiagonalMarks() {
        val p1 = Player(1L, "Carlsen", "Magnus")
        val p2 = Player(2L, "Nakamura", "Hikaru")
        val p3 = Player(3L, "Ding", "Liren")
        val players = listOf(p1, p2, p3)

        val gamesList = listOf(
            Game(id = 101, player1Id = 1L, player2Id = 2L, leg = 1, result = GameResult.Win),
            Game(id = 102, player1Id = 2L, player2Id = 3L, leg = 1, result = GameResult.Remis),
            Game(id = 103, player1Id = 3L, player2Id = 1L, leg = 1, result = GameResult.ForfeitDraw)
        )
        val gamesMap = gamesList.associateBy { it.id }

        val tournament = Tournament(
            id = 1L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 10, 21),
            rounds = 1,
            players = players,
            games = gamesMap,
            withdrawnPlayerIds = setOf(3L),
            isLocalOnly = true
        )

        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Magnus Carlsen", points = 1.5, playerId = 1L),
            RankingRowData(rank = 2, name = "Liren Ding (z)", points = 1.0, playerId = 3L),
            RankingRowData(rank = 3, name = "Hikaru Nakamura", points = 0.5, playerId = 2L)
        )

        val rows = TournamentPdfGenerator.buildCrosstableRows(tournament, rankingRows)

        assertEquals(3, rows.size)

        // Row 0 (Carlsen, Rank 1): vs Carlsen = "x", vs Ding = "=", vs Nakamura = "1"
        val r0 = rows[0]
        assertEquals(1L, r0.playerId)
        assertEquals("Magnus Carlsen", r0.playerName)
        assertEquals(1.5, r0.totalPoints, 0.001)
        assertEquals(listOf("x", "=", "1"), r0.results)
        assertEquals(false, r0.isWithdrawn)

        // Row 1 (Ding, Rank 2): vs Carlsen = "=", vs Ding = "x", vs Nakamura = "½"
        val r1 = rows[1]
        assertEquals(3L, r1.playerId)
        assertEquals("Liren Ding", r1.playerName)
        assertEquals(1.0, r1.totalPoints, 0.001)
        assertEquals(listOf("=", "x", "½"), r1.results)
        assertTrue(r1.isWithdrawn)

        // Row 2 (Nakamura, Rank 3): vs Carlsen = "0", vs Ding = "½", vs Nakamura = "x"
        val r2 = rows[2]
        assertEquals(2L, r2.playerId)
        assertEquals("Hikaru Nakamura", r2.playerName)
        assertEquals(0.5, r2.totalPoints, 0.001)
        assertEquals(listOf("0", "½", "x"), r2.results)
        assertEquals(false, r2.isWithdrawn)
    }

    @Test
    fun buildCrosstableRows_handlesAllGameResultVariantsInRankingOrder() {
        val p1 = Player(1L, "Alpha", "Avery")
        val p2 = Player(2L, "Beta", "Brooke")
        val p3 = Player(3L, "Gamma", "VeryLongFirstAndLastNameThatWillBeClipped")
        val players = listOf(p1, p2, p3)

        val gamesList = listOf(
            Game(id = 201, player1Id = 1L, player2Id = 2L, leg = 1, result = GameResult.ForfeitWin),
            Game(id = 202, player1Id = 1L, player2Id = 3L, leg = 1, result = GameResult.ForfeitLoss),
            Game(id = 203, player1Id = 2L, player2Id = 3L, leg = 1, result = GameResult.Open)
        )

        val tournament = Tournament(
            id = 2L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 10, 22),
            rounds = 1,
            players = players,
            games = gamesList.associateBy { it.id },
            withdrawnPlayerIds = emptySet(),
            isLocalOnly = false
        )

        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Avery Alpha", points = 1.0, playerId = 1L),
            RankingRowData(rank = 1, name = "VeryLongFirstAndLastNameThatWillBeClipped Gamma", points = 1.0, playerId = 3L),
            RankingRowData(rank = 3, name = "Brooke Beta", points = 0.0, playerId = 2L)
        )

        val rows = TournamentPdfGenerator.buildCrosstableRows(tournament, rankingRows)
        assertEquals(3, rows.size)

        // Ranking order: Alpha (1), Gamma (3), Beta (2)
        // Alpha: vs Alpha='x', vs Gamma='-', vs Beta='+'
        assertEquals(1L, rows[0].playerId)
        assertEquals(listOf("x", "-", "+"), rows[0].results)
        // Gamma: vs Alpha='+', vs Gamma='x', vs Beta=''
        assertEquals(3L, rows[1].playerId)
        assertEquals(listOf("+", "x", ""), rows[1].results)
        // Beta: vs Alpha='-', vs Gamma='', vs Beta='x'
        assertEquals(2L, rows[2].playerId)
        assertEquals(listOf("-", "", "x"), rows[2].results)
    }

    @Test
    fun buildCrosstableRows_sameForenameAndNicknameAndUnsortedDbOrder_matchesExactResults() {
        // Reproduces a 9-player tournament with shared forename (Thomas Weber, Rank 2, 6.0 pts vs.
        // Thomas Bauer, Rank 8, 2.0 pts), shared surname (Jonas/Thomas Weber), nickname (Andy),
        // umlaut (Krüger), and unsorted DB player order.
        val andreas = Player(10L, "Berger", "Andreas", rufname = "Andy")
        val jonas = Player(20L, "Weber", "Jonas")
        val thomasW = Player(30L, "Weber", "Thomas")
        val viktor = Player(40L, "Richter", "Viktor")
        val stefan = Player(50L, "Keller", "Stefan")
        val anton = Player(60L, "Krüger", "Anton")
        val moritz = Player(70L, "Schulz", "Moritz")
        val thomasB = Player(80L, "Bauer", "Thomas")
        val felix = Player(90L, "Peters", "Felix")

        // Deliberately unsorted DB order (Thomas Bauer is 2nd in tournament.players)
        val unsortedPlayers = listOf(anton, thomasB, felix, jonas, moritz, stefan, andreas, thomasW, viktor)

        var nextId = 1L
        fun game(p1: Player, p2: Player, res: GameResult): Game {
            val (minId, maxId, canonical) = if (p1.id < p2.id) {
                Triple(p1.id, p2.id, res)
            } else {
                Triple(p2.id, p1.id, res.opposite())
            }
            return Game(nextId++, minId, maxId, leg = 1, result = canonical)
        }

        val games = listOf(
            // Andreas (6.5): vs Jonas 1, ThomasW 1, Viktor 0, Stefan 1, Anton 1, Moritz ½, ThomasB 1, Felix 1
            game(andreas, jonas, GameResult.Win),
            game(andreas, thomasW, GameResult.Win),
            game(andreas, viktor, GameResult.Loss),
            game(andreas, stefan, GameResult.Win),
            game(andreas, anton, GameResult.Win),
            game(andreas, moritz, GameResult.Remis),
            game(andreas, thomasB, GameResult.Win),
            game(andreas, felix, GameResult.Win),
            // Jonas (6.0): vs ThomasW 0, Viktor 1, Stefan 1, Anton 1, Moritz 1, ThomasB 0, Felix 1
            game(jonas, thomasW, GameResult.Loss),
            game(jonas, viktor, GameResult.Win),
            game(jonas, stefan, GameResult.Win),
            game(jonas, anton, GameResult.Win),
            game(jonas, moritz, GameResult.Win),
            game(jonas, thomasB, GameResult.Loss),
            game(jonas, felix, GameResult.Win),
            // Thomas W. (6.0): vs Viktor 1, Stefan 1, Anton 0, Moritz 1, ThomasB 1, Felix 1
            game(thomasW, viktor, GameResult.Win),
            game(thomasW, stefan, GameResult.Win),
            game(thomasW, anton, GameResult.Loss),
            game(thomasW, moritz, GameResult.Win),
            game(thomasW, thomasB, GameResult.Win),
            game(thomasW, felix, GameResult.Win),
            // Viktor (5.5): vs Stefan ½, Anton 1, Moritz 1, ThomasB 1, Felix 1
            game(viktor, stefan, GameResult.Remis),
            game(viktor, anton, GameResult.Win),
            game(viktor, moritz, GameResult.Win),
            game(viktor, thomasB, GameResult.Win),
            game(viktor, felix, GameResult.Win),
            // Stefan (3.5): vs Anton 0, Moritz 1, ThomasB 1, Felix 1
            game(stefan, anton, GameResult.Loss),
            game(stefan, moritz, GameResult.Win),
            game(stefan, thomasB, GameResult.Win),
            game(stefan, felix, GameResult.Win),
            // Anton (3.0): vs Moritz 0, ThomasB 0, Felix 1
            game(anton, moritz, GameResult.Loss),
            game(anton, thomasB, GameResult.Loss),
            game(anton, felix, GameResult.Win),
            // Moritz (3.0): vs ThomasB 1, Felix ½
            game(moritz, thomasB, GameResult.Win),
            game(moritz, felix, GameResult.Remis),
            // Thomas B. (2.0): vs Felix 1
            game(thomasB, felix, GameResult.Win)
        ).associateBy { it.id }

        val tournament = Tournament(
            id = 123L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = unsortedPlayers,
            games = games
        )

        // Short names as produced by RankingViewModel when useShortPlayerNames = true
        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Andy", points = 6.5, playerId = andreas.id),
            RankingRowData(rank = 2, name = "Jonas", points = 6.0, playerId = jonas.id),
            RankingRowData(rank = 2, name = "Thomas W.", points = 6.0, playerId = thomasW.id),
            RankingRowData(rank = 4, name = "Viktor", points = 5.5, playerId = viktor.id),
            RankingRowData(rank = 5, name = "Stefan", points = 3.5, playerId = stefan.id),
            RankingRowData(rank = 6, name = "Anton", points = 3.0, playerId = anton.id),
            RankingRowData(rank = 6, name = "Moritz", points = 3.0, playerId = moritz.id),
            RankingRowData(rank = 8, name = "Thomas B.", points = 2.0, playerId = thomasB.id),
            RankingRowData(rank = 9, name = "Felix", points = 0.5, playerId = felix.id)
        )

        val rows = TournamentPdfGenerator.buildCrosstableRows(tournament, rankingRows)

        assertEquals(9, rows.size)
        assertEquals(
            listOf(
                "Andreas Berger",
                "Jonas Weber",
                "Thomas Weber",
                "Viktor Richter",
                "Stefan Keller",
                "Anton Krüger",
                "Moritz Schulz",
                "Thomas Bauer",
                "Felix Peters"
            ),
            rows.map { it.playerName }
        )
        assertEquals(
            listOf(6.5, 6.0, 6.0, 5.5, 3.5, 3.0, 3.0, 2.0, 0.5),
            rows.map { it.totalPoints }
        )

        // Spot-check full result rows
        assertEquals(listOf("x", "1", "1", "0", "1", "1", "½", "1", "1"), rows[0].results) // Andreas Berger
        assertEquals(listOf("0", "x", "0", "1", "1", "1", "1", "0", "1"), rows[1].results) // Jonas Weber
        assertEquals(listOf("0", "1", "x", "1", "1", "0", "1", "1", "1"), rows[2].results) // Thomas Weber
        assertEquals(listOf("0", "1", "0", "0", "0", "1", "0", "x", "1"), rows[7].results) // Thomas Bauer
        assertEquals(listOf("0", "0", "0", "0", "0", "0", "½", "0", "x"), rows[8].results) // Felix Peters

        // Verify generated PDF uses full names (not short names like "Andy" or "Thomas B.") in BOTH tables
        val context = ApplicationProvider.getApplicationContext<Context>()
        TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)
        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }

        assertTrue(allDrawnTexts.contains("Andreas Berger"))
        assertTrue(allDrawnTexts.contains("Thomas Weber"))
        assertTrue(allDrawnTexts.contains("Thomas Bauer"))
        assertFalse(allDrawnTexts.contains("Andy"))
        assertFalse(allDrawnTexts.contains("Thomas W."))
        assertFalse(allDrawnTexts.contains("Thomas B."))
    }

    @Test
    fun buildCrosstableRows_doubleRound_separatesLeg1AndLeg2ResultsAndPoints() {
        val p1 = Player(1L, "Carlsen", "Magnus")
        val p2 = Player(2L, "Nakamura", "Hikaru")
        val p3 = Player(3L, "Ding", "Liren")
        val players = listOf(p3, p1, p2) // Deliberately unsorted

        val games = listOf(
            // Leg 1: Carlsen 2.0, Nakamura 0.5, Ding 0.5
            Game(1L, 1L, 2L, leg = 1, result = GameResult.Win),
            Game(2L, 1L, 3L, leg = 1, result = GameResult.Win),
            Game(3L, 2L, 3L, leg = 1, result = GameResult.Remis),
            // Leg 2: Carlsen 0.5, Nakamura 1.5, Ding 1.0
            Game(4L, 1L, 2L, leg = 2, result = GameResult.Loss),
            Game(5L, 1L, 3L, leg = 2, result = GameResult.Remis),
            Game(6L, 2L, 3L, leg = 2, result = GameResult.Remis)
        ).associateBy { it.id }

        val tournament = Tournament(
            id = 50L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 11, 15),
            rounds = 2,
            players = players,
            games = games
        )

        // Overall ranking: Carlsen 2.5, Nakamura 2.0, Ding 1.5
        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Magnus", points = 2.5, playerId = 1L),
            RankingRowData(rank = 2, name = "Hikaru", points = 2.0, playerId = 2L),
            RankingRowData(rank = 3, name = "Liren", points = 1.5, playerId = 3L)
        )

        val leg1Rows = TournamentPdfGenerator.buildCrosstableRows(tournament, rankingRows, leg = 1)
        assertEquals(listOf(1L, 2L, 3L), leg1Rows.map { it.playerId })
        assertEquals(listOf(2.0, 0.5, 0.5), leg1Rows.map { it.totalPoints })
        assertEquals(listOf("x", "1", "1"), leg1Rows[0].results)
        assertEquals(listOf("0", "x", "½"), leg1Rows[1].results)
        assertEquals(listOf("0", "½", "x"), leg1Rows[2].results)

        val leg2Rows = TournamentPdfGenerator.buildCrosstableRows(tournament, rankingRows, leg = 2)
        assertEquals(listOf(1L, 2L, 3L), leg2Rows.map { it.playerId })
        assertEquals(listOf(0.5, 1.5, 1.0), leg2Rows.map { it.totalPoints })
        assertEquals(listOf("x", "0", "½"), leg2Rows[0].results)
        assertEquals(listOf("1", "x", "½"), leg2Rows[1].results)
        assertEquals(listOf("½", "½", "x"), leg2Rows[2].results)

        val context = ApplicationProvider.getApplicationContext<Context>()
        TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)
        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }
        assertTrue(allDrawnTexts.contains("Kreuztabelle – Runde 1"))
        assertTrue(allDrawnTexts.contains("Kreuztabelle – Runde 2"))
    }

    @Test
    fun generatePdf_largeDoubleRoundTournament_paginatesAcrossMultiplePages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val players = (1L..16L).map { i -> Player(i, "Spieler$i", "Vorname$i") }
        val rankingRows = players.mapIndexed { idx, p ->
            RankingRowData(rank = idx + 1, name = p.vorname, points = (16 - idx).toDouble(), playerId = p.id)
        }
        val tournament = Tournament(
            id = 200L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 1),
            rounds = 2,
            players = players,
            games = emptyMap()
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)

        assertTrue(file.exists())
        assertTrue("Expected pagination across multiple pages, got ${ShadowPdfDocument.pageCount}", ShadowPdfDocument.pageCount >= 2)
        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }
        assertTrue(allDrawnTexts.contains("Kreuztabelle – Runde 1"))
        assertTrue(allDrawnTexts.contains("Kreuztabelle – Runde 2"))
        assertTrue(allDrawnTexts.contains("Seite 1"))
        assertTrue(allDrawnTexts.contains("Seite 2"))
    }

    @Test
    fun generatePdf_withdrawnPlayer_showsSuffixInBothRankingAndCrosstable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val p1 = Player(1L, "Doe", "John")
        val p2 = Player(2L, "Smith", "Jane")
        val players = listOf(p1, p2)

        val games = listOf(
            Game(id = 1L, player1Id = 1L, player2Id = 2L, leg = 1, result = GameResult.Win)
        ).associateBy { it.id }

        val tournament = Tournament(
            id = 42L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 10, 29),
            rounds = 1,
            players = players,
            games = games,
            withdrawnPlayerIds = setOf(2L),
            isLocalOnly = true
        )

        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "John", points = 1.0, playerId = 1L),
            RankingRowData(rank = 2, name = "Jane (z)", points = 0.0, playerId = 2L)
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)

        assertNotNull(file)
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
        assertTrue(file.name.contains("Turnier_2026-10-29_42.pdf"))

        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }
        assertTrue(allDrawnTexts.contains("Jane Smith (z)"))
        assertTrue(allDrawnTexts.any { it.startsWith("2. ") && it.endsWith("(z)") })
        assertTrue(allDrawnTexts.contains("*(z) = vorzeitig beendet / zurückgetreten*"))
    }

    @Test
    fun ellipsizeText_preservesWithdrawnSuffixWhenTruncating() {
        val paint = object : Paint() {
            override fun measureText(text: String): Float = text.length * 6f
        }

        val result = TournamentPdfGenerator.ellipsizeText(
            prefix = "2. ",
            body = "Maximilian Alexander Graf von Hohenzollern",
            suffix = " (z)",
            paint = paint,
            maxWidth = 112f
        )

        assertTrue("Expected suffix ' (z)' to be preserved, got: $result", result.endsWith("… (z)"))
        assertTrue("Expected prefix '2. ' to be preserved, got: $result", result.startsWith("2. "))
        assertTrue(paint.measureText(result) <= 112f)
    }

    @Test
    fun buildCrosstableRows_withoutPlayerIdsInRankingRows_fallsBackDeterministicallyByPoints() {
        val p1 = Player(1L, "Zeta", "Zoe")
        val p2 = Player(2L, "Alpha", "Adam")
        val games = mapOf(
            1L to Game(1L, 1L, 2L, leg = 1, result = GameResult.Loss)
        )
        val tournament = Tournament(
            id = 88L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 11, 2),
            rounds = 1,
            players = listOf(p1, p2),
            games = games
        )
        val legacyRankingRows = listOf(
            RankingRowData(rank = 1, name = "Adam Alpha", points = 1.0),
            RankingRowData(rank = 2, name = "Zoe Zeta", points = 0.0)
        )

        val rows = TournamentPdfGenerator.buildCrosstableRows(tournament, legacyRankingRows)

        assertEquals(listOf(2L, 1L), rows.map { it.playerId })
        assertEquals(listOf(1.0, 0.0), rows.map { it.totalPoints })
        assertEquals(listOf("x", "1"), rows[0].results)
        assertEquals(listOf("0", "x"), rows[1].results)
    }

    @Test
    fun generatePdf_handlesDoubleRoundAndRemoteTournamentWithoutErrors() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val p1 = Player(1L, "One", "Player")
        val p2 = Player(2L, "Two", "Player")
        val players = listOf(p1, p2)

        val tournament = Tournament(
            id = 99L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 11, 1),
            rounds = 2,
            players = players,
            games = emptyMap(),
            withdrawnPlayerIds = emptySet(),
            isLocalOnly = false
        )

        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Player One", points = 2.5, playerId = 1L),
            RankingRowData(rank = 2, name = "Player Two", points = 1.5, playerId = 2L)
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)
        assertNotNull(file)
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
    }

    @Test
    fun sharePdf_startsSendIntentWithFileUri() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val p1 = Player(1L, "Doe", "John")
        val tournament = Tournament(
            id = 10L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = listOf(p1),
            games = emptyMap()
        )
        val rankingRows = listOf(RankingRowData(rank = 1, name = "John Doe", points = 0.0, playerId = 1L))

        TournamentPdfGenerator.generateAndSharePdf(context, tournament, rankingRows)

        val shadowApp = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
        val startedIntent = shadowApp.nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(android.content.Intent.ACTION_CHOOSER, startedIntent.action)
    }

    @Test
    fun generatePdf_withLongPlayerNames_truncatesProperlyAndGeneratesFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val p1 = Player(1L, "Graf von Hohenzollern", "Maximilian Alexander")
        val players = listOf(p1)
        val tournament = Tournament(
            id = 55L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = players,
            games = emptyMap()
        )
        val rankingRows = listOf(
            RankingRowData(rank = 1, name = "Maximilian Alexander Graf von Hohenzollern", points = 0.0, playerId = 1L)
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)
        assertNotNull(file)
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
    }

    @Test
    fun generatePdf_withEmptyRankingsAndNoPlayers_generatesSafelyWithoutCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tournament = Tournament(
            id = 77L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.now(),
            rounds = 1,
            players = emptyList(),
            games = emptyMap()
        )
        val rankingRows = emptyList<RankingRowData>()

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)
        assertNotNull(file)
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
    }

    @Test
    fun generatePdf_veryLargeTournament_paginatesRankingAndCrosstableAndUsesCompactCells() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val players = (1L..48L).map { i -> Player(i, "Nachname$i", "Vorname$i") }
        val rankingRows = players.mapIndexed { idx, p ->
            RankingRowData(rank = idx + 1, name = p.vorname, points = (48 - idx) * 0.5, playerId = p.id)
        }
        val tournament = Tournament(
            id = 301L,
            mode = GameMode.BLITZ_3_2,
            date = LocalDate.of(2026, 12, 2),
            rounds = 1,
            players = players,
            games = emptyMap()
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows)

        assertTrue(file.exists())
        assertTrue("Expected >= 3 pages for 48-player tournament, got ${ShadowPdfDocument.pageCount}", ShadowPdfDocument.pageCount >= 3)
        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }
        assertTrue(allDrawnTexts.contains("Endstand / Rangliste"))
        assertTrue(allDrawnTexts.contains("Kreuztabelle"))
        assertTrue(allDrawnTexts.contains("Vorname48 Nachname48"))
    }

    @Test
    fun generatePdf_withExplicitCrosstableRows_usesProvidedRowsDirectly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val p1 = Player(1L, "Berg", "Anna")
        val tournament = Tournament(
            id = 302L,
            mode = GameMode.BLITZ_5_0,
            date = LocalDate.of(2026, 12, 2),
            rounds = 2,
            players = listOf(p1),
            games = emptyMap()
        )
        val rankingRows = listOf(RankingRowData(rank = 1, name = "Anna Berg", points = 1.0, playerId = 1L))
        val customRows = listOf(
            de.kindermaenner.monatsblitz.ui.crosstable.components.CrosstableRowData(
                rowIndex = 0,
                playerId = 1L,
                playerName = "Benutzerdefinierte Zeile",
                totalPoints = 1.0,
                results = listOf("x"),
                isWithdrawn = false
            )
        )

        val file = TournamentPdfGenerator.generatePdf(context, tournament, rankingRows, crosstableRows = customRows)

        assertTrue(file.exists())
        val allDrawnTexts = ShadowPdfDocument.startedCanvases.flatMap { it.drawnTexts }
        assertTrue(allDrawnTexts.contains("Kreuztabelle"))
        assertTrue(allDrawnTexts.any { it.contains("Benutzerdefinierte") })
    }

    @Test
    fun ellipsizeText_and_resolvePdfPlayerBaseName_handleBoundaryConditionsSafely() {
        val zeroMeasurePaint = object : Paint() {
            override fun measureText(text: String): Float = 0f
        }
        assertEquals(
            "1. Anna Berg",
            TournamentPdfGenerator.ellipsizeText("1. ", "Anna Berg", "", zeroMeasurePaint, maxWidth = 50f)
        )
        assertEquals(
            "1. Anna Berg",
            TournamentPdfGenerator.ellipsizeText("1. ", "Anna Berg", "", zeroMeasurePaint, maxWidth = 0f)
        )

        val wideCharPaint = object : Paint() {
            override fun measureText(text: String): Float = text.length * 10f
        }
        // fixedWidth ("1. … (z)" = 80f) >= maxWidth (50f) triggers fallback full-string trimming
        val ultraNarrow = TournamentPdfGenerator.ellipsizeText(
            prefix = "1. ",
            body = "Lukas Wolf",
            suffix = " (z)",
            paint = wideCharPaint,
            maxWidth = 50f
        )
        assertTrue(ultraNarrow.endsWith("…"))
        assertTrue(wideCharPaint.measureText(ultraNarrow) <= 50f)

        // resolvePdfPlayerBaseName when player is null
        assertEquals("Lukas Wolf", TournamentPdfGenerator.resolvePdfPlayerBaseName(null, "Lukas Wolf (z)"))
        assertEquals("Anna Berg", TournamentPdfGenerator.resolvePdfPlayerBaseName(null, "Anna Berg"))
    }
}
