package de.kindermaenner.monatsblitz.domain.diagnostics

data class CrashReportEntry(
    val fileName: String,
    val timestampMillis: Long,
    val content: String
)

interface DiagnosticsProvider {
    fun getCrashReports(): List<CrashReportEntry>
    fun getCrashReportCount(): Int = getCrashReports().size
    fun clearCrashReports(): Int = 0
    fun collectRecentLogs(): String
}
