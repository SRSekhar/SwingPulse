package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "telegram_signals")
data class TelegramSignalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val telegramUpdateId: Long = 0,
    val sourceChat: String,
    val rawMessage: String,
    val receivedAtMillis: Long,
    val symbol: String,
    val direction: String, // LONG, SHORT, UNKNOWN
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val timeframe: String,
    val riskRewardRatio: Double,
    val recommendedQty: Int,
    val estimatedRiskAmount: Double,
    val riskPctOfCapital: Double,
    val verdict: String, // PASS, CAUTION, REJECT
    val auditScore: Int, // 0..100
    val redFlags: String, // pipe-separated
    val auditSummary: String,
    val marketAlignment: String,
    val isAiAudited: Boolean,
    val isRead: Boolean = false,
    val alertSent: Boolean = false
)

@Entity(tableName = "watchlist_items")
data class WatchlistEntity(
    @PrimaryKey val symbol: String,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "trade_journal")
data class TradeJournalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val direction: String, // LONG or SHORT
    val entryPrice: Double,
    val stopLoss: Double,
    val exitPrice: Double?, // null means open trade
    val quantity: Int,
    val setupTag: String,
    val marketRegime: String,
    val notes: String,
    val openedAtMillis: Long = System.currentTimeMillis(),
    val closedAtMillis: Long? = null
) {
    val isOpen: Boolean get() = exitPrice == null

    val pnl: Double
        get() {
            val exit = exitPrice ?: return 0.0
            val diff = if (direction == "SHORT") entryPrice - exit else exit - entryPrice
            return diff * quantity
        }

    val rMultiple: Double
        get() {
            val exit = exitPrice ?: return 0.0
            val riskPerShare = kotlin.math.abs(entryPrice - stopLoss)
            if (riskPerShare <= 0.0001) return 0.0
            val diff = if (direction == "SHORT") entryPrice - exit else exit - entryPrice
            return diff / riskPerShare
        }
}

@Entity(tableName = "telegram_meta")
data class TelegramMetaEntity(
    @PrimaryKey val id: Int = 1,
    val lastUpdateOffset: Long = 0
)
