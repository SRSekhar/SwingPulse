package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Structured outcome categories for auto-graded live signals.
 * TIME_EXIT, TRAIL_EXIT, and DATA_GAP are kept distinct rather than lumped into PASS/FAIL.
 */
enum class SignalOutcome(val label: String) {
    PENDING("Pending"),
    PASS("Pass"),
    FAIL("Fail"),
    TRAIL_EXIT("Trail Exit"),
    TIME_EXIT("Time Exit"),
    DATA_GAP("Data Gap")
}

/**
 * Granular reason code explaining *why* a live signal was graded the way it was.
 */
enum class SignalReasonCode(val label: String) {
    PENDING("Open / In Window"),
    TARGET_HIT("Target Hit"),
    STOP_HIT("Stop Hit"),
    TRAIL_EXIT_EMA20("Trail Exit (EMA20)"),
    TRAIL_EXIT_EMA50("Trail Exit (EMA50)"),
    TIME_EXIT("Time Exit (Max Hold)"),
    DATA_GAP("Data Gap / Missing Feed")
}

enum class TrackedSignalSource(val label: String) {
    STOCK_GEN("App Stocks"),
    FNO_GEN("App F&O"),
    TELEGRAM("Telegram")
}

/**
 * Append-only live signal ledger used for honest forward validation,
 * auto-grading against real market OHLCV history, edge-decay tracking,
 * and enforcing the hard 6-month order-placement gate.
 *
 * Intentionally decoupled from telegram_signals pruning so ungraded or
 * historical validation records are never silently dropped.
 */
@Entity(
    tableName = "tracked_signals",
    indices = [
        Index(value = ["signalKey"], unique = true),
        Index(value = ["strategy"]),
        Index(value = ["outcome"]),
        Index(value = ["generatedAtMillis"])
    ]
)
data class TrackedSignalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val signalKey: String,
    val sourceType: String,       // TrackedSignalSource.name
    val sourceLabel: String,
    val market: String,           // MarketUniverse.name (NSE / US)
    val symbol: String,           // Display ticker or option contract
    val underlyingSymbol: String, // Ticker to query for real OHLCV history
    val isOptionContract: Boolean = false,
    val strategy: String,         // Matches MarketCatalog.strategyNames where applicable
    val direction: String,        // LONG or SHORT
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val verdict: String,          // PASS, CAUTION, REJECT
    val auditScore: Int,
    val generatedAtMillis: Long,
    val indicatorSnapshot: String, // Full indicator/reasoning state at generation time
    val maxHoldDays: Int = 45,
    val useEma50Trail: Boolean = false,
    val outcome: String = SignalOutcome.PENDING.name,
    val reasonCode: String = SignalReasonCode.PENDING.name,
    val exitPrice: Double? = null,
    val rMultiple: Double? = null,
    val daysHeld: Int? = null,
    val gradedAtMillis: Long? = null,
    val gradeNote: String = "",
    val telegramSignalId: Long? = null
) {
    val isPending: Boolean get() = outcome == SignalOutcome.PENDING.name
    val isPriceGraded: Boolean get() = !isPending && outcome != SignalOutcome.DATA_GAP.name
    val outcomeEnum: SignalOutcome
        get() = runCatching { SignalOutcome.valueOf(outcome) }.getOrDefault(SignalOutcome.PENDING)
    val reasonEnum: SignalReasonCode
        get() = runCatching { SignalReasonCode.valueOf(reasonCode) }.getOrDefault(SignalReasonCode.PENDING)
}
