package de.kindermaenner.monatsblitz.domain.diagnostics

data class CrashReportEntry(
    val fileName: String,
    val timestampMillis: Long,
    val content: String
)

interface DiagnosticsProvider {
    fun getCrashReports(): List<CrashReportEntry>
    fun collectRecentLogs(): String
}
