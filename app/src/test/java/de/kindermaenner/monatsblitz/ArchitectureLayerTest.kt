package de.kindermaenner.monatsblitz

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Architectural guardrail enforcing the Clean Architecture layer boundaries documented in
 * docs/architecture/04-SolutionStrategy.md and docs/architecture/05-BuildingBlockView.md:
 * - domain must not depend on infrastructure, Android framework, or Retrofit
 * - ui must not depend on infrastructure
 */
class ArchitectureLayerTest {

    private val mainSourceRoot: File by lazy {
        val candidates = listOf(
            File("src/main/java/de/kindermaenner/monatsblitz"),
            File("app/src/main/java/de/kindermaenner/monatsblitz")
        )
        candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate main source directory from ${File(".").absolutePath}")
    }

    @Test
    fun `domain layer has no infrastructure, android, or retrofit imports`() {
        val domainDir = File(mainSourceRoot, "domain")
        assertTrue("Expected domain directory at ${domainDir.absolutePath}", domainDir.exists())

        val forbiddenPrefixes = listOf(
            "import de.kindermaenner.monatsblitz.infrastructure.",
            "import de.kindermaenner.monatsblitz.ui.",
            "import android.",
            "import androidx.",
            "import retrofit2."
        )

        val violations = findImportViolations(domainDir, forbiddenPrefixes)
        assertTrue(
            "Clean Architecture violation(s) in domain layer:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun `ui layer has no infrastructure imports`() {
        val uiDir = File(mainSourceRoot, "ui")
        assertTrue("Expected ui directory at ${uiDir.absolutePath}", uiDir.exists())

        val forbiddenPrefixes = listOf(
            "import de.kindermaenner.monatsblitz.infrastructure."
        )

        val violations = findImportViolations(uiDir, forbiddenPrefixes) +
            findFullyQualifiedViolations(uiDir, listOf("de.kindermaenner.monatsblitz.infrastructure."))
        assertTrue(
            "Clean Architecture violation(s) in ui layer:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    private fun findFullyQualifiedViolations(
        rootDir: File,
        forbiddenTokens: List<String>
    ): List<String> {
        val violations = mutableListOf<String>()
        rootDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val relativePath = file.relativeTo(mainSourceRoot).path.replace('\\', '/')
                file.readLines().forEachIndexed { index, rawLine ->
                    val line = rawLine.trim()
                    if (!line.startsWith("import ") && !line.startsWith("//") && !line.startsWith("*")) {
                        if (forbiddenTokens.any { token -> line.contains(token) }) {
                            violations.add("$relativePath:${index + 1} -> $line")
                        }
                    }
                }
            }
        return violations
    }

    private fun findImportViolations(
        rootDir: File,
        forbiddenPrefixes: List<String>
    ): List<String> {
        val violations = mutableListOf<String>()
        rootDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val relativePath = file.relativeTo(mainSourceRoot).path.replace('\\', '/')
                file.readLines().forEachIndexed { index, rawLine ->
                    val line = rawLine.trim()
                    if (forbiddenPrefixes.any { prefix -> line.startsWith(prefix) }) {
                        violations.add("$relativePath:${index + 1} -> $line")
                    }
                }
            }
        return violations
    }
}
