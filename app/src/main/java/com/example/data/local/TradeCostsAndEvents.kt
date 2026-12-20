package com.example.data.local

import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class TradeCostMode(val label: String) {
    EQUITY_DELIVERY("Delivery"),
    EQUITY_INTRADAY("Intraday"),
    FNO_OPTIONS("Options"),
    FNO_FUTURES("Futures"),
    US_EQUITY("US Stock")
}

data class CostBreakdown(
    val brokerage: Double,
    val sttOrSec: Double,
    val exchangeAndSebi: Double,
    val stampDuty: Double,
    val gst: Double,
    val totalCharges: Double,
    val grossPnlAtTarget: Double,
    val netPnlBeforeTax: Double,
    val estStcgTax: Double,
    val netTakeHomeAtTarget: Double,
    val netRiskReward: Double,
    val breakevenMovePct: Double
)

enum class EventRiskLevel(val label: String) {
    HIGH("HIGH RISK"),
    CAUTION("WATCH"),
    CLEAR("CLEAR")
}

data class EventRiskWarning(
    val title: String,
    val detail: String,
    val level: EventRiskLevel,
    val sourceBadge: String = "RISK GUARD"
)

/**
 * Realistic round-trip statutory charges & tax estimator (India NSE & US equities)
 * plus simple event/expiry risk guardrails.
 */
object TradeCostsAndEvents {

