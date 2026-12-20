package com.example.data.local

import kotlin.math.ceil

/**
 * Hard code-level gate blocking any real-money order placement until:
 * 1. At least [REQUIRED_TRACKING_DAYS] (~6 months / 182 days) have elapsed since
 *    live signal tracking started, AND
 * 2. At least [REQUIRED_GRADED_SIGNALS_PER_STRATEGY] price-graded live signals
 *    (excluding PENDING and DATA_GAP) have been recorded for that strategy.
 *
 * Any future broker order-execution code path MUST call [isUnlocked] or [assertUnlocked]
 * before transmitting an order.
 */
object OrderPlacementGate {

    const val REQUIRED_TRACKING_DAYS: Int = 182 // ~6 months
    const val REQUIRED_GRADED_SIGNALS_PER_STRATEGY: Int = 30
    const val MILLIS_PER_DAY: Long = 24L * 60L * 60L * 1000L
    const val REQUIRED_TRACKING_MILLIS: Long = REQUIRED_TRACKING_DAYS * MILLIS_PER_DAY

    data class GateStatus(
        val strategy: String,
        val isUnlocked: Boolean,
        val trackingStartedAtMillis: Long,
        val daysElapsed: Int,
        val daysRemaining: Int,
        val gradedSignalsCount: Int,
        val requiredSignals: Int,
        val signalsRemaining: Int,
        val timeProgressFraction: Float,
        val sampleProgressFraction: Float,
        val summaryLabel: String,
        val blockReason: String?
    )

    fun evaluate(
        strategy: String,
        trackingStartedAtMillis: Long,
        gradedSignalsForStrategy: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): GateStatus {
        val validStart = trackingStartedAtMillis > 0L && trackingStartedAtMillis <= nowMillis
        val elapsedMillis = if (validStart) (nowMillis - trackingStartedAtMillis).coerceAtLeast(0L) else 0L
        val daysElapsed = (elapsedMillis / MILLIS_PER_DAY).toInt()
        val remainingMillis = (REQUIRED_TRACKING_MILLIS - elapsedMillis).coerceAtLeast(0L)
        val daysRemaining = if (validStart) {
            ceil(remainingMillis.toDouble() / MILLIS_PER_DAY.toDouble()).toInt().coerceAtLeast(0)
        } else {
            REQUIRED_TRACKING_DAYS
        }

        val graded = gradedSignalsForStrategy.coerceAtLeast(0)
        val signalsRemaining = (REQUIRED_GRADED_SIGNALS_PER_STRATEGY - graded).coerceAtLeast(0)

        val timeMet = validStart && elapsedMillis >= REQUIRED_TRACKING_MILLIS
        val sampleMet = graded >= REQUIRED_GRADED_SIGNALS_PER_STRATEGY
        val unlocked = timeMet && sampleMet

        val blockReason = when {
            unlocked -> null
            !validStart ->
                "Order placement locked: live signal tracking has not started yet ($REQUIRED_TRACKING_DAYS days + $REQUIRED_GRADED_SIGNALS_PER_STRATEGY graded signals required)."
            !timeMet && !sampleMet ->
                "Order placement unlocks in $daysRemaining day(s) and after $signalsRemaining more graded signal(s) for $strategy."
            !timeMet ->
                "Order placement unlocks in $daysRemaining day(s) (sample met: $graded/$REQUIRED_GRADED_SIGNALS_PER_STRATEGY)."
            else ->
                "Order placement unlocks after $signalsRemaining more graded signal(s) for $strategy (6-month window complete)."
        }

        val summaryLabel = if (unlocked) {
            "UNLOCKED • $graded graded over ${daysElapsed}d"
        } else {
            "Order placement unlocks in: $daysRemaining d / $signalsRemaining more graded"
        }

        return GateStatus(
            strategy = strategy,
            isUnlocked = unlocked,
            trackingStartedAtMillis = if (validStart) trackingStartedAtMillis else 0L,
            daysElapsed = daysElapsed,
            daysRemaining = daysRemaining,
            gradedSignalsCount = graded,
            requiredSignals = REQUIRED_GRADED_SIGNALS_PER_STRATEGY,
            signalsRemaining = signalsRemaining,
            timeProgressFraction = (elapsedMillis.toFloat() / REQUIRED_TRACKING_MILLIS.toFloat()).coerceIn(0f, 1f),
            sampleProgressFraction = (graded.toFloat() / REQUIRED_GRADED_SIGNALS_PER_STRATEGY.toFloat()).coerceIn(0f, 1f),
            summaryLabel = summaryLabel,
            blockReason = blockReason
        )
    }

    /** Primary code-level check required before any future order-placement call. */
    fun isUnlocked(
        strategy: String,
        trackingStartedAtMillis: Long,
        gradedSignalsForStrategy: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = evaluate(strategy, trackingStartedAtMillis, gradedSignalsForStrategy, nowMillis).isUnlocked

    /** Hard guard that throws [IllegalStateException] if an execution path attempts to bypass the gate. */
    fun assertUnlocked(
        strategy: String,
        trackingStartedAtMillis: Long,
        gradedSignalsForStrategy: Int,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val status = evaluate(strategy, trackingStartedAtMillis, gradedSignalsForStrategy, nowMillis)
        check(status.isUnlocked) {
            status.blockReason ?: "Order placement blocked by 6-month live validation gate."
        }
    }
}
