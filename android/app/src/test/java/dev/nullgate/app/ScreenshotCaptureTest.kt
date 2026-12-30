package dev.nullgate.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import dev.nullgate.app.data.AutoSyncInterval
import dev.nullgate.app.data.CustomRuleEntity
import dev.nullgate.app.data.NullgateBackupCodec
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.state.SyncProgressState
import dev.nullgate.app.state.SyncStage
import dev.nullgate.app.ui.NullgateDestination
import dev.nullgate.app.ui.NullgateRootScreen
import dev.nullgate.app.ui.theme.NullgateTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Headless Compose UI + high-resolution PNG screenshot test suite using Robolectric Native Graphics.
 * Renders all 8 Nullgate screens at realistic modern phone dimensions (412x915dp @ 420dpi ≈ 1080x2400px).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = android.app.Application::class
)
class ScreenshotCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun screenshotDir(): File {
        val envDir = System.getenv("NULLGATE_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
        if (envDir != null) {
            return File(envDir).apply { mkdirs() }
        }
        val candidates = listOf(
            File("../docs/screenshots"),
            File("../../docs/screenshots"),
            File("docs/screenshots")
        )
        val dir = candidates.firstOrNull { it.parentFile?.exists() == true }
            ?: File(System.getProperty("java.io.tmpdir"), "nullgate-screenshots")
        dir.mkdirs()
        return dir
    }

    private fun renderAndCapture(
        filename: String,
        initialState: NullgateUiState,
        destination: NullgateDestination = NullgateDestination.HOME,
        showSummary: Boolean = false,
        showApps: Boolean = false,
        assertionText: String
    ) {
        val vm = NullgateViewModel(
            initialState = initialState,
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = destination,
                    initialShowSummary = showSummary,
                    initialShowApps = showApps
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText(assertionText, substring = true).assertIsDisplayed()

        val decorView: View = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
        }

        val outFile = File(screenshotDir(), filename)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()

        assertTrue("Screenshot missing: ${outFile.absolutePath}", outFile.exists())
        assertTrue("Screenshot unexpectedly tiny: ${outFile.length()} bytes", outFile.length() > 15_000L)
    }

    @Test
    fun capture01_gateDark() {
        renderAndCapture(
            filename = "01-gate-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.HOME,
            assertionText = "Pause for 15 min"
        )
    }

    @Test
    fun capture02_gateLight() {
        renderAndCapture(
            filename = "02-gate-light.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.LIGHT,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.HOME,
            assertionText = "Of 16,310 lookups"
        )
    }

    @Test
    fun capture03_gatePausedTrustRecovery() {
        renderAndCapture(
            filename = "03-gate-paused-trust.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.PAUSED,
                pauseRemainingSec = 14 * 60 + 48,
                privateDnsConflict = true,
                privateDnsSpecifier = "dns.google",
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.HOME,
            assertionText = "Android Private DNS is active"
        )
    }

    @Test
    fun capture04_activityDark() {
        renderAndCapture(
            filename = "04-activity-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.ACTIVITY,
            assertionText = "ads.doubleclick.net"
        )
    }

    @Test
    fun capture05_rulesDark() {
        renderAndCapture(
            filename = "05-rules-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.LISTS,
            assertionText = "219,794 domains active"
        )
    }

    @Test
    fun capture06_insightsDark() {
        renderAndCapture(
            filename = "06-insights-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.HOME,
            showSummary = true,
            assertionText = "Blocked today"
        )
    }