    fun estimateRoundTripCosts(
        entryPrice: Double,
        targetPrice: Double,
        stopPrice: Double,
        qty: Int,
        mode: TradeCostMode
    ): CostBreakdown {
        val safeQty = max(0, qty)
        val buyVal = entryPrice * safeQty
        val sellVal = targetPrice * safeQty
        val turnover = buyVal + sellVal
        val grossProfit = abs(targetPrice - entryPrice) * safeQty
        val grossRisk = abs(entryPrice - stopPrice) * safeQty

        if (safeQty == 0 || entryPrice <= 0.0) {
            return CostBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val brokerage: Double
        val stt: Double
        val exchSebi: Double
        val stamp: Double
        val gst: Double
        val taxRate: Double

        when (mode) {
            TradeCostMode.EQUITY_DELIVERY -> {
                brokerage = 0.0 // zero-brokerage discount delivery baseline
                stt = turnover * 0.001 // 0.1% buy + 0.1% sell
                exchSebi = turnover * 0.0000335
                stamp = buyVal * 0.00015
                gst = (brokerage + exchSebi) * 0.18
                taxRate = 0.20 // India STCG 20% preview
            }
            TradeCostMode.EQUITY_INTRADAY -> {
                brokerage = min(20.0, buyVal * 0.0003) + min(20.0, sellVal * 0.0003)
                stt = sellVal * 0.00025
                exchSebi = turnover * 0.0000335
                stamp = buyVal * 0.00003
                gst = (brokerage + exchSebi) * 0.18
                taxRate = 0.30 // conservative slab preview
            }
            TradeCostMode.FNO_OPTIONS -> {
                brokerage = 40.0 // ₹20 buy + ₹20 sell flat
                stt = sellVal * 0.001 // 0.1% on sell premium
                exchSebi = turnover * 0.00036
                stamp = buyVal * 0.00003
                gst = (brokerage + exchSebi) * 0.18
                taxRate = 0.0 // taxed at slab externally; keep F&O card focused on statutory charges
            }
            TradeCostMode.FNO_FUTURES -> {
                brokerage = min(20.0, buyVal * 0.0003) + min(20.0, sellVal * 0.0003)
                stt = sellVal * 0.0002 // 0.02% sell side
                exchSebi = turnover * 0.00002
                stamp = buyVal * 0.00002
                gst = (brokerage + exchSebi) * 0.18
                taxRate = 0.0
            }
            TradeCostMode.US_EQUITY -> {
                brokerage = 0.0
                stt = sellVal * 0.0000278 // SEC fee estimate
                exchSebi = safeQty * 0.000166 // FINRA TAF estimate
                stamp = 0.0
                gst = 0.0
                taxRate = 0.0
            }
        }

        val total = brokerage + stt + exchSebi + stamp + gst
        val netBeforeTax = grossProfit - total
        val estTax = if (netBeforeTax > 0 && taxRate > 0) netBeforeTax * taxRate else 0.0
        val netTakeHome = netBeforeTax - estTax
        val netRisk = grossRisk + total
        val netRr = if (netRisk > 0.001) max(0.0, netBeforeTax / netRisk) else 0.0
        val beMovePct = if (buyVal > 0.0) (total / buyVal) * 100.0 else 0.0

        return CostBreakdown(
            brokerage = brokerage,
            sttOrSec = stt,
            exchangeAndSebi = exchSebi,
            stampDuty = stamp,
            gst = gst,
            totalCharges = total,
            grossPnlAtTarget = grossProfit,
            netPnlBeforeTax = netBeforeTax,
            estStcgTax = estTax,
            netTakeHomeAtTarget = netTakeHome,
            netRiskReward = netRr,
            breakevenMovePct = beMovePct
        )
    }

    fun eventRiskForStock(stock: StockItem): EventRiskWarning {
        // Deterministic, transparent reminder based on sector/volatility/momentum profile
        val volHot = stock.volumeRatio >= 1.8 || abs(stock.changePct) >= 3.5
        val stretched = stock.rsi14 >= 72.0
        return when {
            stretched && stock.market == MarketUniverse.NSE -> EventRiskWarning(
                title = "Extended Momentum + Gap Risk",
                detail = "RSI ${stock.rsi14.toInt()} — avoid chasing overnight before earnings/results. Wait for a tight pullback or cut size in half.",
                level = EventRiskLevel.CAUTION,
                sourceBadge = "RISK GUARD"
            )
            volHot -> EventRiskWarning(
                title = "Elevated Volatility Session",
                detail = "Volume ${"%.1f".format(stock.volumeRatio)}x normal — verify upcoming earnings/board meeting date before holding full swing size.",
                level = EventRiskLevel.CAUTION,
                sourceBadge = "RISK GUARD"
            )
            stock.stage.name == "STAGE_4" -> EventRiskWarning(
                title = "Stage 4 Breakdown Risk",
                detail = "Below major moving averages. Protect capital — avoid averaging down on falling leaders.",
                level = EventRiskLevel.HIGH,
                sourceBadge = "RISK GUARD"
            )
            else -> EventRiskWarning(
                title = "No Immediate Technical Alert",
                detail = "Still verify exchange earnings & macro dates (RBI/Fed policy) before overnight leverage.",
                level = EventRiskLevel.CLEAR,
                sourceBadge = "CHECKLIST"
            )
        }
    }

    fun fnoExpiryGuard(symbol: String, expiryLabel: String, ivRank: Int): EventRiskWarning {
        return when {
            expiryLabel.contains("Weekly", ignoreCase = true) && ivRank >= 40 -> EventRiskWarning(
                title = "High-IV Weekly Expiry Guard",
                detail = "$symbol IV Rank $ivRank% with fast theta decay. Prefer defined-risk spreads over naked options.",
                level = EventRiskLevel.HIGH,
                sourceBadge = "EXPIRY GUARD"
            )
            expiryLabel.contains("Weekly", ignoreCase = true) -> EventRiskWarning(
                title = "Weekly Theta / Gamma Risk",
                detail = "$symbol weekly contracts lose time value rapidly near expiry. Keep stops tight and cap risk per lot.",
                level = EventRiskLevel.CAUTION,
                sourceBadge = "EXPIRY GUARD"
            )
            else -> EventRiskWarning(
                title = "Monthly Expiry Positioning",
                detail = "$symbol has slower theta decay than weeklies — still avoid holding short options through earnings or policy days.",
                level = EventRiskLevel.CLEAR,
                sourceBadge = "EXPIRY GUARD"
            )
        }
    }
}
