package de.kindermaenner.monatsblitz.ui.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import de.kindermaenner.monatsblitz.BuildConfig
import de.kindermaenner.monatsblitz.R
import de.kindermaenner.monatsblitz.domain.diagnostics.CrashReportEntry
import de.kindermaenner.monatsblitz.domain.diagnostics.DiagnosticsProvider
import java.io.File

object ErrorReportSender {

    private const val TAG = "ErrorReportSender"
    private const val ERROR_REPORTS_CACHE_DIR = "error_reports"
    private const val DIAGNOSTICS_FILE_NAME = "monatsblitz-diagnose.txt"

    @Volatile
    var diagnosticsProvider: DiagnosticsProvider? = null

    fun getCrashReportCount(): Int = diagnosticsProvider?.getCrashReportCount() ?: 0

    fun clearCrashReports(): Int = diagnosticsProvider?.clearCrashReports() ?: 0

    fun getDeveloperEmail(context: Context): String =
        context.getString(R.string.error_report_email)

    fun buildReportBody(
        actionTitle: String,
        errorMessage: String? = null,
        serverUrl: String? = null,
        crashReportCount: Int = 0,
        hasDiagnosticsAttachment: Boolean = false
    ): String {
        return buildString {
            appendLine("=== Monatsblitz Fehlerbericht ===")
            appendLine("Aktion: $actionTitle")
            if (!errorMessage.isNullOrBlank()) {
                appendLine("Fehler: $errorMessage")
            }
            if (!serverUrl.isNullOrBlank()) {
                appendLine("Server-Adresse: $serverUrl")
            }
            appendLine()
            appendLine("=== System-Informationen ===")
            appendLine("App-Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android-Version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendDiagnosticsSection(crashReportCount, hasDiagnosticsAttachment)
            appendLine()
            appendLine("=== Eigene Anmerkungen ===")
            appendLine("(Was hast du getan, als der Fehler aufgetreten ist?)")
            appendLine()
        }
    }

    private fun StringBuilder.appendDiagnosticsSection(
        crashReportCount: Int,
        hasDiagnosticsAttachment: Boolean
    ) {
        if (crashReportCount <= 0 && !hasDiagnosticsAttachment) return
        appendLine()
        appendLine("=== Diagnosedaten ===")
        if (crashReportCount > 0) {
            appendLine("Gespeicherte Absturzberichte: $crashReportCount")
        }
        if (hasDiagnosticsAttachment) {
            val details = if (crashReportCount > 0) "Absturzberichte & App-Log" else "App-Log"
            appendLine("Anhang: $DIAGNOSTICS_FILE_NAME ($details)")
        }
    }

    fun buildDiagnosticsContent(
        crashReports: List<CrashReportEntry>,
        recentLogs: String
    ): String {
        val trimmedLogs = recentLogs.trim()
        if (crashReports.isEmpty() && trimmedLogs.isEmpty()) return ""

        return buildString {
            if (crashReports.isNotEmpty()) {
                appendLine("=== Gespeicherte Absturzberichte (${crashReports.size}) ===")
                appendLine()
                crashReports.forEachIndexed { index, report ->
                    appendLine("--- Absturz ${index + 1}/${crashReports.size} (${report.fileName}) ---")
                    appendLine(report.content.trimEnd())
                    appendLine()
                }
            }
            if (trimmedLogs.isNotEmpty()) {
                appendLine("=== App-Log-Auszug (bereinigt) ===")
                appendLine(trimmedLogs)
                appendLine()
            }
        }
    }

    internal fun createDiagnosticsAttachmentUri(
        context: Context,
        diagnosticsContent: String
    ): Uri? {
        if (diagnosticsContent.isBlank()) return null
        return runCatching {
            val cacheDir = File(context.cacheDir, ERROR_REPORTS_CACHE_DIR)
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            } else {
                cacheDir.listFiles()?.forEach { oldFile ->
                    if (!oldFile.delete()) {
                        Log.w(TAG, "Could not delete old diagnostics file: ${oldFile.name}")
                    }
                }
            }
            val file = File(cacheDir, DIAGNOSTICS_FILE_NAME)
            file.writeText(diagnosticsContent, Charsets.UTF_8)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull()
    }

    internal fun buildEmailIntent(
        recipientEmail: String,
        subject: String,
        body: String,
        attachmentUri: Uri? = null
    ): Intent {
        if (attachmentUri != null) {
            val emailSelectorIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = "mailto:".toUri()
            }
            return Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                putExtra(Intent.EXTRA_STREAM, attachmentUri)
                clipData = ClipData.newRawUri("Monatsblitz Diagnosedaten", attachmentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                selector = emailSelectorIntent
            }
        }

        return Intent(Intent.ACTION_SENDTO).apply {
            data = "mailto:".toUri()
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
    }

    fun sendErrorReport(
        context: Context,
        actionTitle: String,
        errorMessage: String? = null,
        serverUrl: String? = null,
        includeDiagnostics: Boolean = true
    ) {
        val provider = diagnosticsProvider
        val crashReports = if (includeDiagnostics && provider != null) {
            provider.getCrashReports()
        } else {
            emptyList()
        }
        val recentLogs = if (includeDiagnostics && provider != null) {
            provider.collectRecentLogs()
        } else {
            ""
        }
        val diagnosticsContent = buildDiagnosticsContent(crashReports, recentLogs)
        val attachmentUri = createDiagnosticsAttachmentUri(context, diagnosticsContent)

        val body = buildReportBody(
            actionTitle = actionTitle,
            errorMessage = errorMessage,
            serverUrl = serverUrl,
            crashReportCount = crashReports.size,
            hasDiagnosticsAttachment = attachmentUri != null
        )
        val subject = "[Monatsblitz] Fehlerbericht: $actionTitle"
        val recipientEmail = getDeveloperEmail(context)
        val intent = buildEmailIntent(
            recipientEmail = recipientEmail,
            subject = subject,
            body = body,
            attachmentUri = attachmentUri
        )

        try {
            val chooser = Intent.createChooser(intent, "Fehlerbericht senden").apply {
                if (attachmentUri != null) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            val fallbackText = if (diagnosticsContent.isNotBlank()) {
                "$body\n$diagnosticsContent"
            } else {
                body
            }
            copyToClipboard(context, fallbackText)
            Toast.makeText(
                context,
                "Keine E-Mail-App gefunden. Bericht wurde in die Zwischenablage kopiert.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun copyToClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText("Monatsblitz Fehlerbericht", text)
        clipboard?.setPrimaryClip(clip)
        Toast.makeText(context, "In Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
    }
}