    @Test
    fun capture07_settingsDark() {
        renderAndCapture(
            filename = "07-settings-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true,
                    bypassedPackages = setOf(
                        "org.thoughtcrime.securesms",
                        "com.google.android.apps.walletnfcrel"
                    )
                )
            ),
            destination = NullgateDestination.SETTINGS,
            assertionText = "2 apps bypassed"
        )
    }

    @Test
    fun capture08_appsDark() {
        renderAndCapture(
            filename = "08-apps-dark.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true,
                    bypassedPackages = setOf(
                        "org.thoughtcrime.securesms",
                        "com.google.android.apps.walletnfcrel"
                    )
                )
            ),
            destination = NullgateDestination.SETTINGS,
            showApps = true,
            assertionText = "Show system apps"
        )
    }

    @Test
    fun homeBatteryRestricted_keepsLiveStatsAndSummaryVisible() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                batteryRestricted = true,
                blockedQueries = 135L,
                totalQueries = 290L,
                cachedQueries = 0L,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.HOME
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Background battery limit", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Blocked today", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("View today's summary", substring = true).assertIsDisplayed()
    }

    @Test
    fun capture09_rulesSyncingDark() {
        val recentSyncMs = System.currentTimeMillis() - 18L * 60_000L
        val lists = listOf(
            SuggestedFilterCatalog.OISD_BIG.toEntity(enabled = true).copy(ruleCount = 220_418, lastSyncedMs = recentSyncMs),
            SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.toEntity(enabled = true).copy(ruleCount = 0, lastSyncedMs = 0L),
            SuggestedFilterCatalog.STEVEN_BLACK.toEntity(enabled = true).copy(ruleCount = 85_210, lastSyncedMs = recentSyncMs)
        )
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 220_418L,
                filterLists = lists,
                syncProgress = SyncProgressState(
                    isSyncing = true,
                    stage = SyncStage.DOWNLOADING,
                    statusText = "Downloading 2 lists",
                    detailText = "2.4 MB",
                    progress = 0.58f,
                    completedLists = 1,
                    totalLists = 3,
                    activeListId = SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id,
                    activeListIds = setOf(
                        SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id,
                        SuggestedFilterCatalog.STEVEN_BLACK.id
                    ),
                    activeListName = SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.name,
                    activeDownloadsCount = 2,
                    downloadedBytes = 2_516_582L,
                    pendingListIds = setOf(
                        SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id,
                        SuggestedFilterCatalog.STEVEN_BLACK.id
                    )
                ),
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.LISTS
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(360L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Downloading 2 lists").assertIsDisplayed()
        composeRule.onNodeWithText("2.4 MB").assertIsDisplayed()
        composeRule.onNodeWithText("220,418 domains").assertIsDisplayed()
        composeRule.onNodeWithText("18m ago").assertIsDisplayed()
        composeRule.onNodeWithText("Protection level").assertDoesNotExist()

        val decorView: View = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
        }
        val outFile = File(screenshotDir(), "09-rules-syncing-dark.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
        assertTrue("Screenshot missing: ${outFile.absolutePath}", outFile.exists())
        assertTrue("Screenshot unexpectedly tiny: ${outFile.length()} bytes", outFile.length() > 15_000L)
    }

    @Test
    fun capture10_rulesLight() {
        renderAndCapture(
            filename = "10-rules-light.png",
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 219_794L,
                config = NullgateConfig(
                    themeMode = ThemeMode.LIGHT,
                    firstRunBannerDismissed = true
                )
            ),
            destination = NullgateDestination.LISTS,
            assertionText = "219,794 domains active"
        )
    }

    @Test
    fun listsScreenSuggestedCatalog_filtersByCategoryAndAddsInOneTap() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 219_794L,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.LISTS
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Your lists").assertIsDisplayed()
        composeRule.onNodeWithText("Suggested lists").assertIsDisplayed()
        composeRule.onNodeWithText("Protection level").assertDoesNotExist()

        // Tap Security category chip and 1-tap Add HaGeZi Threat Intelligence
        composeRule.onNode(hasText("Security") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HaGeZi Threat Intelligence").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add HaGeZi Threat Intelligence").performClick()
        composeRule.waitForIdle()

        assertTrue(vm.uiState.value.filterLists.any { it.name == "HaGeZi Threat Intelligence" && it.enabled })
        // Must no longer duplicate in Suggested lists once added to Your lists
        composeRule.onNodeWithContentDescription("Add HaGeZi Threat Intelligence").assertDoesNotExist()
    }

    @Test
    fun homeSettingUpState_neverClaimsProtectedWithZeroRules() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 0L,
                customRules = emptyList(),
                syncProgress = SyncProgressState(
                    isSyncing = true,
                    stage = SyncStage.DOWNLOADING,
                    statusText = "Downloading OISD Big",
                    progress = 0.4f
                ),
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.HOME
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Setting up").assertIsDisplayed()
        composeRule.onNodeWithText("Downloading OISD Big").assertIsDisplayed()
        composeRule.onNodeWithText("Protected").assertDoesNotExist()
    }

    @Test
    fun activityScreen_clearConfirmationAndPausedLoggingEmptyState() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true,
                    activityLoggingEnabled = false
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.ACTIVITY
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Activity log is paused").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Clear activity log").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Clear activity log?").assertIsDisplayed()
        composeRule.onNode(hasText("Clear") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertTrue(vm.uiState.value.queries.isEmpty())
        composeRule.onNodeWithText("Resume logging").assertIsDisplayed()
        composeRule.onNodeWithText("Resume logging").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.config.activityLoggingEnabled)
    }

    @Test
    fun homeScreen_captivePortalShowsCalmSignInNotice() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                captivePortalDetected = true,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.HOME
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Wi-Fi sign-in required").assertIsDisplayed()
        composeRule.onNodeWithText("Pause now").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.gateStatus == GateStatus.PAUSED)
    }

    @Test
    fun rulesScreen_perListFailedDownloadShowsRetryAction() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 219_794L,
                syncProgress = SyncProgressState(
                    isSyncing = false,
                    failedListIds = setOf(SuggestedFilterCatalog.OISD_BIG.id),
                    lastError = "Couldn't download OISD Big"
                ),
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.LISTS
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Download failed").assertIsDisplayed()
        composeRule.onNodeWithText("Retry download").assertIsDisplayed()
    }

    @Test
    fun settingsAdvanced_listUpdatesScheduleAndWifiToggle() {
        val scheduledEvents = mutableListOf<Pair<AutoSyncInterval, Boolean>>()
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            onSyncScheduleChanged = { interval, wifiOnly ->
                scheduledEvents += interval to wifiOnly
            },
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.SETTINGS
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Advanced").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("List updates").assertIsDisplayed()
        composeRule.onNodeWithText("Update on Wi-Fi only").assertIsDisplayed()

        // Capture Settings -> Advanced screenshot showing List updates controls
        val decorView: View = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
        }
        val outFile = File(screenshotDir(), "11-settings-advanced-sync-dark.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
        assertTrue("Screenshot missing: ${outFile.absolutePath}", outFile.exists())

        composeRule.onNodeWithText("3 days").performClick()
        composeRule.onNodeWithText("Update on Wi-Fi only").performClick()
        composeRule.waitForIdle()

        assertTrue(vm.uiState.value.config.autoSyncInterval == AutoSyncInterval.THREE_DAYS)
        assertTrue(!vm.uiState.value.config.autoSyncWifiOnly)
        assertTrue(scheduledEvents.last() == (AutoSyncInterval.THREE_DAYS to false))
    }

    @Test
    fun settingsAdvanced_backupAndRestoreControlsAndScreenshot() {
        var exportFileTapped = false
        var importFileTapped = false
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.SETTINGS,
                    onExportBackupFile = { exportFileTapped = true },
                    onImportBackupFile = { importFileTapped = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Advanced").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        // Scroll cleanly to the Backup and diagnostics section at the bottom of Settings -> Advanced
        repeat(6) {
            composeRule.onNode(hasScrollAction()).performTouchInput {
                swipeUp(startY = bottom * 0.82f, endY = top + 60f)
            }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("Backup").assertIsDisplayed()
        composeRule.onNodeWithText("Diagnostics").assertIsDisplayed()
        composeRule.onNodeWithText("Includes settings, filter lists, and custom rules").assertIsDisplayed()
        composeRule.onNodeWithText("Save backup").assertIsDisplayed()
        composeRule.onNodeWithText("Restore file").assertIsDisplayed()
        composeRule.onNodeWithText("Copy JSON").assertIsDisplayed()
        composeRule.onNodeWithText("Paste JSON").assertIsDisplayed()

        val decorView: View = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
        }
        val outFile = File(screenshotDir(), "12-settings-backup-dark.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
        assertTrue("Screenshot missing: ${outFile.absolutePath}", outFile.exists())

        composeRule.onNodeWithText("Save backup").performClick()
        composeRule.onNodeWithText("Restore file").performClick()
        composeRule.onNodeWithText("Paste JSON").performClick()
        composeRule.waitForIdle()

        assertTrue(exportFileTapped)
        assertTrue(importFileTapped)
        composeRule.onNodeWithText("Apply backup").assertIsDisplayed()
    }

    @Test
    fun settingsAdvanced_pasteJsonIsHeightCappedAndKeepsApplyBackupVisible() {
        val largeBackupJson = NullgateBackupCodec.encodeFullBackup(
            config = NullgateConfig(
                upstreamPreset = UpstreamPreset.QUAD9_DOH,
                autoSyncInterval = AutoSyncInterval.THREE_DAYS,
                autoSyncWifiOnly = false,
                themeMode = ThemeMode.DARK,
                firstRunBannerDismissed = true
            ),
            filterLists = listOf(
                SuggestedFilterCatalog.OISD_BIG.toEntity(enabled = true),
                SuggestedFilterCatalog.STEVEN_BLACK.toEntity(enabled = true),
                SuggestedFilterCatalog.HAGEZI_ULTIMATE.toEntity(enabled = false)
            ),
            customRules = listOf(
                CustomRuleEntity(domain = "ads.example.com", action = "deny", wildcard = true, note = "Tracker"),
                CustomRuleEntity(domain = "telemetry.example.org", action = "deny", wildcard = true, note = "Telemetry"),
                CustomRuleEntity(domain = "metrics.example.net", action = "deny", wildcard = false, note = "Metrics"),
                CustomRuleEntity(domain = "auth.example.com", action = "allow", wildcard = false, note = "Keep sign-in working")
            ),
            exportedAtMs = 1_767_052_800_000L
        )
        assertTrue("Expected multi-kilobyte backup JSON, got ${largeBackupJson.length} chars", largeBackupJson.length > 1_800)

        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.SETTINGS
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Advanced").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        repeat(6) {
            composeRule.onNode(hasScrollAction()).performTouchInput {
                swipeUp(startY = bottom * 0.82f, endY = top + 60f)
            }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("Paste JSON").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Import backup JSON")
            .performTextReplacement(largeBackupJson)
        composeRule.waitForIdle()

        val density = composeRule.activity.resources.displayMetrics.density
        val fieldBounds = composeRule.onNodeWithContentDescription("Import backup JSON")
            .fetchSemanticsNode()
            .boundsInRoot
        val fieldHeightDp = fieldBounds.height / density
        assertTrue(
            "Expected Paste JSON field height to stay compact (<= 170dp), got ${fieldHeightDp}dp",
            fieldHeightDp in 60f..170f
        )

        composeRule.onNodeWithContentDescription("Import backup JSON").assertIsDisplayed()
        composeRule.onNodeWithText("Apply backup").assertIsDisplayed()

        val decorView: View = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
        }
        val outFile = File(screenshotDir(), "13-settings-backup-paste-dark.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bitmap.recycle()
        assertTrue("Screenshot missing: ${outFile.absolutePath}", outFile.exists())
        assertTrue("Screenshot unexpectedly tiny: ${outFile.length()} bytes", outFile.length() > 15_000L)

        composeRule.onNodeWithText("Apply backup").performClick()
        composeRule.waitForIdle()

        assertTrue(vm.uiState.value.config.upstreamPreset == UpstreamPreset.QUAD9_DOH)
        assertTrue(vm.uiState.value.config.autoSyncInterval == AutoSyncInterval.THREE_DAYS)
        assertTrue(!vm.uiState.value.config.autoSyncWifiOnly)
    }

    @Test
    fun activityEmptyState_hidesDeadSearchAndFilterControls() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.OFF,
                queries = emptyList(),
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.ACTIVITY
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("No activity yet").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Search domains").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Blur domains").assertDoesNotExist()
    }

    @Test
    fun rootScreen_preservesListsCategoryAndSettingsAdvancedAcrossTabSwitches() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.LISTS
                )
            }
        }

        composeRule.waitForIdle()
        // Select Security category on Lists
        composeRule.onNode(hasText("Security") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HaGeZi Threat Intelligence").assertIsDisplayed()

        // Switch to Settings, expand Advanced, then switch to Home and back to both tabs
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Advanced").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("List updates").assertIsDisplayed()

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("List updates").assertIsDisplayed()

        composeRule.onNodeWithText("Lists").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HaGeZi Threat Intelligence").assertIsDisplayed()
    }

    @Test
    fun activityFilteredEmpty_offersClearFiltersReset() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.ACTIVITY
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Search domains").performTextReplacement("zzzz-no-match")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No matching activity").assertIsDisplayed()
        composeRule.onNodeWithText("Clear filters").assertIsDisplayed()
        composeRule.onNodeWithText("Clear filters").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ads.doubleclick.net", substring = true).assertIsDisplayed()
    }

    @Test
    fun rulesScreen_tapEnabledListRevealsRemoveListAndCustomRuleUsesAddRule() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.ARMED,
                dbRules = 219_794L,
                config = NullgateConfig(
                    themeMode = ThemeMode.DARK,
                    firstRunBannerDismissed = true
                )
            ),
            autoStartClock = false
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = vm,
                    initialDestination = NullgateDestination.LISTS
                )
            }
        }

        composeRule.waitForIdle()
        // Enabled list row reveals Remove list on tap without needing to disable it first
        composeRule.onNodeWithText("OISD Big").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remove list").assertIsDisplayed()

        // Custom rules inline form uses segmented Block/Allow + Add rule
        composeRule.onNodeWithText("Custom rules").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add rule").assertIsDisplayed()
    }
}
