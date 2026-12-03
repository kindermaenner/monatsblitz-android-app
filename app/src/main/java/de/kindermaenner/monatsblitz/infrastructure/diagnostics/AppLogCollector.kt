package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import android.os.Process
import java.io.BufferedReader
import java.io.InputStreamReader

object AppLogCollector {

    private const val DEFAULT_MAX_LINES = 200

    private val headerKeyRegex = Regex(
        pattern = """(?i)\b(X-MB-Key|X-MB-Maintenance-Key|Authorization)\s*[:=]\s*([^\r\n,;}\]]+)"""
    )
    private val keyParamRegex = Regex(
        pattern = """(?i)\b(api[_-]?key|maintenance[_-]?api[_-]?key|token|password)\s*[:=]\s*([^\s&,;}\]]+)"""
    )
    private val bearerRegex = Regex(
        pattern = """(?i)\bBearer\s+[A-Za-z0-9\-._~+/]+=*"""
    )

    fun redactSensitiveData(rawText: String): String {
        if (rawText.isEmpty()) return rawText
        var sanitized = headerKeyRegex.replace(rawText) { match ->
            "${match.groupValues[1]}: [REDACTED]"
        }
        sanitized = keyParamRegex.replace(sanitized) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        sanitized = bearerRegex.replace(sanitized, "Bearer [REDACTED]")
        return sanitized
    }

    fun collectRecentLogs(maxLines: Int = DEFAULT_MAX_LINES): String {
        val pid = runCatching { Process.myPid() }.getOrDefault(-1)
        val command = if (pid > 0) {
            listOf("logcat", "-d", "-v", "time", "--pid=$pid")
        } else {
            listOf("logcat", "-d", "-v", "time", "-t", maxLines.toString())
        }

        val rawOutput = runCatching {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val lines = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                reader.readLines()
            }
            process.waitFor()
            lines.takeLast(maxLines).joinToString("\n")
        }.getOrDefault("")

        return redactSensitiveData(rawOutput).trim()
    }
}
