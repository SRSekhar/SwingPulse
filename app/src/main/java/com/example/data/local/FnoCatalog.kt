package com.example.data.local

import com.example.data.model.MarketUniverse
import kotlin.math.max
import kotlin.math.min

enum class FnoBias(val label: String) {
    BULLISH("BULLISH SUPPORT"),
    NEUTRAL("RANGE / NEUTRAL"),
    BEARISH("CAUTION / OVERHEAD")
}

enum class FnoStrategy(val label: String, val isDefinedRisk: Boolean, val description: String) {
    BUY_CALL("Buy Call", true, "Bullish momentum with capped loss = premium paid."),
    BUY_PUT("Buy Put", true, "Bearish hedge or breakdown with capped loss."),
    BULL_CALL_SPREAD("Bull Call Spread", true, "Buy ATM call + sell OTM call to cut cost & theta."),
    BEAR_PUT_SPREAD("Bear Put Spread", true, "Buy ATM put + sell OTM put to cut cost & theta."),
    FUTURES_LONG("Futures Long", false, "Linear 1:1 delta upside/downside — use strict SL."),
    FUTURES_SHORT("Futures Short", false, "Linear short hedge — keep tight stop above resistance.")
}

data class OptionStrikeRow(
    val strike: Double,
    val isAtm: Boolean,
    val callOiLakhs: Float,
    val putOiLakhs: Float,
    val callLtp: Double,
    val putLtp: Double,
    val callIv: Double,
    val putIv: Double
)

data class FnoSnapshot(
    val symbol: String,
    val market: MarketUniverse,
    val spotPrice: Double,
    val lotSize: Int,
    val expiryLabel: String,
    val pcr: Double,
    val bias: FnoBias,
    val maxPain: Double,
    val callWall: Double,
    val putWall: Double,
    val ivRank: Int,
    val futuresBasisPct: Double,
    val buildupLabel: String,
    val strikes: List<OptionStrikeRow>,
    val asOfLabel: String = "EOD SNAPSHOT",
    val isLiveData: Boolean = false,
    val atmIvPct: Double? = null,
    val fetchedAtMillis: Long = 0L
)

data class FnoPayoffPoint(
    val underlying: Float,
    val pnl: Float
)

data class FnoPayoffSummary(
    val capitalOrMargin: Double,
    val maxLossLabel: String,
    val maxProfitLabel: String,
    val breakeven: Double,
    val riskAmountAtStop: Double,
    val points: List<FnoPayoffPoint>
)

/**
 * Simplified, trader-first F&O positioning snapshot and pure-Kotlin expiry payoff engine.
 * All market chain snapshots are explicitly labeled EOD SNAPSHOT (never simulated as live).
 */
object FnoCatalog {

    /** Official contract lot sizes (NSE/FAOP/70616 effective Jan 2026; OCC US equity options = 100). */
    fun officialLotSize(symbol: String): Int = when (symbol.uppercase()) {
        "NIFTY" -> 65
        "BANKNIFTY" -> 30
        "FINNIFTY" -> 60
        "MIDCPNIFTY" -> 120
        "HAL" -> 150
        "SPY", "NVDA", "QQQ" -> 100
        else -> 1
    }

    fun trackedSymbolsFor(market: MarketUniverse): List<String> = when (market) {
        MarketUniverse.NSE -> listOf("NIFTY", "BANKNIFTY", "HAL")
        MarketUniverse.US -> listOf("SPY", "NVDA")
    }

