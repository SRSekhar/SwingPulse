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
import com.example.data.model.TelegramMetaEntity
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TradeJournalEntity
import com.example.data.model.WatchlistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SignalDao {
    @Query("SELECT * FROM telegram_signals ORDER BY receivedAtMillis DESC")
    fun observeAllSignals(): Flow<List<TelegramSignalEntity>>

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

    @Query(
        "DELETE FROM telegram_signals WHERE isRead = 1 AND id NOT IN (" +
            "SELECT id FROM telegram_signals ORDER BY receivedAtMillis DESC LIMIT :keepCount" +
        ")"
    )
    suspend fun pruneOldReadSignals(keepCount: Int): Int

    @Query("DELETE FROM telegram_signals")
    suspend fun clearAll()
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
        TelegramMetaEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun signalDao(): SignalDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun journalDao(): JournalDao
    abstract fun telegramMetaDao(): TelegramMetaDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "swingpulse.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
