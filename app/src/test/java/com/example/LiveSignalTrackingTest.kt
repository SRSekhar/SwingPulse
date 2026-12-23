package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.OrderPlacementGate
import com.example.data.local.SignalScorecardEngine
import com.example.data.model.BacktestResult
import com.example.data.model.SignalOutcome
import com.example.data.model.SignalReasonCode
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TrackedSignalEntity
import com.example.data.remote.DatedCandle
import com.example.data.remote.LiveSignalGrader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSignalTrackingTest {

    private lateinit var db: AppDatabase
    private val dayMs = OrderPlacementGate.MILLIS_PER_DAY
    private val baseDayMs = 1_735_689_600_000L // 2025-01-01T00:00:00Z

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun sampleSignal(
        id: Long = 1L,
        symbol: String = "HAL",
        direction: String = "LONG",
        entry: Double = 100.0,
        stop: Double = 90.0,
        tp: Double = 125.0,
        maxHold: Int = 5,
        isOption: Boolean = false,
        useEma50: Boolean = false,
        strategy: String = "VCP Breakout",
        genAt: Long = baseDayMs
    ) = TrackedSignalEntity(
        id = id,
        signalKey = "STOCK:$symbol:$id:$genAt",
        sourceType = "STOCK_GEN",
        sourceLabel = "SwingPulse Desk • LIVE",
        market = "NSE",
        symbol = symbol,
        underlyingSymbol = symbol,
        isOptionContract = isOption,
        strategy = strategy,
        direction = direction,
        entryPrice = entry,
        stopLoss = stop,
        target1 = tp,
        target2 = tp + 10.0,
        verdict = "PASS",
        auditScore = 82,
        generatedAtMillis = genAt,
        indicatorSnapshot = "RS=91; RSI14=62.4; EMA20=98.2",
        maxHoldDays = maxHold,
        useEma50Trail = useEma50
    )

    @Test
    fun `grades TARGET_HIT accurately with R-multiple and days held`() {
        val sig = sampleSignal(entry = 100.0, stop = 90.0, tp = 125.0, maxHold = 10)
        val bars = listOf(
            DatedCandle(baseDayMs + 1 * dayMs, 100.0, 106.0, 99.0, 105.0, 1000.0),
            DatedCandle(baseDayMs + 2 * dayMs, 106.0, 118.0, 104.0, 115.0, 1200.0),
            DatedCandle(baseDayMs + 3 * dayMs, 116.0, 127.0, 114.0, 124.0, 1500.0)
        )
        val graded = LiveSignalGrader.gradeSignal(sig, bars, nowMillis = baseDayMs + 4 * dayMs)
        assertEquals(SignalOutcome.PASS.name, graded.outcome)
        assertEquals(SignalReasonCode.TARGET_HIT.name, graded.reasonCode)
        assertEquals(125.0, graded.exitPrice!!, 0.001)
        assertEquals(2.5, graded.rMultiple!!, 0.001)
        assertEquals(3, graded.daysHeld)
    }

    @Test
    fun `checks STOP_HIT before TARGET_HIT conservatively on same bar`() {
        val sig = sampleSignal(entry = 100.0, stop = 90.0, tp = 125.0)
        val bars = listOf(
            DatedCandle(baseDayMs + 1 * dayMs, 100.0, 130.0, 88.0, 110.0, 2000.0)
        )
        val graded = LiveSignalGrader.gradeSignal(sig, bars, nowMillis = baseDayMs + 2 * dayMs)
        assertEquals(SignalOutcome.FAIL.name, graded.outcome)
        assertEquals(SignalReasonCode.STOP_HIT.name, graded.reasonCode)
        assertEquals(90.0, graded.exitPrice!!, 0.001)
        assertEquals(-1.0, graded.rMultiple!!, 0.001)
    }

    @Test
    fun `grades TIME_EXIT separately from PASS and FAIL`() {
        val sig = sampleSignal(entry = 100.0, stop = 90.0, tp = 125.0, maxHold = 3)
        val bars = listOf(
            DatedCandle(baseDayMs + 1 * dayMs, 100.0, 104.0, 96.0, 101.0, 1000.0),
            DatedCandle(baseDayMs + 2 * dayMs, 101.0, 105.0, 97.0, 102.0, 1000.0),
            DatedCandle(baseDayMs + 3 * dayMs, 102.0, 106.0, 98.0, 104.0, 1000.0)
        )
        val graded = LiveSignalGrader.gradeSignal(sig, bars, nowMillis = baseDayMs + 4 * dayMs)
        assertEquals(SignalOutcome.TIME_EXIT.name, graded.outcome)
        assertEquals(SignalReasonCode.TIME_EXIT.name, graded.reasonCode)
        assertEquals(104.0, graded.exitPrice!!, 0.001)
        assertEquals(0.4, graded.rMultiple!!, 0.001)
        assertEquals(3, graded.daysHeld)
    }

    @Test
    fun `grades TRAIL_EXIT_EMA20 separately after 3 bars`() {
        val sig = sampleSignal(entry = 110.0, stop = 80.0, tp = 160.0, maxHold = 10, useEma50 = false, genAt = baseDayMs + 30 * dayMs)
        // Build 30 warmup bars around 105 then 5 post-signal bars that dip below EMA20 on bar 4
        val warmup = (0 until 30).map { i ->
            DatedCandle(baseDayMs + i * dayMs, 105.0, 108.0, 102.0, 106.0, 1000.0)
        }
        val post = listOf(
            DatedCandle(baseDayMs + 30 * dayMs, 110.0, 112.0, 108.0, 109.0, 1000.0),
            DatedCandle(baseDayMs + 31 * dayMs, 109.0, 111.0, 107.0, 108.0, 1000.0),
            DatedCandle(baseDayMs + 32 * dayMs, 108.0, 110.0, 106.0, 107.0, 1000.0),
            DatedCandle(baseDayMs + 33 * dayMs, 107.0, 107.0, 95.0, 96.0, 1500.0)
        )
        val graded = LiveSignalGrader.gradeSignal(sig, warmup + post, nowMillis = baseDayMs + 35 * dayMs)
        assertEquals(SignalOutcome.TRAIL_EXIT.name, graded.outcome)
        assertEquals(SignalReasonCode.TRAIL_EXIT_EMA20.name, graded.reasonCode)
        assertEquals(96.0, graded.exitPrice!!, 0.001)
    }

    @Test
    fun `flags DATA_GAP honestly for missing bar gap and option contracts`() {
        val sigWithGap = sampleSignal(entry = 100.0, stop = 90.0, tp = 125.0, maxHold = 10)
        val gappedBars = listOf(
            DatedCandle(baseDayMs + 1 * dayMs, 100.0, 104.0, 98.0, 102.0, 1000.0),
            DatedCandle(baseDayMs + 15 * dayMs, 105.0, 130.0, 100.0, 128.0, 1000.0) // 14-day gap
        )
        val gradedGap = LiveSignalGrader.gradeSignal(sigWithGap, gappedBars, nowMillis = baseDayMs + 16 * dayMs)
        assertEquals(SignalOutcome.DATA_GAP.name, gradedGap.outcome)
        assertEquals(SignalReasonCode.DATA_GAP.name, gradedGap.reasonCode)

        val optionSig = sampleSignal(symbol = "NIFTY 24800 CE", isOption = true)
        val gradedOpt = LiveSignalGrader.gradeSignal(optionSig, emptyList(), nowMillis = baseDayMs + dayMs)
        assertEquals(SignalOutcome.DATA_GAP.name, gradedOpt.outcome)
        assertTrue(gradedOpt.gradeNote.contains("Fyers", ignoreCase = true))
    }

    @Test
    fun `keeps open signal PENDING during temporary feed outage inside hold window`() {
        val sig = sampleSignal(maxHold = 30)
        val result = LiveSignalGrader.gradeSignal(sig, emptyList(), nowMillis = baseDayMs + 2 * dayMs)
        assertEquals(SignalOutcome.PENDING.name, result.outcome)
        assertTrue(result.gradeNote.contains("PENDING", ignoreCase = true))
    }

    @Test
    fun `parses Yahoo Finance timestamped OHLCV JSON cleanly`() {
        val json = """
            {
              "chart": {
                "result": [{
                  "timestamp": [1735776000, 1735862400],
                  "indicators": {
                    "quote": [{
                      "open": [100.0, 102.0],
                      "high": [105.0, 108.0],
                      "low": [99.0, 101.0],
                      "close": [103.0, 107.0],
                      "volume": [12000, 15000]
                    }]
                  }
                }]
              }
            }
        """.trimIndent()
        val parsed = LiveSignalGrader.parseYahooDatedCandles(json)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.size)
        assertEquals(1735776000_000L, parsed[0].timestampMillis)
        assertEquals(107.0, parsed[1].close, 0.001)
    }

    @Test
    fun `OrderPlacementGate blocks until both 182 days AND 30 graded signals are met`() {
        val start = baseDayMs
        assertFalse(OrderPlacementGate.isUnlocked("VCP Breakout", 0L, 50, start + 300 * dayMs))
        assertFalse(OrderPlacementGate.isUnlocked("VCP Breakout", start, 50, start + 181 * dayMs))
        assertFalse(OrderPlacementGate.isUnlocked("VCP Breakout", start, 29, start + 200 * dayMs))
        assertTrue(OrderPlacementGate.isUnlocked("VCP Breakout", start, 30, start + 182 * dayMs))

        try {
            OrderPlacementGate.assertUnlocked("VCP Breakout", start, 10, start + 20 * dayMs)
            fail("Expected IllegalStateException when gate is locked")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("162 day"))
            assertTrue(expected.message!!.contains("20 more graded"))
        }
    }

    @Test
    fun `SignalScorecardEngine matches backtest formulas and flags edge decay on rolling 20`() {
        val start = baseDayMs
        val items = mutableListOf<TrackedSignalEntity>()
        // 20 graded signals: 5 wins (+2.0R) and 15 losses (-1.0R) => 25% WR, -0.25R expectancy
        for (i in 1..20) {
            val isWin = i <= 5
            items.add(
                sampleSignal(id = i.toLong(), genAt = start + i * dayMs).copy(
                    outcome = if (isWin) SignalOutcome.PASS.name else SignalOutcome.FAIL.name,
                    reasonCode = if (isWin) SignalReasonCode.TARGET_HIT.name else SignalReasonCode.STOP_HIT.name,
                    exitPrice = if (isWin) 120.0 else 90.0,
                    rMultiple = if (isWin) 2.0 else -1.0,
                    daysHeld = 4,
                    gradedAtMillis = start + (i + 4) * dayMs
                )
            )
        }
        // Plus 1 pending and 1 DATA_GAP (must be excluded from win rate denominator!)
        items.add(sampleSignal(id = 21L, genAt = start + 21 * dayMs))
        items.add(
            sampleSignal(id = 22L, genAt = start + 22 * dayMs).copy(
                outcome = SignalOutcome.DATA_GAP.name,
                reasonCode = SignalReasonCode.DATA_GAP.name
            )
        )

        val historical = mapOf(
            "VCP Breakout" to BacktestResult(
                strategyName = "VCP Breakout",
                lookbackLabel = "3Y Real",
                totalReturnPct = 42.0,
                cagrPct = 12.4,
                maxDrawdownPct = -11.0,
                winRatePct = 52.0,
                profitFactor = 1.85,
                avgRMultiple = 0.45,
                expectancyR = 0.45,
                totalTrades = 60,
                winningTrades = 31,
                avgHoldingDays = 14,
                curve = emptyList(),
                isRealHistorical = true,
                symbolsTested = 20,
                barsEvaluated = 14000
            )
        )

        val summary = SignalScorecardEngine.compute(items, start, historical, nowMillis = start + 40 * dayMs)
        assertEquals(22, summary.overall.totalGenerated)
        assertEquals(20, summary.overall.gradedCount)
        assertEquals(1, summary.overall.pendingCount)
        assertEquals(1, summary.overall.reasonCounts[SignalReasonCode.DATA_GAP])
        assertEquals(25.0, summary.overall.winRatePct, 0.01)
        assertEquals(10.0 / 15.0, summary.overall.profitFactor, 0.01)
        assertEquals(-0.25, summary.overall.expectancyR, 0.01)

        val vcpCard = summary.byStrategy.first { it.strategy == "VCP Breakout" }
        assertNotNull(vcpCard.edgeDecayAlert)
        assertTrue(vcpCard.edgeDecayAlert!!.message.contains("Win rate dropped"))
        assertTrue(vcpCard.edgeDecayAlert!!.message.contains("Expectancy flipped negative"))
        assertNull(summary.overall.edgeDecayAlert)
    }

    @Test
    fun `tracked_signals ledger survives clearing telegram_signals`() = runBlocking {
        db.signalDao().insertSignal(
            TelegramSignalEntity(
                telegramUpdateId = 1L,
                sourceChat = "Test",
                rawMessage = "BUY HAL",
                receivedAtMillis = baseDayMs,
                symbol = "HAL",
                direction = "LONG",
                entryPrice = 100.0,
                stopLoss = 90.0,
                target1 = 125.0,
                target2 = 135.0,
                timeframe = "SWING",
                riskRewardRatio = 2.5,
                recommendedQty = 10,
                estimatedRiskAmount = 100.0,
                riskPctOfCapital = 0.5,
                verdict = "PASS",
                auditScore = 80,
                redFlags = "",
                auditSummary = "ok",
                marketAlignment = "Risk-On",
                isAiAudited = false
            )
        )
        db.trackedSignalDao().insertTrackedSignal(sampleSignal())
        db.signalDao().clearAll()

        assertTrue(db.signalDao().observeAllSignals().first().isEmpty())
        assertEquals(1, db.trackedSignalDao().observeAllTrackedSignals().first().size)
    }

    @Test
    fun `distinguishes Fyers-stalled option DATA_GAP from stock Yahoo outage DATA_GAP`() {
        val fnoOptionBlocked = sampleSignal(
            id = 101L,
            symbol = "NIFTY 24800 CE",
            isOption = true,
            strategy = "F&O • Buy Call"
        ).copy(
            outcome = SignalOutcome.DATA_GAP.name,
            reasonCode = SignalReasonCode.DATA_GAP.name,
            gradeNote = "Option premium history unavailable via Yahoo Finance — connect Fyers API v3 for option grading."
        )
        val stockYahooGap = sampleSignal(
            id = 102L,
            symbol = "HAL",
            isOption = false,
            strategy = "VCP Breakout"
        ).copy(
            outcome = SignalOutcome.DATA_GAP.name,
            reasonCode = SignalReasonCode.DATA_GAP.name,
            gradeNote = "Data gap of 12d detected before 2025-01-20 — refused to guess exit."
        )
        val stockPending = sampleSignal(
            id = 103L,
            symbol = "DIXON",
            isOption = false,
            strategy = "Darvas Box"
        )

        val summary = SignalScorecardEngine.compute(
            signals = listOf(fnoOptionBlocked, stockYahooGap, stockPending),
            trackingStartedAtMillis = baseDayMs,
            nowMillis = baseDayMs + 25 * dayMs
        )

        val fnoCard = summary.byStrategy.first { it.strategy == "F&O • Buy Call" }
        assertTrue(fnoCard.isStalledOnFyersOptionData)
        assertEquals(1, fnoCard.fyersBlockedGapCount)
        assertEquals(0, fnoCard.otherDataGapCount)
        assertEquals(0, fnoCard.gateStatus.daysElapsed)
        assertEquals(SignalScorecardEngine.FYERS_STALLED_MESSAGE, fnoCard.stalledMessage)

        val yahooCard = summary.byStrategy.first { it.strategy == "VCP Breakout" }
        assertFalse(yahooCard.isStalledOnFyersOptionData)
        assertEquals(0, yahooCard.fyersBlockedGapCount)
        assertEquals(1, yahooCard.otherDataGapCount)
        assertNull(yahooCard.stalledMessage)
        assertEquals(25, yahooCard.gateStatus.daysElapsed)

        val darvasCard = summary.byStrategy.first { it.strategy == "Darvas Box" }
        assertFalse(darvasCard.isStalledOnFyersOptionData)

        assertEquals(2, summary.progressingStrategyCount)
        assertEquals(1, summary.stalledOnFyersStrategyCount)
        assertEquals(listOf("F&O • Buy Call"), summary.stalledOnFyersStrategyNames)
    }

    @Test
    fun `updates open PENDING signal with daily EOD mark-to-market unrealized R without closing it`() {
        val sig = sampleSignal(id = 201L, entry = 100.0, stop = 90.0, tp = 130.0, maxHold = 20)
        val bars = listOf(
            DatedCandle(baseDayMs + 1 * dayMs, 100.0, 106.0, 99.0, 105.0, 1000.0),
            DatedCandle(baseDayMs + 2 * dayMs, 105.0, 109.0, 103.0, 106.0, 1100.0)
        )
        val checkTime = baseDayMs + 3 * dayMs
        val updated = LiveSignalGrader.gradeSignal(sig, bars, nowMillis = checkTime)

        assertEquals(SignalOutcome.PENDING.name, updated.outcome)
        assertNull(updated.exitPrice)
        assertNull(updated.rMultiple)
        assertEquals(2, updated.daysHeld)
        assertEquals(checkTime, updated.gradedAtMillis)
        assertTrue(updated.gradeNote.contains("(+0.60R)"))
        assertTrue(updated.gradeNote.contains("EOD 106.00"))

        val summary = SignalScorecardEngine.compute(
            signals = listOf(updated),
            trackingStartedAtMillis = baseDayMs,
            nowMillis = checkTime
        )
        assertEquals(0, summary.overall.gradedCount)
        assertEquals(1, summary.openMtmCount)
        assertEquals(0.60, summary.avgOpenUnrealizedR!!, 0.001)
        assertEquals(1, summary.updatedTodayCount)
    }
}
