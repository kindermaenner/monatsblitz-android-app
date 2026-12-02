package de.kindermaenner.monatsblitz.infrastructure.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.model.Tournament
import de.kindermaenner.monatsblitz.domain.usecase.CalculatePlayerPointsUseCase
import de.kindermaenner.monatsblitz.ui.crosstable.components.CrosstableRowData
import de.kindermaenner.monatsblitz.ui.ranking.RankingRowData
import java.io.File
import java.io.FileOutputStream
import java.time.format.DateTimeFormatter

object TournamentPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f
    private const val FOOTER_HEIGHT = 24f
    private const val CONTENT_BOTTOM = PAGE_HEIGHT - MARGIN - FOOTER_HEIGHT

    private val calculatePlayerPointsUseCase = CalculatePlayerPointsUseCase()

    fun generatePdf(
        context: Context,
        tournament: Tournament,
        rankingRows: List<RankingRowData>,
        crosstableRows: List<CrosstableRowData>? = null
    ): File {
        val document = PdfDocument()
        val paints = PdfPaints()
        val pageController = PdfPageController(document, paints)

        drawHeader(pageController, tournament, paints)
        drawRankingTable(pageController, tournament, rankingRows, paints)

        val drawnCrosstableRows = mutableListOf<CrosstableRowData>()
        if (crosstableRows != null) {
            drawCrosstable(pageController, crosstableRows, "Kreuztabelle", paints)
            drawnCrosstableRows.addAll(crosstableRows)
        } else {
            val totalRounds = tournament.rounds.coerceAtLeast(1)
            for (leg in 1..totalRounds) {
                val legRows = buildCrosstableRows(tournament, rankingRows, leg = leg)
                val title = if (totalRounds == 1) "Kreuztabelle" else "Kreuztabelle – Runde $leg"
                drawCrosstable(pageController, legRows, title, paints)
                drawnCrosstableRows.addAll(legRows)
            }
        }

        val hasWithdrawn = tournament.withdrawnPlayerIds.isNotEmpty() ||
            rankingRows.any { it.name.trimEnd().endsWith("(z)") } ||
            drawnCrosstableRows.any { it.isWithdrawn }
        drawWithdrawalFootnote(pageController, hasWithdrawn, paints)

        pageController.finishDocument()

        // Save to cache dir
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "Turnier_${tournament.date}_${tournament.id}.pdf")
        FileOutputStream(file).use { out ->
            document.writeTo(out)
        }
        document.close()
        return file
    }

    private class PdfPageController(
        private val document: PdfDocument,
        private val paints: PdfPaints
    ) {
        var pageNumber: Int = 1
            private set
        private var currentPage: PdfDocument.Page = startPage(pageNumber)
        var canvas: Canvas = currentPage.canvas
            private set
        var currentY: Float = MARGIN

        private fun startPage(number: Int): PdfDocument.Page {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create()
            return document.startPage(pageInfo)
        }

        fun ensureSpace(requiredHeight: Float) {
            if (currentY + requiredHeight > CONTENT_BOTTOM && currentY > MARGIN) {
                startNewPage()
            }
        }

        fun startNewPage() {
            drawPageFooter()
            document.finishPage(currentPage)
            pageNumber++
            currentPage = startPage(pageNumber)
            canvas = currentPage.canvas
            currentY = MARGIN
        }

        fun finishDocument() {
            drawPageFooter()
            document.finishPage(currentPage)
        }

        private fun drawPageFooter() {
            val footerY = PAGE_HEIGHT - MARGIN + 10f
            canvas.drawText("Erstellt mit Monatsblitz Android App", MARGIN, footerY, paints.footerPaint)
            canvas.drawText("Seite $pageNumber", PAGE_WIDTH - MARGIN, footerY, paints.footerRightPaint)
        }
    }

    private fun drawHeader(
        pageController: PdfPageController,
        tournament: Tournament,
        paints: PdfPaints
    ) {
        val canvas = pageController.canvas
        var currentY = pageController.currentY
        val title = if (tournament.isLocalOnly) "Schachturnier (Lokal)" else "Monatsblitz Turnier"
        canvas.drawText(title, MARGIN, currentY + 16f, paints.titlePaint)
        currentY += 24f

        val formattedDate = tournament.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        val roundsText = if (tournament.rounds == 2) "Doppelrunde" else "1 Runde"
        val subtitle = "Datum: $formattedDate   |   Modus: ${tournament.mode.displayName}   |   Format: $roundsText"
        canvas.drawText(subtitle, MARGIN, currentY + 10f, paints.subtitlePaint)
        currentY += 18f

        canvas.drawLine(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY, paints.linePaint)
        pageController.currentY = currentY + 14f
    }

    private fun drawRankingTable(
        pageController: PdfPageController,
        tournament: Tournament,
        rankingRows: List<RankingRowData>,
        paints: PdfPaints
    ) {
        val rankColW = 35f
        val pointsColW = 55f
        val nameColW = 200f
        val totalTableW = rankColW + nameColW + pointsColW
        val rankRowH = 16f
        val xPositions = listOf(
            MARGIN,
            MARGIN + rankColW,
            MARGIN + rankColW + nameColW,
            MARGIN + totalTableW
        )

        pageController.ensureSpace(16f + rankRowH * 2)
        pageController.canvas.drawText(
            "Endstand / Rangliste",
            MARGIN,
            pageController.currentY + 11f,
            paints.sectionHeaderPaint
        )
        pageController.currentY += 16f

        fun drawTableHeader(): Float {
            val canvas = pageController.canvas
            val tableTop = pageController.currentY
            canvas.drawLine(MARGIN, tableTop, MARGIN + totalTableW, tableTop, paints.linePaint)
            canvas.drawRect(MARGIN, tableTop, MARGIN + totalTableW, tableTop + rankRowH, paints.headerBgPaint)
            canvas.drawText("Pl.", MARGIN + 6f, tableTop + 11f, paints.textBoldPaint)
            canvas.drawText("Spieler", MARGIN + rankColW + 6f, tableTop + 11f, paints.textBoldPaint)
            canvas.drawText("Punkte", MARGIN + rankColW + nameColW + 6f, tableTop + 11f, paints.textBoldPaint)
            canvas.drawLine(MARGIN, tableTop + rankRowH, MARGIN + totalTableW, tableTop + rankRowH, paints.linePaint)
            pageController.currentY = tableTop + rankRowH
            return tableTop
        }

        fun drawVerticalBorders(tableTop: Float, tableBottom: Float) {
            val canvas = pageController.canvas
            for (x in xPositions) {
                canvas.drawLine(x, tableTop, x, tableBottom, paints.linePaint)
            }
        }

        val playerMap = tournament.players.associateBy { it.id }
        var segmentTop = drawTableHeader()

        rankingRows.forEachIndexed { index, row ->
            if (pageController.currentY + rankRowH > CONTENT_BOTTOM) {
                drawVerticalBorders(segmentTop, pageController.currentY)
                pageController.startNewPage()
                segmentTop = drawTableHeader()
            }

            val canvas = pageController.canvas
            val y = pageController.currentY
            if (index % 2 == 1) {
                canvas.drawRect(MARGIN, y, MARGIN + totalTableW, y + rankRowH, paints.altRowPaint)
            }
            canvas.drawText("${row.rank}.", MARGIN + 6f, y + 11f, paints.textPaint)

            val player = playerMap[row.playerId]
            val isWithdrawn = (row.playerId != 0L && tournament.withdrawnPlayerIds.contains(row.playerId)) ||
                row.name.trimEnd().endsWith("(z)")
            val baseName = resolvePdfPlayerBaseName(player, row.name)
            val displayName = ellipsizeText(
                body = baseName,
                suffix = if (isWithdrawn) " (z)" else "",
                paint = paints.textPaint,
                maxWidth = nameColW - 12f
            )
            canvas.drawText(displayName, MARGIN + rankColW + 6f, y + 11f, paints.textPaint)

            val pointsStr = formatPoints(row.points)
            canvas.drawText(pointsStr, MARGIN + rankColW + nameColW + 6f, y + 11f, paints.textBoldPaint)
            canvas.drawLine(MARGIN, y + rankRowH, MARGIN + totalTableW, y + rankRowH, paints.linePaint)
            pageController.currentY = y + rankRowH
        }

        drawVerticalBorders(segmentTop, pageController.currentY)
        pageController.currentY += 18f
    }

    private fun drawCrosstable(
        pageController: PdfPageController,
        crosstableRows: List<CrosstableRowData>,
        title: String,
        paints: PdfPaints
    ) {
        if (crosstableRows.isEmpty()) {
            return
        }

        val ctNameColW = 120f
        val ctPtsColW = 40f
        val availableW = (PAGE_WIDTH - 2 * MARGIN) - ctNameColW - ctPtsColW
        val numPlayers = crosstableRows.size
        val cellW = (availableW / numPlayers).coerceAtMost(32f)
        val totalCtW = ctNameColW + (cellW * numPlayers) + ctPtsColW
        val ctRowH = 15f

        val cellPaint = if (cellW < 16f) paints.compactCellTextPaint else paints.cellTextPaint
        val cellBoldPaint = if (cellW < 16f) paints.compactCellTextBoldPaint else paints.cellTextBoldPaint

        val fullTableHeight = 16f + ctRowH * (numPlayers + 1)
        val maxPageContentHeight = CONTENT_BOTTOM - MARGIN
        if (fullTableHeight <= maxPageContentHeight) {
            pageController.ensureSpace(fullTableHeight)
        } else {
            pageController.ensureSpace(16f + ctRowH * 2)
        }

        pageController.canvas.drawText(title, MARGIN, pageController.currentY + 11f, paints.sectionHeaderPaint)
        pageController.currentY += 16f

        fun drawTableHeader(): Float {
            val canvas = pageController.canvas
            val tableTop = pageController.currentY
            canvas.drawLine(MARGIN, tableTop, MARGIN + totalCtW, tableTop, paints.linePaint)
            canvas.drawRect(MARGIN, tableTop, MARGIN + totalCtW, tableTop + ctRowH, paints.headerBgPaint)
            canvas.drawText("Spieler", MARGIN + 4f, tableTop + 11f, paints.textBoldPaint)
            for (i in 1..numPlayers) {
                val cellCenterX = MARGIN + ctNameColW + (i - 0.5f) * cellW
                canvas.drawText("$i", cellCenterX, tableTop + 11f, cellBoldPaint)
            }
            canvas.drawText("Pkt.", MARGIN + ctNameColW + numPlayers * cellW + 6f, tableTop + 11f, paints.textBoldPaint)
            canvas.drawLine(MARGIN, tableTop + ctRowH, MARGIN + totalCtW, tableTop + ctRowH, paints.linePaint)
            pageController.currentY = tableTop + ctRowH
            return tableTop
        }

        fun drawVerticalBorders(tableTop: Float, tableBottom: Float) {
            val canvas = pageController.canvas
            canvas.drawLine(MARGIN, tableTop, MARGIN, tableBottom, paints.linePaint)
            canvas.drawLine(MARGIN + ctNameColW, tableTop, MARGIN + ctNameColW, tableBottom, paints.linePaint)
            for (i in 1..numPlayers) {
                val x = MARGIN + ctNameColW + i * cellW
                canvas.drawLine(x, tableTop, x, tableBottom, paints.linePaint)
            }
            canvas.drawLine(MARGIN + totalCtW, tableTop, MARGIN + totalCtW, tableBottom, paints.linePaint)
        }

        var segmentTop = drawTableHeader()

        crosstableRows.forEachIndexed { index, row ->
            if (pageController.currentY + ctRowH > CONTENT_BOTTOM) {
                drawVerticalBorders(segmentTop, pageController.currentY)
                pageController.startNewPage()
                segmentTop = drawTableHeader()
            }

            val canvas = pageController.canvas
            val y = pageController.currentY
            if (index % 2 == 1) {
                canvas.drawRect(MARGIN, y, MARGIN + totalCtW, y + ctRowH, paints.altRowPaint)
            }
            val clippedName = ellipsizeText(
                prefix = "${index + 1}. ",
                body = row.playerName,
                suffix = if (row.isWithdrawn) " (z)" else "",
                paint = paints.textPaint,
                maxWidth = ctNameColW - 8f
            )
            canvas.drawText(clippedName, MARGIN + 4f, y + 11f, paints.textPaint)

            row.results.forEachIndexed { colIndex, res ->
                val cellCenterX = MARGIN + ctNameColW + (colIndex + 0.5f) * cellW
                canvas.drawText(res, cellCenterX, y + 11f, cellPaint)
            }

            val ptsStr = formatPoints(row.totalPoints)
            canvas.drawText(ptsStr, MARGIN + ctNameColW + numPlayers * cellW + 6f, y + 11f, paints.textBoldPaint)
            canvas.drawLine(MARGIN, y + ctRowH, MARGIN + totalCtW, y + ctRowH, paints.linePaint)
            pageController.currentY = y + ctRowH
        }

        drawVerticalBorders(segmentTop, pageController.currentY)
        pageController.currentY += 18f
    }

    private fun drawWithdrawalFootnote(
        pageController: PdfPageController,
        hasWithdrawn: Boolean,
        paints: PdfPaints
    ) {
        if (!hasWithdrawn) return
        pageController.ensureSpace(18f)
        pageController.canvas.drawText(
            "*(z) = vorzeitig beendet / zurückgetreten*",
            MARGIN,
            pageController.currentY + 9f,
            paints.subtitlePaint
        )
        pageController.currentY += 18f
    }

    private class PdfPaints {
        val titlePaint = Paint().apply {
            color = Color.BLACK
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            isAntiAlias = true
        }
        val sectionHeaderPaint = Paint().apply {
            color = Color.BLACK
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val textPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            isAntiAlias = true
        }
        val textBoldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val cellTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val cellTextBoldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val compactCellTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 7f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val compactCellTextBoldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 7f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
            isAntiAlias = true
        }
        val headerBgPaint = Paint().apply {
            color = Color.rgb(235, 238, 242)
            style = Paint.Style.FILL
        }
        val altRowPaint = Paint().apply {
            color = Color.rgb(248, 249, 250)
            style = Paint.Style.FILL
        }
        val footerPaint = Paint().apply {
            color = Color.GRAY
            textSize = 8f
            isAntiAlias = true
        }
        val footerRightPaint = Paint().apply {
            color = Color.GRAY
            textSize = 8f
            textAlign = Paint.Align.RIGHT
            isAntiAlias = true
        }
    }

    fun generateAndSharePdf(
        context: Context,
        tournament: Tournament,
        rankingRows: List<RankingRowData>
    ) {
        val file = generatePdf(context, tournament, rankingRows)
        sharePdf(context, file)
    }

    internal fun buildCrosstableRows(
        tournament: Tournament,
        rankingRows: List<RankingRowData>,
        leg: Int = 1
    ): List<CrosstableRowData> {
        val playerMap = tournament.players.associateBy { it.id }
        val rankingByPlayerId = rankingRows
            .filter { it.playerId != 0L }
            .associateBy { it.playerId }
        val orderedPlayerIds = resolveOrderedPlayerIds(tournament, rankingRows)

        return orderedPlayerIds.mapIndexed { index, playerId ->
            val player = playerMap[playerId]
            val (results, legPoints) = buildPlayerResultsAndPoints(
                tournament = tournament,
                playerId = playerId,
                orderedPlayerIds = orderedPlayerIds,
                leg = leg
            )
            val totalPoints = rankingByPlayerId[playerId]
                ?.points
                ?.takeIf { tournament.rounds <= 1 }
                ?: legPoints

            CrosstableRowData(
                rowIndex = index,
                playerId = playerId,
                playerName = player?.fullName ?: "",
                totalPoints = totalPoints,
                results = results,
                isWithdrawn = tournament.withdrawnPlayerIds.contains(playerId)
            )
        }
    }

    private fun buildPlayerResultsAndPoints(
        tournament: Tournament,
        playerId: Long,
        orderedPlayerIds: List<Long>,
        leg: Int
    ): Pair<List<String>, Double> {
        var legPoints = 0.0
        val results = orderedPlayerIds.map { colPlayerId ->
            if (colPlayerId == playerId) {
                "x"
            } else {
                val result = tournament.findGame(playerId, colPlayerId, leg)?.result
                legPoints += result?.points ?: 0.0
                formatGameResultSymbol(result)
            }
        }
        return results to legPoints
    }

    private fun formatGameResultSymbol(result: GameResult?): String = when (result) {
        GameResult.Win -> "1"
        GameResult.Loss -> "0"
        GameResult.Remis -> "½"
        GameResult.ForfeitWin -> "+"
        GameResult.ForfeitLoss -> "-"
        GameResult.ForfeitDraw -> "="
        GameResult.Open, null -> ""
    }

    internal fun resolveOrderedPlayerIds(
        tournament: Tournament,
        rankingRows: List<RankingRowData>
    ): List<Long> {
        val tournamentPlayerIds = tournament.playerIds.toSet()
        val playerMap = tournament.players.associateBy { it.id }

        val fromRanking = rankingRows
            .map { it.playerId }
            .filter { it != 0L && it in tournamentPlayerIds }
            .distinct()

        val remaining = tournament.playerIds
            .filter { it !in fromRanking }
            .sortedWith(
                compareByDescending<Long> { calculatePlayerPointsUseCase(tournament, it) }
                    .thenBy { playerMap[it]?.fullName?.lowercase() ?: "" }
                    .thenBy { it }
            )

        return fromRanking + remaining
    }

    internal fun resolvePdfPlayerBaseName(
        player: Player?,
        fallbackName: String
    ): String {
        val fullName = player?.fullName?.trim()
        if (!fullName.isNullOrBlank()) {
            return fullName
        }
        return fallbackName.trimEnd().removeSuffix("(z)").trimEnd()
    }

    internal fun ellipsizeText(
        prefix: String = "",
        body: String,
        suffix: String = "",
        paint: Paint,
        maxWidth: Float
    ): String {
        val fullText = "$prefix$body$suffix"
        if (maxWidth <= 0f) return fullText
        val fullWidth = paint.measureText(fullText)
        if (fullWidth <= 0f || fullWidth <= maxWidth) {
            return fullText
        }

        val ellipsis = "…"
        val fixedWidth = paint.measureText("$prefix$ellipsis$suffix")
        if (fixedWidth >= maxWidth) {
            var end = fullText.length
            while (end > 1 && paint.measureText(fullText.substring(0, end).trimEnd() + ellipsis) > maxWidth) {
                end--
            }
            return fullText.substring(0, end).trimEnd() + ellipsis
        }

        var end = body.length
        while (end > 0) {
            val candidate = "$prefix${body.substring(0, end).trimEnd()}$ellipsis$suffix"
            if (paint.measureText(candidate) <= maxWidth) {
                return candidate
            }
            end--
        }
        return "$prefix$ellipsis$suffix"
    }

    private fun formatPoints(points: Double): String {
        return if (points % 1.0 == 0.0) "${points.toInt()}" else "$points"
    }

    fun sharePdf(context: Context, pdfFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Turnierergebnisse")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Turnierergebnisse teilen oder drucken").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
