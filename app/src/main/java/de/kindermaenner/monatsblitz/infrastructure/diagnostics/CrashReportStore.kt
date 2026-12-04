package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import de.kindermaenner.monatsblitz.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CrashReport(
    val fileName: String,
    val timestampMillis: Long,
    val content: String
)

object CrashReportStore {

    private const val TAG = "CrashReportStore"
    private const val CRASH_DIR_NAME = "crash_reports"
    private const val FILE_PREFIX = "crash_"
    private const val FILE_SUFFIX = ".txt"
    const val DEFAULT_MAX_REPORTS = 10
    const val DEFAULT_MAX_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000 // 30 Tage

    private val fileTimestampFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.US)
            .withZone(ZoneId.systemDefault())

    private val displayTimestampFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.GERMANY)
            .withZone(ZoneId.systemDefault())

    @Volatile
    private var installed = false

    fun installUncaughtExceptionHandler(context: Context) {
        if (installed) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                saveCrash(appContext, thread.name, throwable)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
        installed = true
        runCatching {
            pruneOldReports(crashDir(appContext))
        }
    }

    fun crashDir(context: Context): File = File(context.filesDir, CRASH_DIR_NAME)

    fun saveCrash(
        context: Context,
        threadName: String,
        throwable: Throwable,
        nowMillis: Long = System.currentTimeMillis()
    ): File = saveCrashToDir(crashDir(context), threadName, throwable, nowMillis)

    internal fun saveCrashToDir(
        dir: File,
        threadName: String,
        throwable: Throwable,
        nowMillis: Long = System.currentTimeMillis(),
        maxReports: Int = DEFAULT_MAX_REPORTS,
        maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS
    ): File {
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val instant = Instant.ofEpochMilli(nowMillis)
        val fileName = "$FILE_PREFIX${fileTimestampFormatter.format(instant)}$FILE_SUFFIX"
        val file = File(dir, fileName)

        val stackTrace = StringWriter().use { sw ->
            PrintWriter(sw).use { pw ->
                throwable.printStackTrace(pw)
            }
            sw.toString()
        }

        val content = buildString {
            appendLine("=== Absturzbericht ===")
            appendLine("Zeitpunkt: ${displayTimestampFormatter.format(instant)}")
            appendLine("App-Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android-Version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: $threadName")
            appendLine()
            append(stackTrace.trimEnd())
            appendLine()
        }

        file.writeText(content, Charsets.UTF_8)
        if (!file.setLastModified(nowMillis)) {
            Log.w(TAG, "Could not update lastModified timestamp on ${file.name}")
        }
        pruneOldReports(dir, maxReports, maxAgeMillis, nowMillis)
        return file
    }

    fun getCrashReports(context: Context): List<CrashReport> =
        getCrashReportsFromDir(crashDir(context))

    internal fun getCrashReportsFromDir(dir: File): List<CrashReport> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { file ->
            file.isFile && file.name.startsWith(FILE_PREFIX) && file.name.endsWith(FILE_SUFFIX)
        }
            .orEmpty()
            .sortedByDescending { it.name }
            .mapNotNull { file ->
                runCatching {
                    CrashReport(
                        fileName = file.name,
                        timestampMillis = file.lastModified(),
                        content = file.readText(Charsets.UTF_8)
                    )
                }.getOrNull()
            }
    }

    fun getCrashReportCount(context: Context): Int =
        getCrashReportCountInDir(crashDir(context))

    internal fun getCrashReportCountInDir(dir: File): Int {
        if (!dir.exists() || !dir.isDirectory) return 0
        return dir.listFiles { file ->
            file.isFile && file.name.startsWith(FILE_PREFIX) && file.name.endsWith(FILE_SUFFIX)
        }?.size ?: 0
    }

    fun clearCrashReports(context: Context): Int =
        clearCrashReportsInDir(crashDir(context))

    internal fun clearCrashReportsInDir(dir: File): Int {
        if (!dir.exists() || !dir.isDirectory) return 0
        var deleted = 0
        dir.listFiles { file ->
            file.isFile && file.name.startsWith(FILE_PREFIX) && file.name.endsWith(FILE_SUFFIX)
        }.orEmpty().forEach { file ->
            if (file.delete()) deleted++
        }
        return deleted
    }

    internal fun pruneOldReports(
        dir: File,
        maxReports: Int = DEFAULT_MAX_REPORTS,
        maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles { file ->
            file.isFile && file.name.startsWith(FILE_PREFIX) && file.name.endsWith(FILE_SUFFIX)
        }.orEmpty().sortedByDescending { it.name }

        val cutoff = nowMillis - maxAgeMillis
        files.forEachIndexed { index, file ->
            val tooMany = index >= maxReports
            val tooOld = file.lastModified() in 1 until cutoff
            if (tooMany || tooOld) {
                if (!file.delete()) {
                    Log.w(TAG, "Could not delete old crash report: ${file.name}")
                }
            }
        }
    }
}
