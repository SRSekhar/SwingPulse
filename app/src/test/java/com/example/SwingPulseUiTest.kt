package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.local.AppPreferences
import com.example.data.local.MarketCatalog
import com.example.data.model.MarketUniverse
import com.example.data.model.ScreenerFilter
import com.example.ui.screens.LockScreen
import com.example.ui.screens.PulseScreen
import com.example.ui.screens.RrgScreen
import com.example.ui.screens.ScreenerScreen
import com.example.ui.screens.SignalsScreen
import com.example.ui.theme.SwingPulseTheme
import com.example.ui.viewmodel.AiTextState
import com.example.ui.viewmodel.TelegramStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwingPulseUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `LockScreen setup mode creates and confirms 4-digit PIN`() {
        var createdPin = ""
        composeRule.setContent {
            SwingPulseTheme {
                LockScreen(
                    preferences = AppPreferences(pinHash = "", pinSalt = ""),
                    failedAttempts = 0,
                    lockoutRemainingSec = 0,
                    onSetupPin = { createdPin = it },
                    onVerifyPin = { false },
                    onBiometricSuccess = {}
                )
            }
        }
        composeRule.onNodeWithText("Create a 4-digit vault PIN").assertIsDisplayed()
        listOf("1", "2", "3", "4").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Confirm your 4-digit PIN").assertIsDisplayed()
        listOf("1", "2", "3", "4").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performClick()
        }
        composeRule.waitForIdle()
        assertEquals("1234", createdPin)
    }

    @Test
    fun `PulseScreen renders market health, refresh control, and AI brief button`() {
        var refreshed = false
        composeRule.setContent {
            SwingPulseTheme {
                PulseScreen(
                    market = MarketUniverse.NSE,
                    breadth = MarketCatalog.breadthSnapshot(MarketUniverse.NSE),
                    sectors = MarketCatalog.sectors(MarketUniverse.NSE),
                    leaders = MarketCatalog.stocksFor(MarketUniverse.NSE),
                    latestSignal = null,
                    unreadSignals = 0,
                    briefState = AiTextState.Idle,
                    onRefreshLive = { refreshed = true },
                    onSelectMarket = {},
                    onGenerateBrief = {},
                    onOpenStock = {},
                    onOpenSignalsTab = {},
                    onOpenRrgTab = {},
                    onLockNow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SwingPulse").assertIsDisplayed()
        composeRule.onNodeWithTag("refresh_live_market_button").performClick()
        composeRule.waitForIdle()
        assertTrue(refreshed)
        composeRule.onNodeWithTag("generate_pulse_brief_button").assertIsDisplayed()
    }

    @Test
    fun `ScreenerScreen supports convergence board, sector lens, and 35+ scanner categories`() {
        composeRule.setContent {
            SwingPulseTheme {
                ScreenerScreen(
                    market = MarketUniverse.NSE,
                    filter = ScreenerFilter(),
                    stocks = MarketCatalog.stocksFor(MarketUniverse.NSE),
                    watchlist = emptySet(),
                    aiScreenerStatus = AiTextState.Idle,
                    onSelectMarket = {},
                    onUpdateFilter = {},
                    onTogglePattern = {},
                    onResetFilters = {},
                    onRunAiScreener = {},
                    onToggleWatchlist = {},
                    onOpenStock = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("view_mode_convergence").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("view_mode_sector_lens").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_cat_candles").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bullish Engulfing").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `RrgScreen renders quadrant map and sector table`() {
        composeRule.setContent {
            SwingPulseTheme {
                RrgScreen(
                    market = MarketUniverse.NSE,
                    sectors = MarketCatalog.sectors(MarketUniverse.NSE),
                    rotationBriefState = AiTextState.Idle,
                    onSelectMarket = {},
                    onGenerateRotationBrief = {},
                    onDrillDownSector = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sector Rotation (RRG)").assertIsDisplayed()
        composeRule.onNodeWithTag("rrg_list").performScrollToNode(hasText("Defence & Aero"))
        composeRule.onNodeWithText("Defence & Aero").assertIsDisplayed()
    }

    @Test
    fun `SignalsScreen shows bot status and Paste and Audit action`() {
        composeRule.setContent {
            SwingPulseTheme {
                SignalsScreen(
                    preferences = AppPreferences(),
                    signals = emptyList(),
                    telegramStatus = TelegramStatus.Disconnected,
                    isAuditing = false,
                    auditError = null,
                    onSyncNow = {},
                    onToggleAutoPoll = {},
                    onSubmitManualSignal = { _, _ -> },
                    onMarkRead = {},
                    onMarkAllRead = {},
                    onDeleteSignal = {},
                    onLogToJournal = {},
                    onOpenSettings = {},
                    onDismissAuditError = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NSE Signals Desk").assertIsDisplayed()
        composeRule.onNodeWithTag("signals_workspace_nse").assertIsDisplayed()
        composeRule.onNodeWithTag("signals_workspace_telegram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Telegram Auditor").assertIsDisplayed()
        composeRule.onNodeWithTag("paste_signal_button").assertIsDisplayed()
    }

    @Test
    fun `ScreenerScreen opens MarketLens query builder and shows preset screens`() {
        var appliedFormula = ""
        composeRule.setContent {
            SwingPulseTheme {
                ScreenerScreen(
                    market = MarketUniverse.NSE,
                    filter = ScreenerFilter(),
                    stocks = MarketCatalog.stocksFor(MarketUniverse.NSE),
                    watchlist = emptySet(),
                    aiScreenerStatus = AiTextState.Idle,
                    onSelectMarket = {},
                    onUpdateFilter = { updater -> appliedFormula = updater(ScreenerFilter()).formulaQuery },
                    onTogglePattern = {},
                    onResetFilters = {},
                    onRunAiScreener = {},
                    onToggleWatchlist = {},
                    onOpenStock = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_cat_marketlens").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Growth at a Discount").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_csv_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_formula_builder_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("MarketLens Query Builder").assertIsDisplayed()
        composeRule.onNodeWithTag("formula_preset_1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("apply_formula_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("Expected formula containing 'PROMOTER >= 50', got '$appliedFormula'", appliedFormula.contains("PROMOTER >= 50"))
    }

    @Test
    fun `ToolsScreen Risk Calc shows active stock context, source label, and logs plan to journal`() {
        var loggedSymbol = ""
        composeRule.setContent {
            SwingPulseTheme {
                com.example.ui.screens.ToolsScreen(
                    initialSubTab = com.example.ui.screens.ToolsSubTab.CALC,
                    onSubTabChanged = {},
                    market = MarketUniverse.NSE,
                    preferences = AppPreferences(),
                    riskPrefill = com.example.ui.viewmodel.RiskCalcPrefill(),
                    compareLeftSymbol = "HAL",
                    compareRightSymbol = "BEL",
                    onSelectCompare = { _, _ -> },
                    selectedStrategy = MarketCatalog.strategyNames.first(),
                    lookbackYears = 3,
                    backtestResult = MarketCatalog.runBacktest(MarketCatalog.strategyNames.first(), 3),
                    onChangeBacktest = { _, _ -> },
                    journalTrades = emptyList(),
                    onAddTrade = { loggedSymbol = it.symbol },
                    onCloseTrade = { _, _ -> },
                    onDeleteTrade = {},
                    telegramStatus = TelegramStatus.Disconnected,
                    onSaveTelegram = { _, _, _, _ -> },
                    onSaveAlertRules = { _, _, _ -> },
                    onSaveRiskProfile = {},
                    onChangePin = {},
                    onToggleBiometric = {},
                    onSetAutoLock = {},
                    onLockNow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HAL • Hindustan Aeronautics").assertIsDisplayed()
        composeRule.onNodeWithText("EOD SETUP").assertIsDisplayed()
        composeRule.onNodeWithTag("risk_calc_list").performScrollToNode(hasTestTag("calc_log_to_journal_button"))
        composeRule.onNodeWithTag("calc_log_to_journal_button").performClick()
        composeRule.waitForIdle()
        assertEquals("HAL", loggedSymbol)
    }

    @Test
    fun `FnoDeskTab renders NIFTY positioning, OI walls, and switches to Bull Call Spread`() {
        composeRule.setContent {
            SwingPulseTheme {
                @Suppress("DEPRECATION")
                val fixture = com.example.data.local.FnoCatalog.snapshotsFor(MarketUniverse.NSE)
                com.example.ui.screens.FnoDeskTab(
                    market = MarketUniverse.NSE,
                    profile = com.example.data.model.RiskProfile(),
                    snapshots = fixture
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("F&O Positioning").assertIsDisplayed()
        composeRule.onNodeWithText("EOD SNAPSHOT").assertIsDisplayed()
        composeRule.onNodeWithTag("fno_desk_list").performScrollToNode(hasTestTag("fno_strat_bull_call_spread"))
        composeRule.onNodeWithTag("fno_strat_bull_call_spread").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Payoff & Risk Planner").assertIsDisplayed()
    }

    @Test
    fun `FnoDeskTab shows visible F&O Data Unavailable state when live chain fails`() {
        composeRule.setContent {
            SwingPulseTheme {
                com.example.ui.screens.FnoDeskTab(
                    market = MarketUniverse.NSE,
                    profile = com.example.data.model.RiskProfile(),
                    snapshots = emptyList(),
                    isLoading = false,
                    errorMessage = "F&O data unavailable — NSE blocked (HTTP 403)."
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("F&O Data Unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("F&O data unavailable — NSE blocked (HTTP 403).").assertIsDisplayed()
        composeRule.onNodeWithTag("fno_retry_button").assertIsDisplayed()
    }

    @Test
    fun `RrgScreen switches cleanly from Sectors to Themes`() {
        composeRule.setContent {
            SwingPulseTheme {
                RrgScreen(
                    market = MarketUniverse.NSE,
                    sectors = MarketCatalog.sectors(MarketUniverse.NSE),
                    rotationBriefState = AiTextState.Idle,
                    onSelectMarket = {},
                    onGenerateRotationBrief = {},
                    onDrillDownSector = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sector Rotation (RRG)").assertIsDisplayed()
        composeRule.onNodeWithTag("rrg_mode_themes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Theme Rotation (RRG)").assertIsDisplayed()
        composeRule.onNodeWithTag("rrg_tail_2w").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tap any bubble to inspect its 2-week rotation trail & quadrant persistence").assertIsDisplayed()
    }

    @Test
    fun `ScorecardTab displays locked 6-month order gate, reason codes, and pending signal`() {
        val now = 1_735_689_600_000L
        val tracked = listOf(
            com.example.data.model.TrackedSignalEntity(
                id = 1L,
                signalKey = "STOCK:HAL:1",
                sourceType = "STOCK_GEN",
                sourceLabel = "SwingPulse Desk • LIVE",
                market = "NSE",
                symbol = "HAL",
                underlyingSymbol = "HAL",
                strategy = "VCP Breakout",
                direction = "LONG",
                entryPrice = 4500.0,
                stopLoss = 4300.0,
                target1 = 5000.0,
                target2 = 5200.0,
                verdict = "PASS",
                auditScore = 84,
                generatedAtMillis = now,
                indicatorSnapshot = "RS=92; EMA20=4480"
            )
        )
        val summary = com.example.data.local.SignalScorecardEngine.compute(tracked, now, emptyMap(), now + 10L * 86_400_000L)
        composeRule.setContent {
            SwingPulseTheme {
                com.example.ui.screens.ScorecardTab(
                    scorecard = summary,
                    trackedSignals = tracked,
                    lastGradedLabel = "Graded 12:00 • 0 closed, 1 pending",
                    isGrading = false,
                    currencySymbol = "₹",
                    onGradeNow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Live Signal Scorecard").assertIsDisplayed()
        composeRule.onNodeWithText("6-Month Order Gate: LOCKED").assertIsDisplayed()
        composeRule.onNodeWithText("HARD BLOCKED").assertIsDisplayed()
        composeRule.onNodeWithTag("scorecard_grade_now_button").assertIsDisplayed()
        composeRule.onNodeWithTag("scorecard_list").performScrollToNode(hasText("HAL • LONG"))
        composeRule.onNodeWithText("HAL • LONG").assertIsDisplayed()
    }

    @Test
    fun `ScorecardTab shows Fyers stalled state instead of generic countdown when option history blocked`() {
        val now = 1_735_689_600_000L
        val stalled = listOf(
            com.example.data.model.TrackedSignalEntity(
                id = 2L,
                signalKey = "FNO:NIFTY_24800_CE:1",
                sourceType = "FNO_GEN",
                sourceLabel = "SwingPulse F&O • LIVE",
                market = "NSE",
                symbol = "NIFTY 24800 CE",
                underlyingSymbol = "NIFTY",
                isOptionContract = true,
                strategy = "F&O • Buy Call",
                direction = "LONG",
                entryPrice = 140.0,
                stopLoss = 98.0,
                target1 = 231.0,
                target2 = 294.0,
                verdict = "PASS",
                auditScore = 78,
                generatedAtMillis = now,
                indicatorSnapshot = "PCR=1.18; IVR=29%",
                outcome = com.example.data.model.SignalOutcome.DATA_GAP.name,
                reasonCode = com.example.data.model.SignalReasonCode.DATA_GAP.name,
                gradeNote = "Option premium history unavailable via Yahoo Finance — connect Fyers API v3 for option grading."
            )
        )
        val summary = com.example.data.local.SignalScorecardEngine.compute(stalled, now, emptyMap(), now + 20L * 86_400_000L)
        composeRule.setContent {
            SwingPulseTheme {
                com.example.ui.screens.ScorecardTab(
                    scorecard = summary,
                    trackedSignals = stalled,
                    lastGradedLabel = "Graded 12:00 • 1 closed, 0 pending (1 gap)",
                    isGrading = false,
                    currencySymbol = "₹",
                    onGradeNow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("6-Month Order Gate: STALLED").assertIsDisplayed()
        composeRule.onNodeWithText("FYERS NEEDED").assertIsDisplayed()
        composeRule.onNodeWithTag("order_gate_stalled_summary_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("order_gate_fyers_blocked_message").assertIsDisplayed()
    }

    @Test
    fun `SignalsScreen collapses signal cards by default, keeps REJECT visible, and expands on tap`() {
        val sampleSignals = listOf(
            com.example.data.model.TelegramSignalEntity(
                id = 10L,
                sourceChat = "SwingPulse Desk",
                rawMessage = "BUY HAL @ 4500 SL 4300 TP1 5000",
                symbol = "HAL",
                direction = "LONG",
                entryPrice = 4500.0,
                stopLoss = 4300.0,
                target1 = 5000.0,
                target2 = 5200.0,
                timeframe = "Swing",
                riskRewardRatio = 2.5,
                recommendedQty = 10,
                estimatedRiskAmount = 2000.0,
                riskPctOfCapital = 1.0,
                auditScore = 85,
                verdict = "PASS",
                auditSummary = "Strong VCP breakout above rising EMA20.",
                marketAlignment = "Stage 2 leader",
                redFlags = "",
                isAiAudited = true,
                isRead = false,
                receivedAtMillis = System.currentTimeMillis() - 60_000L
            ),
            com.example.data.model.TelegramSignalEntity(
                id = 11L,
                sourceChat = "Noisy Channel",
                rawMessage = "BUY XYZ NOW NO SL",
                symbol = "XYZ",
                direction = "LONG",
                entryPrice = 250.0,
                stopLoss = 0.0,
                target1 = 300.0,
                target2 = 0.0,
                timeframe = "Swing",
                riskRewardRatio = 0.0,
                recommendedQty = 0,
                estimatedRiskAmount = 0.0,
                riskPctOfCapital = 0.0,
                auditScore = 25,
                verdict = "REJECT",
                auditSummary = "Missing stop loss.",
                marketAlignment = "",
                redFlags = "Missing stop loss",
                isAiAudited = false,
                isRead = true,
                receivedAtMillis = System.currentTimeMillis() - 120_000L
            )
        )
        composeRule.setContent {
            SwingPulseTheme {
                SignalsScreen(
                    preferences = AppPreferences(),
                    signals = sampleSignals,
                    telegramStatus = TelegramStatus.Disconnected,
                    isAuditing = false,
                    auditError = null,
                    onSyncNow = {},
                    onToggleAutoPoll = {},
                    onSubmitManualSignal = { _, _ -> },
                    onMarkRead = {},
                    onMarkAllRead = {},
                    onDeleteSignal = {},
                    onLogToJournal = {},
                    onOpenSettings = {},
                    onDismissAuditError = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_10"))
        composeRule.onNodeWithTag("signal_card_header_10").assertIsDisplayed()
        composeRule.onNodeWithText("LONG HAL").assertIsDisplayed()
        composeRule.onNodeWithText("Strong VCP breakout above rising EMA20.").assertIsDisplayed()
        composeRule.onNodeWithTag("signal_card_details_10").assertDoesNotExist()

        // Tap to expand
        composeRule.onNodeWithTag("signal_card_header_10").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_details_10"))
        composeRule.onNodeWithTag("signal_card_details_10").assertIsDisplayed()
        composeRule.onNodeWithText("REC QTY").assertIsDisplayed()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_copy_hal"))
        composeRule.onNodeWithTag("signal_copy_hal").assertIsDisplayed()
        composeRule.onNodeWithTag("signal_share_hal").assertIsDisplayed()

        // Scroll header back into view and tap again to collapse
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_10"))
        composeRule.onNodeWithTag("signal_card_header_10").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signal_card_details_10").assertDoesNotExist()

        // Telegram signal XYZ is separated from NSE Desk
        composeRule.onNodeWithTag("signal_card_header_11").assertDoesNotExist()

        // Switch to Telegram workspace -> REJECT signal XYZ is visible and HAL is hidden
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signals_workspace_telegram"))
        composeRule.onNodeWithTag("signals_workspace_telegram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signal_card_header_10").assertDoesNotExist()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_11"))
        composeRule.onNodeWithTag("signal_card_header_11").assertIsDisplayed()
        composeRule.onNodeWithText("LONG XYZ").assertIsDisplayed()
    }

    @Test
    fun `SignalsScreen shows today signals by default and hides past until toggled`() {
        val now = System.currentTimeMillis()
        val twoDaysAgo = now - 2L * 86_400_000L
        val sampleSignals = listOf(
            com.example.data.model.TelegramSignalEntity(
                id = 20L,
                sourceChat = "Today Desk",
                rawMessage = "BUY HAL",
                symbol = "HAL",
                direction = "LONG",
                entryPrice = 4500.0,
                stopLoss = 4300.0,
                target1 = 5000.0,
                target2 = 5200.0,
                timeframe = "Swing",
                riskRewardRatio = 2.5,
                recommendedQty = 10,
                estimatedRiskAmount = 2000.0,
                riskPctOfCapital = 1.0,
                auditScore = 85,
                verdict = "PASS",
                auditSummary = "Fresh today setup.",
                marketAlignment = "",
                redFlags = "",
                isAiAudited = false,
                isRead = false,
                receivedAtMillis = now - 30_000L
            ),
            com.example.data.model.TelegramSignalEntity(
                id = 21L,
                sourceChat = "Old Desk",
                rawMessage = "BUY BEL",
                symbol = "BEL",
                direction = "LONG",
                entryPrice = 300.0,
                stopLoss = 285.0,
                target1 = 340.0,
                target2 = 360.0,
                timeframe = "Swing",
                riskRewardRatio = 2.6,
                recommendedQty = 30,
                estimatedRiskAmount = 450.0,
                riskPctOfCapital = 0.5,
                auditScore = 80,
                verdict = "PASS",
                auditSummary = "Older signal.",
                marketAlignment = "",
                redFlags = "",
                isAiAudited = false,
                isRead = true,
                receivedAtMillis = twoDaysAgo
            )
        )
        composeRule.setContent {
            SwingPulseTheme {
                SignalsScreen(
                    preferences = AppPreferences(),
                    signals = sampleSignals,
                    telegramStatus = TelegramStatus.Disconnected,
                    isAuditing = false,
                    auditError = null,
                    onSyncNow = {},
                    onToggleAutoPoll = {},
                    onSubmitManualSignal = { _, _ -> },
                    onMarkRead = {},
                    onMarkAllRead = {},
                    onDeleteSignal = {},
                    onLogToJournal = {},
                    onOpenSettings = {},
                    onDismissAuditError = {}
                )
            }
        }
        composeRule.waitForIdle()
        // Switch to Telegram workspace where Today Desk & Old Desk live
        composeRule.onNodeWithTag("signals_workspace_telegram").performClick()
        composeRule.waitForIdle()

        // Default TODAY view shows HAL and hides BEL
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_20"))
        composeRule.onNodeWithTag("signal_card_header_20").assertIsDisplayed()
        composeRule.onNodeWithTag("signal_card_header_21").assertDoesNotExist()

        // Switch to PAST view -> BEL appears and HAL hides
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signals_date_past"))
        composeRule.onNodeWithTag("signals_date_past").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_21"))
        composeRule.onNodeWithTag("signal_card_header_21").assertIsDisplayed()
        composeRule.onNodeWithTag("signal_card_header_20").assertDoesNotExist()

        // Switch to ALL view -> both visible
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signals_date_all"))
        composeRule.onNodeWithTag("signals_date_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_20"))
        composeRule.onNodeWithTag("signal_card_header_20").assertIsDisplayed()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signal_card_header_21"))
        composeRule.onNodeWithTag("signal_card_header_21").assertIsDisplayed()
    }

    @Test
    fun `SignalsScreen collapses bot status and 4-Agent Desk panels by default with quick actions visible`() {
        composeRule.setContent {
            SwingPulseTheme {
                SignalsScreen(
                    preferences = AppPreferences(
                        autonomousBackgroundSync = true,
                        analyzeAttachments = true,
                        autoGenerateSignals = true
                    ),
                    signals = emptyList(),
                    telegramStatus = TelegramStatus.Disconnected,
                    isAuditing = false,
                    auditError = null,
                    onSyncNow = {},
                    onToggleAutoPoll = {},
                    onSubmitManualSignal = { _, _ -> },
                    onMarkRead = {},
                    onMarkAllRead = {},
                    onDeleteSignal = {},
                    onLogToJournal = {},
                    onOpenSettings = {},
                    onDismissAuditError = {}
                )
            }
        }
        composeRule.waitForIdle()
        // NSE Desk workspace shows Stocks, APEX F&O, File with drawer collapsed
        composeRule.onNodeWithTag("generate_signals_button").assertIsDisplayed()
        composeRule.onNodeWithTag("generate_fno_signals_button").assertIsDisplayed()
        composeRule.onNodeWithTag("analyze_file_button").assertIsDisplayed()
        composeRule.onNodeWithTag("agent_desk_details").assertDoesNotExist()

        // Expand 4-Agent Desk panel
        composeRule.onNodeWithTag("agent_desk_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("toggle_bg_sync"))
        composeRule.onNodeWithTag("toggle_bg_sync").assertIsDisplayed()

        // Switch to Telegram workspace -> shows Bot panel, Paste & Audit, Bot Setup
        composeRule.onNodeWithTag("signals_list").performScrollToNode(hasTestTag("signals_workspace_telegram"))
        composeRule.onNodeWithTag("signals_workspace_telegram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paste_signal_button").assertIsDisplayed()
        composeRule.onNodeWithTag("configure_bot_button").assertIsDisplayed()
        composeRule.onNodeWithTag("bot_panel_details").assertDoesNotExist()

        // Expand bot panel
        composeRule.onNodeWithTag("bot_panel_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bot_panel_details").assertIsDisplayed()
    }
}
