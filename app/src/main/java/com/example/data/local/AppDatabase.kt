package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.TelegramMetaEntity
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TrackedSignalEntity
import com.example.data.model.TradeJournalEntity
import com.example.data.model.WatchlistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SignalDao {
    @Query("SELECT * FROM telegram_signals ORDER BY receivedAtMillis DESC")
    fun observeAllSignals(): Flow<List<TelegramSignalEntity>>

    @Query("SELECT * FROM telegram_signals ORDER BY receivedAtMillis DESC")
    suspend fun getAllSignalsSnapshot(): List<TelegramSignalEntity>

    @Query("SELECT * FROM telegram_signals WHERE receivedAtMillis >= :sinceMillis ORDER BY receivedAtMillis DESC")
    suspend fun getSignalsSince(sinceMillis: Long): List<TelegramSignalEntity>

    @Query(
        "SELECT COUNT(*) FROM telegram_signals " +
            "WHERE telegramUpdateId = :updateId AND UPPER(symbol) = UPPER(:symbol) AND UPPER(direction) = UPPER(:direction)"
    )
    suspend fun countByUpdateAndSymbol(updateId: Long, symbol: String, direction: String): Int

    @Query("SELECT COUNT(*) FROM telegram_signals WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignal(signal: TelegramSignalEntity): Long

    @Query("UPDATE telegram_signals SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE telegram_signals SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM telegram_signals WHERE id = :id")
    suspend fun deleteSignal(id: Long)

    @Query("DELETE FROM telegram_signals WHERE id IN (:ids)")
    suspend fun deleteSignalsByIds(ids: List<Long>): Int

    @Query(
        "DELETE FROM telegram_signals WHERE isRead = 1 AND id NOT IN (" +
            "SELECT id FROM telegram_signals ORDER BY receivedAtMillis DESC LIMIT :keepCount" +
        ")"
    )
    suspend fun pruneOldReadSignals(keepCount: Int): Int

    @Query("DELETE FROM telegram_signals")
    suspend fun clearAll()
}

/**
 * Pure date-bucketing and deduplication helpers shared by DAOs, signal generators,
 * Telegram sync, scorecard metrics, and the Signals feed UI.
 */
object SignalDeduper {
    fun localDayKey(millis: Long, timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val cal = java.util.Calendar.getInstance(timeZone)
        cal.timeInMillis = millis
        val y = cal.get(java.util.Calendar.YEAR)
        val m = cal.get(java.util.Calendar.MONTH) + 1
        val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }

    fun startOfLocalDay(millis: Long, timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long {
        val cal = java.util.Calendar.getInstance(timeZone)
        cal.timeInMillis = millis
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun isSameLocalDay(
        aMillis: Long,
        bMillis: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Boolean {
        if (aMillis <= 0L || bMillis <= 0L) return false
        return localDayKey(aMillis, timeZone) == localDayKey(bMillis, timeZone)
    }

    fun isSignalFromToday(
        receivedAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Boolean = isSameLocalDay(receivedAtMillis, nowMillis, timeZone)

    private fun roundPrice(value: Double): Long = kotlin.math.round(value * 100.0).toLong()

    fun isDuplicateCandidate(
        existing: TelegramSignalEntity,
        telegramUpdateId: Long,
        symbol: String,
        direction: String,
        entryPrice: Double,
        stopLoss: Double,
        sourceChat: String,
        nowMillis: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Boolean {
        val sym = symbol.trim().uppercase()
        val dir = direction.trim().uppercase()
        if (!existing.symbol.trim().uppercase().equals(sym)) return false
        if (!existing.direction.trim().uppercase().equals(dir)) return false

        if (telegramUpdateId > 0L && existing.telegramUpdateId == telegramUpdateId) {
            return true
        }
        if (!isSameLocalDay(existing.receivedAtMillis, nowMillis, timeZone)) {
            return false
        }
        val entryMatch = roundPrice(existing.entryPrice) == roundPrice(entryPrice)
        val slMatch = roundPrice(existing.stopLoss) == roundPrice(stopLoss)
        val sameSourceBucket = sourceBucket(existing.sourceChat) == sourceBucket(sourceChat)
        return entryMatch && slMatch && sameSourceBucket
    }

    private fun sourceBucket(sourceChat: String): String = when {
        sourceChat.startsWith("SwingPulse F&O") -> "FNO_GEN"
        sourceChat.startsWith("SwingPulse Desk") -> "STOCK_GEN"
        else -> "EXTERNAL"
    }

    fun dedupeKey(
        signal: TelegramSignalEntity,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): String {
        val sym = signal.symbol.trim().uppercase()
        val dir = signal.direction.trim().uppercase()
        val bucket = sourceBucket(signal.sourceChat)
        val day = localDayKey(signal.receivedAtMillis, timeZone)
        return when {
            signal.telegramUpdateId > 0L -> "UPD:${signal.telegramUpdateId}:$sym:$dir"
            bucket != "EXTERNAL" -> "GEN:$bucket:$day:$sym:$dir"
            else -> "EXT:$day:$sym:$dir:${roundPrice(signal.entryPrice)}:${roundPrice(signal.stopLoss)}"
        }
    }

    /**
     * Returns duplicate row IDs to safely delete from `telegram_signals`, keeping the best
     * copy in each duplicate group (prefers read state, then higher auditScore, then earliest).
     */
    fun findDuplicateIds(
        signals: List<TelegramSignalEntity>,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): List<Long> {
        val toDelete = mutableListOf<Long>()
        signals.groupBy { dedupeKey(it, timeZone) }.values.forEach { group ->
            if (group.size <= 1) return@forEach
            val keeper = group.sortedWith(
                compareByDescending<TelegramSignalEntity> { it.isRead }
                    .thenByDescending { it.auditScore }
                    .thenBy { it.receivedAtMillis }
                    .thenBy { it.id }
            ).first()
            group.forEach { row ->
                if (row.id != keeper.id && row.id > 0L) {
                    toDelete.add(row.id)
                }
            }
        }
        return toDelete
    }
}

@Dao
interface TrackedSignalDao {
    @Query("SELECT * FROM tracked_signals ORDER BY generatedAtMillis DESC")
    fun observeAllTrackedSignals(): Flow<List<TrackedSignalEntity>>

    @Query("SELECT * FROM tracked_signals WHERE outcome = 'PENDING' ORDER BY generatedAtMillis ASC")
    suspend fun getPendingSignals(): List<TrackedSignalEntity>

    @Query("SELECT MIN(generatedAtMillis) FROM tracked_signals")
    suspend fun getEarliestTrackedTimestamp(): Long?

    @Query("SELECT COUNT(*) FROM tracked_signals")
    suspend fun getTotalCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackedSignal(signal: TrackedSignalEntity): Long

    @Update
    suspend fun updateTrackedSignal(signal: TrackedSignalEntity)
}

@Dao
interface WatchlistDao {
    @Query("SELECT symbol FROM watchlist_items ORDER BY addedAtMillis DESC")
    fun observeWatchlistSymbols(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSymbol(item: WatchlistEntity)

    @Query("DELETE FROM watchlist_items WHERE symbol = :symbol")
    suspend fun removeSymbol(symbol: String)
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM trade_journal ORDER BY openedAtMillis DESC")
    fun observeAllTrades(): Flow<List<TradeJournalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrade(trade: TradeJournalEntity): Long

    @Update
    suspend fun updateTrade(trade: TradeJournalEntity)

    @Query("DELETE FROM trade_journal WHERE id = :id")
    suspend fun deleteTrade(id: Long)
}

@Dao
interface TelegramMetaDao {
    @Query("SELECT lastUpdateOffset FROM telegram_meta WHERE id = 1")
    suspend fun getLastOffset(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMeta(meta: TelegramMetaEntity)
}

@Database(
    entities = [
        TelegramSignalEntity::class,
        WatchlistEntity::class,
        TradeJournalEntity::class,
        TelegramMetaEntity::class,
        TrackedSignalEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun signalDao(): SignalDao
    abstract fun trackedSignalDao(): TrackedSignalDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun journalDao(): JournalDao
    abstract fun telegramMetaDao(): TelegramMetaDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tracked_signals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `signalKey` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `market` TEXT NOT NULL,
                        `symbol` TEXT NOT NULL,
                        `underlyingSymbol` TEXT NOT NULL,
                        `isOptionContract` INTEGER NOT NULL DEFAULT 0,
                        `strategy` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `entryPrice` REAL NOT NULL,
                        `stopLoss` REAL NOT NULL,
                        `target1` REAL NOT NULL,
                        `target2` REAL NOT NULL,
                        `verdict` TEXT NOT NULL,
                        `auditScore` INTEGER NOT NULL,
                        `generatedAtMillis` INTEGER NOT NULL,
                        `indicatorSnapshot` TEXT NOT NULL,
                        `maxHoldDays` INTEGER NOT NULL DEFAULT 45,
                        `useEma50Trail` INTEGER NOT NULL DEFAULT 0,
                        `outcome` TEXT NOT NULL DEFAULT 'PENDING',
                        `reasonCode` TEXT NOT NULL DEFAULT 'PENDING',
                        `exitPrice` REAL,
                        `rMultiple` REAL,
                        `daysHeld` INTEGER,
                        `gradedAtMillis` INTEGER,
                        `gradeNote` TEXT NOT NULL DEFAULT '',
                        `telegramSignalId` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tracked_signals_signalKey` ON `tracked_signals` (`signalKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracked_signals_strategy` ON `tracked_signals` (`strategy`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracked_signals_outcome` ON `tracked_signals` (`outcome`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracked_signals_generatedAtMillis` ON `tracked_signals` (`generatedAtMillis`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "swingpulse.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
