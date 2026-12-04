package de.kindermaenner.monatsblitz.ui.settings

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import de.kindermaenner.monatsblitz.domain.model.GameMode
import de.kindermaenner.monatsblitz.domain.repository.SettingsRepository
import de.kindermaenner.monatsblitz.domain.repository.BackendMaintenanceRepository
import de.kindermaenner.monatsblitz.domain.repository.ConnectionTestResult
import de.kindermaenner.monatsblitz.domain.repository.RecreatePostsResult
import de.kindermaenner.monatsblitz.domain.repository.ReopenTournamentResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val settingsRepository = mockk<SettingsRepository>(relaxed = true)
    private val backendMaintenanceRepository = mockk<BackendMaintenanceRepository>(relaxed = true)
    private val syncFlow = MutableStateFlow(true)
    private val serverUrlFlow = MutableStateFlow("https://sg-koenigslutter.de")
    private val apiKeyFlow = MutableStateFlow("test-key")
    private val offlineFlow = MutableStateFlow(false)
    private val maintenanceKeyFlow = MutableStateFlow("")

    @Before
    fun setup() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        try {
            com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(context)
        } catch (_: Exception) {}

        every { settingsRepository.showDetailedSyncIndicators } returns syncFlow
        every { settingsRepository.serverUrl } returns serverUrlFlow
        every { settingsRepository.apiKey } returns apiKeyFlow
        every { settingsRepository.standaloneOfflineMode } returns offlineFlow
        every { settingsRepository.maintenanceApiKey } returns maintenanceKeyFlow
    }

    @Test
    fun settingsScreen_displaysTitleAndSetting() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        var backClicked = false

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { backClicked = true }
            )
        }

        composeTestRule.onNodeWithText("Einstellungen").assertExists()
        composeTestRule.onNodeWithText("Übertragungsstatus in der Tabelle anzeigen").assertExists()
        composeTestRule.onNodeWithText("Zeigt kleine farbige Punkte an Ergebnissen und neuen Spielern, ob sie bereits übertragen wurden.").assertExists()

        composeTestRule.onNodeWithContentDescription("Zurück").performClick()
        assertTrue("Back button should trigger onBack", backClicked)
    }

    @Test
    fun settingsScreen_clickRow_togglesSetting() {
        coEvery { settingsRepository.setShowDetailedSyncIndicators(false) } returns Unit

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithText("Übertragungsstatus in der Tabelle anzeigen")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify(timeout = 3000) { settingsRepository.setShowDetailedSyncIndicators(false) }
    }

    @Test
    fun settingsScreen_displaysOnboardingBannerWhenNotConfigured() {
        serverUrlFlow.value = ""
        apiKeyFlow.value = ""

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithText("Einstellungen").assertExists()
        composeTestRule.onNodeWithText("Willkommen beim Monatsblitz!").assertExists()
        composeTestRule.onNodeWithTag("save_settings_button").assertExists()
    }

    @Test
    fun settingsScreen_buttonsDisabledWhenFieldsAreBlank_enabledWhenFilled() {
        serverUrlFlow.value = ""
        apiKeyFlow.value = ""

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithTag("test_connection_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("save_settings_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("server_url_input").performTextInput("https://sg-koenigslutter.de")
        composeTestRule.onNodeWithTag("api_key_input").performTextInput("geheimes-token")

        composeTestRule.onNodeWithTag("test_connection_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("save_settings_button").assertIsEnabled()
    }

    @Test
    fun settingsScreen_showsSuccessBannerOnSuccessfulConnectionTest() {
        coEvery { backendMaintenanceRepository.testConnection(any(), any()) } returns
            ConnectionTestResult.Success(playerCount = 8)

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        viewModel.onServerUrlChanged("https://sg-koenigslutter.de")
        viewModel.onApiKeyChanged("test-key")

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithTag("test_connection_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Verbindung erfolgreich! 8 Spieler gefunden.")
            .performScrollTo()
            .assertExists()
    }

    @Test
    fun settingsScreen_showsErrorBannerOnFailedConnectionTest() {
        coEvery { backendMaintenanceRepository.testConnection(any(), any()) } returns
            ConnectionTestResult.Error("API-Schlüssel ungültig (401).")

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        viewModel.onServerUrlChanged("https://sg-koenigslutter.de")
        viewModel.onApiKeyChanged("test-key")

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithTag("test_connection_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("API-Schlüssel ungültig (401).")
            .performScrollTo()
            .assertExists()
    }

    @Test
    fun settingsScreen_displaysQrScanButton() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithTag("scan_qr_button").assertExists()
        composeTestRule.onNodeWithText("QR-Code scannen").assertExists()
    }

    @Test
    fun settingsScreen_apiKeyVisibilityCanBeToggled() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("Schlüssel anzeigen")
            .performClick()
        composeTestRule.onNodeWithContentDescription("Schlüssel verbergen")
            .assertExists()

        composeTestRule.onNodeWithContentDescription("Schlüssel verbergen")
            .performClick()
        composeTestRule.onNodeWithContentDescription("Schlüssel anzeigen")
            .assertExists()
    }

    @Test
    fun settingsScreen_offlineMode_hidesServerSettingsAndShowsContinueButton() {
        offlineFlow.value = true
        serverUrlFlow.value = ""
        apiKeyFlow.value = ""

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        var continueClicked = false

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { continueClicked = true }
            )
        }

        // Section 1: Betriebsmodus exists
        composeTestRule.onNodeWithText("Betriebsmodus").assertExists()
        composeTestRule.onNodeWithTag("standalone_offline_option").assertExists()

        // Section 2: Server & Sync are hidden
        composeTestRule.onNodeWithTag("server_url_input").assertDoesNotExist()
        composeTestRule.onNodeWithTag("api_key_input").assertDoesNotExist()
        composeTestRule.onNodeWithTag("scan_qr_button").assertDoesNotExist()
        composeTestRule.onNodeWithText("Offene Server-Turniere automatisch fortsetzen").assertDoesNotExist()
        composeTestRule.onNodeWithText("Übertragungsstatus in der Tabelle anzeigen").assertDoesNotExist()

        // Section 3: Darstellung and Section 4: Turnier-Vorauswahl remain visible
        composeTestRule.onNodeWithText("Darstellung").performScrollTo().assertExists()
        composeTestRule.onNodeWithText("Turnier-Vorauswahl").performScrollTo().assertExists()

        // Bottom continue button exists and works
        composeTestRule.onNodeWithTag("continue_to_setup_button")
            .assertExists()
            .performClick()

        assertTrue("Continue button should trigger onBack", continueClicked)
    }

    @Test
    fun settingsScreen_onlineMode_showsServerSettingsAndShowsContinueButton() {
        offlineFlow.value = false
        serverUrlFlow.value = "https://sg-koenigslutter.de"
        apiKeyFlow.value = "valid-key"

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {}
            )
        }

        composeTestRule.onNodeWithText("WordPress & Synchronisation").assertExists()
        composeTestRule.onNodeWithTag("server_url_input").assertExists()
        composeTestRule.onNodeWithTag("api_key_input").assertExists()
        composeTestRule.onNodeWithTag("scan_qr_button").assertExists()
        composeTestRule.onNodeWithTag("continue_to_setup_button").assertExists()
    }

    @Test
    fun settingsScreen_whenNotConfigured_backClickShowsWarningDialog() {
        offlineFlow.value = false
        serverUrlFlow.value = ""
        apiKeyFlow.value = ""

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        var backClicked = false

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { backClicked = true }
            )
        }

        // Click Back icon
        composeTestRule.onNodeWithContentDescription("Zurück").performClick()
        composeTestRule.waitForIdle()

        // Dialog should be displayed, backClicked should still be false
        composeTestRule.onNodeWithText("Betriebsmodus erforderlich").assertExists()
        org.junit.Assert.assertFalse("Back should not be called immediately", backClicked)

        // Click confirm fallback "Offline-Modus nutzen"
        composeTestRule.onNodeWithText("Offline-Modus nutzen").performClick()
        composeTestRule.waitForIdle()

        assertTrue("After choosing offline mode, onBack should be triggered", backClicked)
    }

    @Test
    fun settingsScreen_whenNotConfigured_dismissButtonClosesWarningDialogWithoutNavigating() {
        offlineFlow.value = false
        serverUrlFlow.value = ""
        apiKeyFlow.value = ""

        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        var backClicked = false

        composeTestRule.setContent {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { backClicked = true }
            )
        }

        // Click Back icon
        composeTestRule.onNodeWithContentDescription("Zurück").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Betriebsmodus erforderlich").assertExists()

        // Click dismiss button "Hier bleiben & einrichten"
        composeTestRule.onNodeWithText("Hier bleiben & einrichten").performClick()
        composeTestRule.waitForIdle()

        // Dialog should be gone and back should not have been called
        composeTestRule.onNodeWithText("Betriebsmodus erforderlich").assertDoesNotExist()
        org.junit.Assert.assertFalse("Back should not have been triggered", backClicked)
    }

    @Test
    fun settingsScreen_fixedModePreselection_rendersChipsAndHandlesSelection() {
        val modeTypeFlow = MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.ModePreselectionType.FIXED)
        val fixedModeFlow = MutableStateFlow("3+2")
        val modeRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.ModeRepository>(relaxed = true)

        every { settingsRepository.modePreselectionType } returns modeTypeFlow
        every { settingsRepository.fixedMode } returns fixedModeFlow
        coEvery { modeRepo.observeModes() } returns flowOf(listOf(GameMode.BLITZ_3_2, GameMode.BLITZ_5_0))

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository,
            modeRepository = modeRepo
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Fester Standard-Modus:")
            .performScrollTo()
            .assertExists()
        composeTestRule.onNodeWithText("5+0")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { settingsRepository.setFixedMode("5+0") }
    }

    @Test
    fun settingsScreen_rotationModePreselection_rendersCheckboxesAndToggles() {
        val modeTypeFlow = MutableStateFlow(de.kindermaenner.monatsblitz.domain.model.ModePreselectionType.ROTATION)
        val rotationModesFlow = MutableStateFlow(listOf("3+2"))
        val modeRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.ModeRepository>(relaxed = true)

        every { settingsRepository.modePreselectionType } returns modeTypeFlow
        every { settingsRepository.rotationModes } returns rotationModesFlow
        coEvery { modeRepo.observeModes() } returns flowOf(listOf(GameMode.BLITZ_3_2, GameMode.BLITZ_5_0))

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository,
            modeRepository = modeRepo
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Beteiligte Modi für die Rotation:")
            .performScrollTo()
            .assertExists()
        composeTestRule.onNodeWithText("3+2 (Nr. 1 in der Rotation)")
            .performScrollTo()
            .assertExists()
        composeTestRule.onNodeWithText("5+0")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { settingsRepository.setRotationModes(any()) }
    }

    @Test
    fun settingsScreen_adminSection_whenLocked_allowsEnteringKeyAndVerifying() {
        coEvery { backendMaintenanceRepository.verifyMaintenanceKey("test-admin-key") } returns true

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Admin-Funktionen (Wartung)")
            .performScrollTo()
            .assertExists()

        composeTestRule.onNodeWithTag("maintenance_key_input")
            .performScrollTo()
            .performTextInput("test-admin-key")

        composeTestRule.onNodeWithTag("verify_admin_key_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { backendMaintenanceRepository.verifyMaintenanceKey("test-admin-key") }
    }

    @Test
    fun settingsScreen_adminSection_whenActive_allowsReopeningTournamentAndRecreatingPostsAndLocking() {
        maintenanceKeyFlow.value = "active_admin_key"

        coEvery { backendMaintenanceRepository.reopenTournament("active_admin_key", 42L) } returns
            ReopenTournamentResult(success = true, message = "Turnier geöffnet")
        coEvery { backendMaintenanceRepository.recreatePosts("active_admin_key") } returns
            RecreatePostsResult(processed = 2, succeeded = 2, failed = 0)

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Admin-Modus aktiv")
            .performScrollTo()
            .assertExists()

        // Reopen tournament
        composeTestRule.onNodeWithTag("reopen_tournament_id_input")
            .performScrollTo()
            .performTextInput("42")

        composeTestRule.onNodeWithTag("reopen_tournament_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { backendMaintenanceRepository.reopenTournament("active_admin_key", 42L) }

        // Recreate posts
        composeTestRule.onNodeWithTag("recreate_posts_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { backendMaintenanceRepository.recreatePosts("active_admin_key") }

        // Lock button
        composeTestRule.onNodeWithTag("admin_lock_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { settingsRepository.setMaintenanceApiKey("") }
    }

    @Test
    fun settingsScreen_adminSection_feedbackBanner_displaysMessageAndDismisses() {
        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        // Trigger an admin error by verifying with blank input
        composeTestRule.onNodeWithTag("maintenance_key_input")
            .performScrollTo()
            .performTextInput("   ")

        // Call method directly on viewModel to show banner
        viewModel.onMaintenanceKeyChanged("   ")
        viewModel.verifyAndActivateAdminKey()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Bitte gib einen Wartungs-API-Key ein")
            .performScrollTo()
            .assertExists()

        composeTestRule.onNodeWithTag("dismiss_admin_feedback_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Bitte gib einen Wartungs-API-Key ein")
            .assertDoesNotExist()
    }

    @Test
    fun settingsScreen_helpAndFeedback_rendersButton() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Fehlerbericht / Feedback senden")
            .performScrollTo()
            .assertExists()
    }

    @Test
    fun settingsScreen_rendersDumpListSection_andAllowsSharing() {
        val dumpRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.TournamentDumpRepository>(relaxed = true)
        val dummyDump = de.kindermaenner.monatsblitz.domain.model.TournamentDumpFileInfo(
            fileName = "tournament_42_20261108.json",
            filePath = "/fake/path/tournament_42_20261108.json",
            tournamentId = 42L,
            timestamp = "20261108",
            sizeBytes = 2048L
        )
        coEvery { dumpRepo.getDumpFiles() } returns listOf(dummyDump)

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository,
            tournamentDumpRepository = dumpRepo
        )
        viewModel.loadDumps()

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Lokale Sicherungen (1)")
            .performScrollTo()
            .assertExists()

        composeTestRule.onNodeWithText("Turnier #42")
            .performScrollTo()
            .assertExists()

        composeTestRule.onNodeWithTag("share_dump_tournament_42_20261108.json")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun settingsScreen_toggleAutoCleanupDumps_triggersRepository() {
        val autoCleanupFlow = MutableStateFlow(true)
        every { settingsRepository.autoCleanupDumps } returns autoCleanupFlow

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository
        )

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_auto_cleanup_dumps_switch")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        coVerify { settingsRepository.setAutoCleanupDumps(false) }
    }

    @Test
    fun settingsScreen_shareDump_startsShareChooserIntentWhenFileExists() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tempFile = java.io.File(context.cacheDir, "tournament_42_share_test.json").apply {
            writeText("""{"tournamentId":42}""")
        }
        val dumpRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.TournamentDumpRepository>(relaxed = true)
        val dummyDump = de.kindermaenner.monatsblitz.domain.model.TournamentDumpFileInfo(
            fileName = tempFile.name,
            filePath = tempFile.absolutePath,
            tournamentId = 42L,
            timestamp = "20261108",
            sizeBytes = tempFile.length()
        )
        coEvery { dumpRepo.getDumpFiles() } returns listOf(dummyDump)
        coEvery { dumpRepo.getDumpFile(tempFile.name) } returns tempFile

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository,
            tournamentDumpRepository = dumpRepo
        )
        viewModel.loadDumps()

        io.mockk.mockkStatic(androidx.core.content.FileProvider::class)
        try {
            every {
                androidx.core.content.FileProvider.getUriForFile(any(), any(), tempFile)
            } returns android.net.Uri.parse("content://de.kindermaenner.monatsblitz.fileprovider/${tempFile.name}")

            composeTestRule.setContent {
                SettingsScreen(viewModel = viewModel, onBack = {})
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("share_dump_${tempFile.name}")
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()

            val shadowApp = org.robolectric.Shadows.shadowOf(context as android.app.Application)
            val startedIntent = shadowApp.nextStartedActivity
            org.junit.Assert.assertNotNull(startedIntent)
            org.junit.Assert.assertEquals(android.content.Intent.ACTION_CHOOSER, startedIntent.action)
        } finally {
            io.mockk.unmockkStatic(androidx.core.content.FileProvider::class)
            tempFile.delete()
        }
    }

    @Test
    fun settingsScreen_shareDump_handlesFileProviderExceptionGracefully() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tempFile = java.io.File(context.cacheDir, "tournament_43_error_test.json").apply {
            writeText("""{"tournamentId":43}""")
        }
        val dumpRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.TournamentDumpRepository>(relaxed = true)
        val dummyDump = de.kindermaenner.monatsblitz.domain.model.TournamentDumpFileInfo(
            fileName = tempFile.name,
            filePath = tempFile.absolutePath,
            tournamentId = 43L,
            timestamp = "20261108",
            sizeBytes = tempFile.length()
        )
        coEvery { dumpRepo.getDumpFiles() } returns listOf(dummyDump)
        coEvery { dumpRepo.getDumpFile(tempFile.name) } returns tempFile

        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            backendMaintenanceRepository = backendMaintenanceRepository,
            tournamentDumpRepository = dumpRepo
        )
        viewModel.loadDumps()

        io.mockk.mockkStatic(androidx.core.content.FileProvider::class)
        try {
            every {
                androidx.core.content.FileProvider.getUriForFile(any(), any(), tempFile)
            } throws IllegalArgumentException("Unconfigured root")

            composeTestRule.setContent {
                SettingsScreen(viewModel = viewModel, onBack = {})
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("share_dump_${tempFile.name}")
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()
            // Should catch exception cleanly without crashing
        } finally {
            io.mockk.unmockkStatic(androidx.core.content.FileProvider::class)
            tempFile.delete()
        }
    }

    @Test
    fun restoreConfirmDialog_invokesConfirmAndDismissCallbacks() {
        var confirmed = false
        var dismissed = false

        composeTestRule.setContent {
            RestoreConfirmDialog(
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        }

        composeTestRule.onNodeWithText("Backup wiederherstellen?").assertExists()
        composeTestRule.onNodeWithText("Wiederherstellen").performClick()
        assertTrue(confirmed)

        composeTestRule.onNodeWithText("Abbrechen").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun readBackupDumpFromUri_returnsContentOrNullOnBlankOrError() {
        val uri = android.net.Uri.parse("content://example/backup.json")
        val contentResolver = mockk<android.content.ContentResolver>()
        val context = mockk<android.content.Context>()
        every { context.contentResolver } returns contentResolver

        every { contentResolver.openInputStream(uri) } returns java.io.ByteArrayInputStream("""{"tournamentId":99}""".toByteArray())
        org.junit.Assert.assertEquals("""{"tournamentId":99}""", readBackupDumpFromUri(context, uri))

        every { contentResolver.openInputStream(uri) } returns java.io.ByteArrayInputStream("   ".toByteArray())
        org.junit.Assert.assertNull(readBackupDumpFromUri(context, uri))

        every { contentResolver.openInputStream(uri) } throws java.io.IOException("Permission denied")
        org.junit.Assert.assertNull(readBackupDumpFromUri(context, uri))
    }

    @Test
    fun handleQrScanRawValue_appliesValidConfigAndReportsErrorsOnInvalidOrNull() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
        var appliedConfig: de.kindermaenner.monatsblitz.domain.model.QrSetupConfig? = null

        handleQrScanRawValue(
            rawValue = """{"url":"https://verein.example.de","key":"abc-123","mode_type":"fixed","fixed_mode":"5+0"}""",
            onValidConfig = {
                appliedConfig = it
                viewModel.applyQrConfig(it)
            },
            onInvalidQr = { viewModel.onQrScanError(it) }
        )

        org.junit.Assert.assertNotNull(appliedConfig)
        org.junit.Assert.assertEquals("https://verein.example.de", viewModel.serverUrlInput.value)
        org.junit.Assert.assertEquals("abc-123", viewModel.apiKeyInput.value)

        handleQrScanRawValue(
            rawValue = "ungueltiger-qr-inhalt",
            onValidConfig = { org.junit.Assert.fail("Should not parse invalid QR") },
            onInvalidQr = { viewModel.onQrScanError(it) }
        )
        assertTrue(viewModel.testResult.value is ConnectionTestResult.Error)

        var nullErrorMsg: String? = null
        handleQrScanRawValue(
            rawValue = null,
            onValidConfig = { org.junit.Assert.fail("Should not parse null QR") },
            onInvalidQr = { nullErrorMsg = it }
        )
        org.junit.Assert.assertNotNull(nullErrorMsg)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h740dp")
    fun adminHeader_lockButton_rendersHorizontallyWithoutVerticalCharacterWrapping() {
        every { settingsRepository.maintenanceApiKey } returns kotlinx.coroutines.flow.flowOf("active-admin-key")
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }
        composeTestRule.waitForIdle()

        val lockButton = composeTestRule.onNodeWithTag("admin_lock_button")
        lockButton.performScrollTo()
        composeTestRule.waitForIdle()

        val bounds = lockButton.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected 'Sperren' button to render horizontally (width=${bounds.width} > height=${bounds.height})",
            bounds.width > bounds.height
        )
    }

    @Test
    fun settingsScreen_helpAndFeedback_showsCrashReportCountAndClearsReports() {
        val previousProvider = de.kindermaenner.monatsblitz.ui.util.ErrorReportSender.diagnosticsProvider
        var clearCalled = false
        de.kindermaenner.monatsblitz.ui.util.ErrorReportSender.diagnosticsProvider =
            object : de.kindermaenner.monatsblitz.domain.diagnostics.DiagnosticsProvider {
                override fun getCrashReports() = emptyList<de.kindermaenner.monatsblitz.domain.diagnostics.CrashReportEntry>()
                override fun getCrashReportCount() = 2
                override fun clearCrashReports(): Int {
                    clearCalled = true
                    return 2
                }
                override fun collectRecentLogs() = ""
            }
        try {
            val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)
            composeTestRule.setContent {
                SettingsScreen(viewModel = viewModel, onBack = {})
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("2 gespeicherte Absturzberichte werden automatisch angehängt.")
                .performScrollTo()
                .assertExists()

            composeTestRule.onNodeWithText("Gespeicherte Absturzberichte löschen")
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()

            assertTrue(clearCalled)
            composeTestRule.onNodeWithText("Gespeicherte Absturzberichte löschen").assertDoesNotExist()
        } finally {
            de.kindermaenner.monatsblitz.ui.util.ErrorReportSender.diagnosticsProvider = previousProvider
        }
    }

    @Test
    fun settingsScreen_displaysQrCodeHintUnderScanButton() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }

        composeTestRule.onNodeWithText(
            "Den QR-Code findest du im WordPress-Admin unter Einstellungen → Monatsblitz."
        ).performScrollTo().assertExists()
    }

    @Test
    fun settingsScreen_helpIcons_openAndDismissBottomSheets() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }

        val helpCases = listOf(
            "help_operating_mode" to "Einzelnes Turnier lokal austragen",
            "help_auto_adopt" to "Offene Server-Turniere fortsetzen",
            "help_sync_indicators" to "Punkte in der Kreuztabelle",
            "help_mode_preselection" to "Die Reihenfolge in der Rotation legst du einfach durch An- und Abhaken der gewünschten Modi fest.",
            "help_tournament_backup" to "Wofür ist „Teilen“ gedacht?"
        )

        helpCases.forEach { (tag, expectedText) ->
            composeTestRule.onNodeWithTag(tag)
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("help_bottom_sheet").assertExists()
            composeTestRule.onNodeWithText(expectedText).assertExists()

            composeTestRule.onNodeWithTag("help_bottom_sheet_close_button")
                .performScrollTo()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("help_bottom_sheet").assertDoesNotExist()
        }
    }

    @Test
    fun settingsScreen_clickingToggleHelpIcon_doesNotToggleSetting() {
        val viewModel = SettingsViewModel(settingsRepository, backendMaintenanceRepository)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel, onBack = {})
        }

        composeTestRule.onNodeWithTag("help_sync_indicators")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("help_bottom_sheet").assertExists()
        coVerify(exactly = 0) { settingsRepository.setShowDetailedSyncIndicators(any()) }
    }
}
