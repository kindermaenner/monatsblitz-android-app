package de.kindermaenner.monatsblitz.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import de.kindermaenner.monatsblitz.domain.model.Player
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerDialogsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun editPlayerDialog_nullPlayer_rendersNothing() {
        composeTestRule.setContent {
            EditPlayerDialog(
                player = null,
                vorname = "",
                name = "",
                rufname = "",
                isSubmitting = false,
                error = null,
                onVornameChanged = {},
                onNameChanged = {},
                onRufnameChanged = {},
                onConfirm = {},
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithText("Spieler bearbeiten").assertDoesNotExist()
    }

    @Test
    fun editPlayerDialog_localPlayer_handlesInputsAndConfirm() {
        val localPlayer = Player(id = 1L, name = "Muster", vorname = "Max", isLocal = true)
        var changedVorname by mutableStateOf("Max")
        var changedName by mutableStateOf("Muster")
        var changedRufname by mutableStateOf("Maxi")
        var confirmed = false
        var dismissed = false

        composeTestRule.setContent {
            EditPlayerDialog(
                player = localPlayer,
                vorname = changedVorname,
                name = changedName,
                rufname = changedRufname,
                isSubmitting = false,
                error = null,
                onVornameChanged = { changedVorname = it },
                onNameChanged = { changedName = it },
                onRufnameChanged = { changedRufname = it },
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        }

        composeTestRule.onNodeWithText("Nur lokaler Spieler").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_player_vorname_input").performTextInput("X")
        composeTestRule.onNodeWithTag("edit_player_name_input").performTextInput("Y")
        composeTestRule.onNodeWithTag("edit_player_rufname_input").performTextInput("Z")
        composeTestRule.onNodeWithTag("confirm_edit_player_button").assertIsEnabled().performClick()
        composeTestRule.onNodeWithTag("cancel_edit_player_button").performClick()

        assertTrue(changedVorname.contains("X"))
        assertTrue(changedName.contains("Y"))
        assertTrue(changedRufname.contains("Z"))
        assertTrue(confirmed)
        assertTrue(dismissed)
    }

    @Test
    fun editPlayerDialog_onlinePlayerWithErrorAndSubmittingState() {
        val onlinePlayer = Player(id = 2L, name = "Berg", vorname = "Anna", isLocal = false, remoteId = 10L)

        composeTestRule.setContent {
            EditPlayerDialog(
                player = onlinePlayer,
                vorname = "Anna",
                name = "Berg",
                rufname = "",
                isSubmitting = true,
                error = "Name bereits vergeben",
                onVornameChanged = {},
                onNameChanged = {},
                onRufnameChanged = {},
                onConfirm = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithText("Änderungen werden mit dem Server synchronisiert").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_player_error_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_edit_player_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("cancel_edit_player_button").assertIsNotEnabled()
    }

    @Test
    fun deletePlayerDialog_nullPlayer_rendersNothing() {
        composeTestRule.setContent {
            DeletePlayerDialog(
                player = null,
                isDeleting = false,
                error = null,
                onConfirm = {},
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithText("Spieler löschen").assertDoesNotExist()
    }

    @Test
    fun deletePlayerDialog_localPlayer_confirmAndCancel() {
        val localPlayer = Player(id = 1L, name = "Muster", vorname = "Max", rufname = "Maxi", isLocal = true)
        var confirmed = false
        var dismissed = false

        composeTestRule.setContent {
            DeletePlayerDialog(
                player = localPlayer,
                isDeleting = false,
                error = null,
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        }

        composeTestRule.onNodeWithText("Soll der lokale Spieler 'Max Muster (Maxi)' wirklich gelöscht werden?")
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_delete_player_button").assertIsEnabled().performClick()
        composeTestRule.onNodeWithTag("cancel_delete_player_button").performClick()

        assertTrue(confirmed)
        assertTrue(dismissed)
    }

    @Test
    fun deletePlayerDialog_onlinePlayer_showsServerWarningErrorAndDeletingState() {
        val onlinePlayer = Player(id = 2L, name = "Berg", vorname = "Anna", isLocal = false, remoteId = 10L)

        composeTestRule.setContent {
            DeletePlayerDialog(
                player = onlinePlayer,
                isDeleting = true,
                error = "Spieler wird noch referenziert",
                onConfirm = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithTag("delete_player_error_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_delete_player_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("cancel_delete_player_button").assertIsNotEnabled()
    }
}
