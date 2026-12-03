package de.kindermaenner.monatsblitz.infrastructure.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReportStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveAndReadCrashReports_returnsAllReportsNewestFirst() {
        val dir = tempFolder.newFolder("crashes")

        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "main",
            throwable = IllegalStateException("Erster Fehler"),
            nowMillis = 1_700_000_001_000L
        )
        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "worker-1",
            throwable = NullPointerException("Zweiter Fehler"),
            nowMillis = 1_700_000_002_000L
        )

        val reports = CrashReportStore.getCrashReportsFromDir(dir)
        assertEquals(2, reports.size)
        assertEquals(2, CrashReportStore.getCrashReportCountInDir(dir))
        assertTrue(reports[0].content.contains("Zweiter Fehler"))
        assertTrue(reports[0].content.contains("Thread: worker-1"))
        assertTrue(reports[1].content.contains("Erster Fehler"))
        assertTrue(reports[1].content.contains("Thread: main"))
    }

    @Test
    fun saveCrash_prunesReportsExceedingMaxCount() {
        val dir = tempFolder.newFolder("crashes_prune_count")

        for (i in 1..5) {
            CrashReportStore.saveCrashToDir(
                dir = dir,
                threadName = "main",
                throwable = RuntimeException("Crash #$i"),
                nowMillis = 1_700_000_000_000L + i * 1_000L,
                maxReports = 3
            )
        }

        val reports = CrashReportStore.getCrashReportsFromDir(dir)
        assertEquals(3, reports.size)
        assertTrue(reports[0].content.contains("Crash #5"))
        assertTrue(reports[1].content.contains("Crash #4"))
        assertTrue(reports[2].content.contains("Crash #3"))
    }

    @Test
    fun pruneOldReports_removesExpiredReports() {
        val dir = tempFolder.newFolder("crashes_prune_age")
        val oldTimestamp = 1_700_000_000_000L
        val newTimestamp = oldTimestamp + 40L * 24 * 60 * 60 * 1000L // +40 days

        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "main",
            throwable = RuntimeException("Alter Crash"),
            nowMillis = oldTimestamp
        )
        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "main",
            throwable = RuntimeException("Neuer Crash"),
            nowMillis = newTimestamp
        )

        val reports = CrashReportStore.getCrashReportsFromDir(dir)
        assertEquals(1, reports.size)
        assertTrue(reports[0].content.contains("Neuer Crash"))
    }

    @Test
    fun clearCrashReports_deletesAllStoredReports() {
        val dir = tempFolder.newFolder("crashes_clear")

        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "main",
            throwable = RuntimeException("Crash A"),
            nowMillis = 1_700_000_001_000L
        )
        CrashReportStore.saveCrashToDir(
            dir = dir,
            threadName = "main",
            throwable = RuntimeException("Crash B"),
            nowMillis = 1_700_000_002_000L
        )

        val deleted = CrashReportStore.clearCrashReportsInDir(dir)
        assertEquals(2, deleted)
        assertEquals(0, CrashReportStore.getCrashReportCountInDir(dir))
        assertTrue(CrashReportStore.getCrashReportsFromDir(dir).isEmpty())
    }
}
