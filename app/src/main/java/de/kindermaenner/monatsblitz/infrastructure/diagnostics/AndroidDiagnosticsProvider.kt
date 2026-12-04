package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import android.content.Context
import de.kindermaenner.monatsblitz.domain.diagnostics.CrashReportEntry
import de.kindermaenner.monatsblitz.domain.diagnostics.DiagnosticsProvider

class AndroidDiagnosticsProvider(
    private val context: Context
) : DiagnosticsProvider {

    override fun getCrashReports(): List<CrashReportEntry> =
        CrashReportStore.getCrashReports(context).map {
            CrashReportEntry(
                fileName = it.fileName,
                timestampMillis = it.timestampMillis,
                content = it.content
            )
        }

    override fun getCrashReportCount(): Int =
        CrashReportStore.getCrashReportCount(context)

    override fun clearCrashReports(): Int =
        CrashReportStore.clearCrashReports(context)

    override fun collectRecentLogs(): String = AppLogCollector.collectRecentLogs()
}