    /**
     * Static demo fixture retained strictly for unit tests / offline schema reference.
     * NEVER used silently by FnoDeskTab or FnoSignalGenerator in place of live chains.
     */
    @Deprecated("Use NseOptionChainService or FyersMarketDataProvider for live F&O option chains.")
    fun snapshotsFor(market: MarketUniverse): List<FnoSnapshot> = when (market) {
        MarketUniverse.NSE -> listOf(
            FnoSnapshot(
                symbol = "NIFTY",
                market = MarketUniverse.NSE,
                spotPrice = 24865.0,
                lotSize = 65, // NSE/FAOP/70616 (effective Jan 2026 series)
                expiryLabel = "Weekly • Tue", // NSE/FAOP/68747 (effective Sep 2025)
                pcr = 1.18,
                bias = FnoBias.BULLISH,
                maxPain = 24850.0,
                callWall = 25200.0,
                putWall = 24600.0,
                ivRank = 32,
                futuresBasisPct = 0.28,
                buildupLabel = "Long Buildup",
                strikes = listOf(
                    OptionStrikeRow(24600.0, false, 18.4f, 64.2f, 312.0, 58.0, 12.6, 13.8),
                    OptionStrikeRow(24700.0, false, 24.1f, 52.8f, 236.0, 82.0, 12.8, 13.5),
                    OptionStrikeRow(24800.0, false, 36.5f, 48.0f, 168.0, 115.0, 13.0, 13.3),
                    OptionStrikeRow(24850.0, true, 42.0f, 45.6f, 138.0, 134.0, 13.1, 13.2),
                    OptionStrikeRow(24900.0, false, 47.8f, 36.9f, 112.0, 158.0, 13.3, 13.1),
                    OptionStrikeRow(25000.0, false, 68.5f, 28.4f, 69.0, 214.0, 13.6, 12.9),
                    OptionStrikeRow(25200.0, false, 79.2f, 14.1f, 24.0, 356.0, 14.2, 12.8)
                )
            ),
            FnoSnapshot(
                symbol = "BANKNIFTY",
                market = MarketUniverse.NSE,
                spotPrice = 52418.0,
                lotSize = 30, // NSE/FAOP/70616 (effective Jan 2026 series)
                expiryLabel = "Monthly • Tue", // NSE/FAOP/68747 (effective Sep 2025)
                pcr = 0.94,
                bias = FnoBias.NEUTRAL,
                maxPain = 52400.0,
                callWall = 53000.0,
                putWall = 52000.0,
                ivRank = 41,
                futuresBasisPct = 0.19,
                buildupLabel = "Short Covering",
                strikes = listOf(
                    OptionStrikeRow(51800.0, false, 10.2f, 31.4f, 890.0, 245.0, 14.6, 15.8),
                    OptionStrikeRow(52000.0, false, 15.6f, 42.8f, 740.0, 318.0, 14.8, 15.5),
                    OptionStrikeRow(52200.0, false, 22.8f, 29.5f, 602.0, 405.0, 15.0, 15.2),
                    OptionStrikeRow(52400.0, true, 30.4f, 28.6f, 478.0, 472.0, 15.1, 15.1),
                    OptionStrikeRow(52600.0, false, 34.2f, 19.7f, 368.0, 565.0, 15.3, 14.9),
                    OptionStrikeRow(52800.0, false, 39.6f, 13.8f, 275.0, 672.0, 15.6, 14.8),
                    OptionStrikeRow(53000.0, false, 51.4f, 9.5f, 194.0, 795.0, 16.0, 14.7)
                )
            ),
            FnoSnapshot(
                symbol = "HAL",
                market = MarketUniverse.NSE,
                spotPrice = 4712.0,
                lotSize = 150,
                expiryLabel = "Monthly • Tue", // NSE/FAOP/68747 (effective Sep 2025)
                pcr = 1.24,
                bias = FnoBias.BULLISH,
                maxPain = 4700.0,
                callWall = 5000.0,
                putWall = 4500.0,
                ivRank = 38,
                futuresBasisPct = 0.42,
                buildupLabel = "Long Buildup",
                strikes = listOf(
                    OptionStrikeRow(4500.0, false, 3.2f, 11.4f, 285.0, 62.0, 28.4, 30.1),
                    OptionStrikeRow(4600.0, false, 4.8f, 8.9f, 206.0, 94.0, 28.6, 29.5),
                    OptionStrikeRow(4700.0, true, 7.6f, 8.4f, 145.0, 138.0, 28.9, 29.0),
                    OptionStrikeRow(4800.0, false, 9.4f, 5.2f, 96.0, 192.0, 29.4, 28.8),
                    OptionStrikeRow(5000.0, false, 14.8f, 2.1f, 38.0, 326.0, 30.6, 28.6)
                )
            )
        )
        MarketUniverse.US -> listOf(
            FnoSnapshot(
                symbol = "SPY",
                market = MarketUniverse.US,
                spotPrice = 594.8,
                lotSize = 100,
                expiryLabel = "Weekly • Fri",
                pcr = 0.88,
                bias = FnoBias.NEUTRAL,
                maxPain = 595.0,
                callWall = 602.0,
                putWall = 588.0,
                ivRank = 29,
                futuresBasisPct = 0.08,
                buildupLabel = "Balanced Flow",
                strikes = listOf(
                    OptionStrikeRow(588.0, false, 14.2f, 44.6f, 9.4, 2.3, 15.8, 17.2),
                    OptionStrikeRow(590.0, false, 18.8f, 38.0f, 7.8, 2.9, 15.6, 16.8),
                    OptionStrikeRow(592.0, false, 22.5f, 30.2f, 6.3, 3.6, 15.4, 16.3),
                    OptionStrikeRow(595.0, true, 31.2f, 29.4f, 4.4, 4.5, 15.2, 15.5),
                    OptionStrikeRow(598.0, false, 36.8f, 18.1f, 2.9, 5.8, 15.1, 15.2),
                    OptionStrikeRow(600.0, false, 48.4f, 12.6f, 2.0, 7.2, 15.0, 15.0),
                    OptionStrikeRow(602.0, false, 53.0f, 7.9f, 1.3, 8.9, 14.9, 14.9)
                )
            ),
            FnoSnapshot(
                symbol = "NVDA",
                market = MarketUniverse.US,
                spotPrice = 142.5,
                lotSize = 100,
                expiryLabel = "Weekly • Fri",
                pcr = 1.09,
                bias = FnoBias.BULLISH,
                maxPain = 142.0,
                callWall = 150.0,
                putWall = 135.0,
                ivRank = 46,
                futuresBasisPct = 0.12,
                buildupLabel = "Long Buildup",
                strikes = listOf(
                    OptionStrikeRow(135.0, false, 8.4f, 32.1f, 9.8, 1.9, 44.2, 46.8),
                    OptionStrikeRow(138.0, false, 12.6f, 26.4f, 7.4, 2.6, 43.8, 45.9),
                    OptionStrikeRow(142.0, true, 21.8f, 20.5f, 4.9, 4.4, 43.1, 43.4),
                    OptionStrikeRow(145.0, false, 29.5f, 12.4f, 3.3, 6.0, 42.9, 42.8),
                    OptionStrikeRow(150.0, false, 41.2f, 6.8f, 1.6, 9.5, 42.6, 42.1)
                )
            )
        )
    }

