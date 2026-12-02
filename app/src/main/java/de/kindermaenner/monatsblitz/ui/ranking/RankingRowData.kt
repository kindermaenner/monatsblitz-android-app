package de.kindermaenner.monatsblitz.ui.ranking

data class RankingRowData(
    val name: String,
    val points: Double,
    val rank: Int,
    val playerId: Long = 0L
)
