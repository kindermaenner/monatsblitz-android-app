package de.kindermaenner.monatsblitz.ui.util

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.kindermaenner.monatsblitz.domain.diagnostics.CrashReportEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ErrorReportSenderTest {

    @Test
    fun getDeveloperEmail_readsFromStringResource() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("monatsblitz@kindermaenner.de", ErrorReportSender.getDeveloperEmail(context))
    }

    @Test
    fun buildReportBody_containsAllExpectedSections() {
        val body = ErrorReportSender.buildReportBody(
            actionTitle = "Turnier finalisieren",
            errorMessage = "Serverfehler 500",
            serverUrl = "https://example.com",
            crashReportCount = 2,
            hasDiagnosticsAttachment = true
        )

        assertTrue(body.contains("Aktion: Turnier finalisieren"))
        assertTrue(body.contains("Fehler: Serverfehler 500"))
        assertTrue(body.contains("Server-Adresse: https://example.com"))
        assertTrue(body.contains("=== Monatsblitz Fehlerbericht ==="))
        assertTrue(body.contains("=== System-Informationen ==="))
        assertTrue(body.contains("=== Diagnosedaten ==="))
        assertTrue(body.contains("Gespeicherte Absturzberichte: 2"))
        assertTrue(body.contains("monatsblitz-diagnose.txt"))
        assertTrue(body.contains("=== Eigene Anmerkungen ==="))
    }

    @Test
    fun buildReportBody_omitsErrorMessageWhenNullOrBlank() {
        val bodyNull = ErrorReportSender.buildReportBody(
            actionTitle = "Allgemeines Feedback / Fehlerbericht",
            errorMessage = null,
            serverUrl = "https://example.com"
        )
        assertFalse(bodyNull.contains("Fehler:"))

        val bodyBlank = ErrorReportSender.buildReportBody(
            actionTitle = "Allgemeines Feedback / Fehlerbericht",
            errorMessage = "   ",
            serverUrl = "https://example.com"
        )
        assertFalse(bodyBlank.contains("Fehler:"))
    }

    @Test
    fun buildReportBody_omitsServerUrlWhenNullOrBlank() {
        val bodyWithoutUrl = ErrorReportSender.buildReportBody(
            actionTitle = "Spieler laden",
            errorMessage = "Timeout",
            serverUrl = null
        )

        assertFalse(bodyWithoutUrl.contains("Server-Adresse:"))

        val bodyWithBlankUrl = ErrorReportSender.buildReportBody(
            actionTitle = "Spieler laden",
            errorMessage = "Timeout",
            serverUrl = "   "
        )

        assertFalse(bodyWithBlankUrl.contains("Server-Adresse:"))
    }

    @Test
    fun buildDiagnosticsContent_combinesCrashReportsAndLogs() {
        val reports = listOf(
            CrashReportEntry("crash_2.txt", 2000L, "NullPointerException"),
            CrashReportEntry("crash_1.txt", 1000L, "IllegalStateException")
        )
        val content = ErrorReportSender.buildDiagnosticsContent(
            crashReports = reports,
            recentLogs = "12-03 22:00:00.000 I/Sync: started"
        )

        assertTrue(content.contains("Gespeicherte Absturzberichte (2)"))
        assertTrue(content.contains("crash_2.txt"))
        assertTrue(content.contains("NullPointerException"))
        assertTrue(content.contains("crash_1.txt"))
        assertTrue(content.contains("IllegalStateException"))
        assertTrue(content.contains("App-Log-Auszug (bereinigt)"))
        assertTrue(content.contains("I/Sync: started"))
    }

    @Test
    fun buildEmailIntent_withoutAttachment_setsRecipientAndMailtoScheme() {
        val intent = ErrorReportSender.buildEmailIntent(
            recipientEmail = "monatsblitz@kindermaenner.de",
            subject = "Betreff",
            body = "Nachricht",
            attachmentUri = null
        )

        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto:".toUri(), intent.data)
        assertArrayEquals(
            arrayOf("monatsblitz@kindermaenner.de"),
            intent.getStringArrayExtra(Intent.EXTRA_EMAIL)
        )
        assertEquals("Betreff", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Nachricht", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun buildEmailIntent_withAttachment_usesSendWithMailtoSelectorAndReadGrant() {
        val uri = "content://de.kindermaenner.monatsblitz.fileprovider/error_reports/monatsblitz-diagnose.txt".toUri()
        val intent = ErrorReportSender.buildEmailIntent(
            recipientEmail = "monatsblitz@kindermaenner.de",
            subject = "Betreff",
            body = "Nachricht",
            attachmentUri = uri
        )

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertNotNull(intent.selector)
        assertEquals(Intent.ACTION_SENDTO, intent.selector?.action)
        assertEquals("mailto:".toUri(), intent.selector?.data)
        assertArrayEquals(
            arrayOf("monatsblitz@kindermaenner.de"),
            intent.getStringArrayExtra(Intent.EXTRA_EMAIL)
        )
        assertEquals("Betreff", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Nachricht", intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(uri, intent.getParcelableExtra(Intent.EXTRA_STREAM))
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertNotNull(intent.clipData)
    }

    @Test
    fun copyToClipboard_copiesTextSuccessfully() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ErrorReportSender.copyToClipboard(context, "Test Fehlerbericht")

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        assertNotNull(clip)
        assertEquals(1, clip?.itemCount)
        assertEquals("Test Fehlerbericht", clip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun sendErrorReport_copiesToClipboardWhenNoActivityAvailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // In Robolectric without email intent receiver, sendErrorReport catches and copies to clipboard
        ErrorReportSender.sendErrorReport(
            context = context,
            actionTitle = "Turnier starten",
            errorMessage = "Netzwerkfehler",
            serverUrl = "https://example.com",
            includeDiagnostics = false
        )

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        assertNotNull(clip)
        val text = clip?.getItemAt(0)?.text?.toString() ?: ""
        assertTrue(text.contains("Netzwerkfehler"))
    }

    @Test
    fun sendErrorReport_withDiagnosticsProvider_attachesDiagnosticsAndSupportsCountAndClear() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previousProvider = ErrorReportSender.diagnosticsProvider
        var cleared = false
        ErrorReportSender.diagnosticsProvider = object : de.kindermaenner.monatsblitz.domain.diagnostics.DiagnosticsProvider {
            override fun getCrashReports() = listOf(
                CrashReportEntry("crash_1.txt", 1000L, "BoomException")
            )
            override fun getCrashReportCount() = 1
            override fun clearCrashReports(): Int {
                cleared = true
                return 1
            }
            override fun collectRecentLogs() = "12-04 08:00:00 I/Test: ok"
        }
        try {
            assertEquals(1, ErrorReportSender.getCrashReportCount())
            ErrorReportSender.sendErrorReport(
                context = context,
                actionTitle = "Finalisieren",
                errorMessage = "HTTP 500",
                serverUrl = "https://example.com",
                includeDiagnostics = true
            )
            // Calling a second time exercises deleting the previous cached diagnostics file
            ErrorReportSender.sendErrorReport(
                context = context,
                actionTitle = "Finalisieren",
                errorMessage = "HTTP 500",
                serverUrl = "https://example.com",
                includeDiagnostics = true
            )
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            assertTrue(text.contains("BoomException"))
            assertTrue(text.contains("I/Test: ok"))
            assertEquals(1, ErrorReportSender.clearCrashReports())
            assertTrue(cleared)
        } finally {
            ErrorReportSender.diagnosticsProvider = previousProvider
        }
    }
}