    fun calculatePayoff(
        strategy: FnoStrategy,
        spot: Double,
        strike: Double,
        premium: Double,
        lots: Int,
        lotSize: Int,
        stopLossPct: Double,
        currency: String
    ): FnoPayoffSummary {
        val qty = max(1, lots) * max(1, lotSize)
        val spreadWidth = max(1.0, spot * 0.015)
        val shortLegPremium = premium * 0.45
        val netDebit = max(0.5, premium - shortLegPremium)
        val futMarginEst = spot * qty * 0.18

        val money = { v: Double ->
            val sign = if (v < 0) "-" else ""
            "$sign$currency${"%,.0f".format(kotlin.math.abs(v))}"
        }

        val (capital, maxLossLbl, maxProfitLbl, breakeven, slRisk) = when (strategy) {
            FnoStrategy.BUY_CALL -> {
                val cost = premium * qty
                val sl = cost * (stopLossPct.coerceIn(5.0, 100.0) / 100.0)
                Quint(cost, money(-cost), "Unlimited", strike + premium, sl)
            }
            FnoStrategy.BUY_PUT -> {
                val cost = premium * qty
                val sl = cost * (stopLossPct.coerceIn(5.0, 100.0) / 100.0)
                Quint(cost, money(-cost), money((strike - premium).coerceAtLeast(0.0) * qty), strike - premium, sl)
            }
            FnoStrategy.BULL_CALL_SPREAD -> {
                val cost = netDebit * qty
                val maxProf = max(0.0, (spreadWidth - netDebit) * qty)
                val sl = cost * (stopLossPct.coerceIn(5.0, 100.0) / 100.0)
                Quint(cost, money(-cost), money(maxProf), strike + netDebit, sl)
            }
            FnoStrategy.BEAR_PUT_SPREAD -> {
                val cost = netDebit * qty
                val maxProf = max(0.0, (spreadWidth - netDebit) * qty)
                val sl = cost * (stopLossPct.coerceIn(5.0, 100.0) / 100.0)
                Quint(cost, money(-cost), money(maxProf), strike - netDebit, sl)
            }
            FnoStrategy.FUTURES_LONG -> {
                val slAmt = spot * qty * (stopLossPct.coerceIn(0.5, 20.0) / 100.0)
                Quint(futMarginEst, "Uncapped (SL ${money(-slAmt)})", "Unlimited", spot, slAmt)
            }
            FnoStrategy.FUTURES_SHORT -> {
                val slAmt = spot * qty * (stopLossPct.coerceIn(0.5, 20.0) / 100.0)
                Quint(futMarginEst, "Uncapped (SL ${money(-slAmt)})", money(spot * qty), spot, slAmt)
            }
        }

        val lo = spot * 0.94
        val hi = spot * 1.06
        val steps = 24
        val points = (0..steps).map { idx ->
            val px = lo + ((hi - lo) * idx / steps)
            val perUnit = when (strategy) {
                FnoStrategy.BUY_CALL -> max(0.0, px - strike) - premium
                FnoStrategy.BUY_PUT -> max(0.0, strike - px) - premium
                FnoStrategy.BULL_CALL_SPREAD -> {
                    val longCall = max(0.0, px - strike)
                    val shortCall = max(0.0, px - (strike + spreadWidth))
                    (longCall - shortCall) - netDebit
                }
                FnoStrategy.BEAR_PUT_SPREAD -> {
                    val longPut = max(0.0, strike - px)
                    val shortPut = max(0.0, (strike - spreadWidth) - px)
                    (longPut - shortPut) - netDebit
                }
                FnoStrategy.FUTURES_LONG -> px - spot
                FnoStrategy.FUTURES_SHORT -> spot - px
            }
            FnoPayoffPoint(px.toFloat(), (perUnit * qty).toFloat())
        }

        return FnoPayoffSummary(
            capitalOrMargin = capital,
            maxLossLabel = maxLossLbl,
            maxProfitLabel = maxProfitLbl,
            breakeven = breakeven,
            riskAmountAtStop = slRisk,
            points = points
        )
    }

    private data class Quint(
        val a: Double,
        val b: String,
        val c: String,
        val d: Double,
        val e: Double
    )
}
