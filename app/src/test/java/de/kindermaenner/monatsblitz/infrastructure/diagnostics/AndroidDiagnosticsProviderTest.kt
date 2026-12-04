package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidDiagnosticsProviderTest {

    @Test
    fun `getCrashReports and collectRecentLogs delegate to infrastructure stores`() {
        val context = mockk<Context>(relaxed = true)
        val provider = AndroidDiagnosticsProvider(context)

        mockkObject(CrashReportStore)
        mockkObject(AppLogCollector)
        try {
            every { CrashReportStore.getCrashReports(context) } returns listOf(
                CrashReport(fileName = "crash_1.txt", timestampMillis = 1234L, content = "boom")
            )
            every { AppLogCollector.collectRecentLogs() } returns "sample log"

            val reports = provider.getCrashReports()
            val logs = provider.collectRecentLogs()

            assertEquals(1, reports.size)
            assertEquals("crash_1.txt", reports[0].fileName)
            assertEquals(1234L, reports[0].timestampMillis)
            assertEquals("boom", reports[0].content)
            assertEquals("sample log", logs)
        } finally {
            unmockkObject(CrashReportStore)
            unmockkObject(AppLogCollector)
        }
    }
}
