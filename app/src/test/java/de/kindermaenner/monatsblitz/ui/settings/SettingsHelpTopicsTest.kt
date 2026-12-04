package de.kindermaenner.monatsblitz.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsHelpTopicsTest {

    private val allTopics = listOf(
        SettingsHelpTopics.operatingMode,
        SettingsHelpTopics.autoAdoptOpenTournament,
        SettingsHelpTopics.syncIndicators,
        SettingsHelpTopics.modePreselection,
        SettingsHelpTopics.tournamentBackup
    )

    @Test
    fun allTopics_haveUniqueNonBlankIdsAndTitles() {
        val ids = allTopics.map { it.id }
        assertEquals("Help topic IDs must be unique", allTopics.size, ids.toSet().size)

        allTopics.forEach { topic ->
            assertTrue("Topic id must not be blank", topic.id.isNotBlank())
            assertTrue("Topic title must not be blank for ${topic.id}", topic.title.isNotBlank())
            assertTrue("Topic ${topic.id} must have at least one section", topic.sections.isNotEmpty())
        }
    }

    @Test
    fun allSections_containBodyOrBullets() {
        allTopics.forEach { topic ->
            topic.sections.forEach { section ->
                val hasBody = !section.body.isNullOrBlank()
                val hasBullets = section.bullets.isNotEmpty() && section.bullets.all { it.isNotBlank() }
                assertTrue(
                    "Each section in ${topic.id} must have non-blank body or bullets",
                    hasBody || hasBullets
                )
            }
        }
    }

    @Test
    fun allTopics_avoidTechnicalJargon() {
        val forbiddenTerms = listOf(
            "Dump",
            "Finalisier",
            "X-MB-Key",
            "WordPress-Backend",
            "Haltenetz"
        )

        allTopics.forEach { topic ->
            val combinedText = buildString {
                appendLine(topic.title)
                topic.sections.forEach { section ->
                    section.heading?.let { appendLine(it) }
                    section.body?.let { appendLine(it) }
                    section.bullets.forEach { appendLine(it) }
                }
            }

            forbiddenTerms.forEach { term ->
                assertFalse(
                    "Help topic '${topic.id}' should not contain technical term '$term'",
                    combinedText.contains(term, ignoreCase = true)
                )
            }
        }
    }
}
