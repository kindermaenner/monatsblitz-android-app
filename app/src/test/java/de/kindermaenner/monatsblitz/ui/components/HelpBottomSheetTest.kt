package de.kindermaenner.monatsblitz.ui.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HelpBottomSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun helpIconButton_displaysContentDescriptionAndInvokesOnClick() {
        var clicked = false

        composeTestRule.setContent {
            HelpIconButton(
                contentDescription = "Hilfe anzeigen",
                testTag = "test_help_icon",
                onClick = { clicked = true }
            )
        }

        composeTestRule.onNodeWithContentDescription("Hilfe anzeigen").assertExists()
        composeTestRule.onNodeWithTag("test_help_icon").performClick()

        assertTrue("Expected HelpIconButton onClick to be invoked", clicked)
    }

    @Test
    fun helpBottomSheet_rendersAllSectionPartsAndInvokesOnDismiss() {
        var dismissed = false
        val topic = HelpTopic(
            id = "sample",
            title = "Beispiel-Hilfe",
            sections = listOf(
                HelpSection(
                    heading = "Abschnitt 1",
                    body = "Kurze Erklärung für Turnierleiter.",
                    bullets = listOf("Erster Punkt", "Zweiter Punkt")
                )
            )
        )

        composeTestRule.setContent {
            HelpBottomSheet(
                topic = topic,
                onDismiss = { dismissed = true }
            )
        }

        composeTestRule.onNodeWithTag("help_bottom_sheet").assertExists()
        composeTestRule.onNodeWithText("Beispiel-Hilfe").assertExists()
        composeTestRule.onNodeWithText("Abschnitt 1").assertExists()
        composeTestRule.onNodeWithText("Kurze Erklärung für Turnierleiter.").assertExists()
        composeTestRule.onNodeWithText("Erster Punkt").assertExists()
        composeTestRule.onNodeWithText("Zweiter Punkt").assertExists()

        composeTestRule.onNodeWithTag("help_bottom_sheet_close_button")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        assertTrue("Expected HelpBottomSheet onDismiss to be invoked", dismissed)
    }

    @Test
    fun helpBottomSheet_rendersMinimalSectionWithoutHeadingOrBullets() {
        val topic = HelpTopic(
            id = "minimal",
            title = "Kurzhilfe",
            sections = listOf(
                HelpSection(body = "Nur ein kurzer Hinweistext.")
            )
        )

        composeTestRule.setContent {
            HelpBottomSheet(
                topic = topic,
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithText("Kurzhilfe").assertExists()
        composeTestRule.onNodeWithText("Nur ein kurzer Hinweistext.").assertExists()
        composeTestRule.onNodeWithText("Verstanden").assertExists()
    }
}
