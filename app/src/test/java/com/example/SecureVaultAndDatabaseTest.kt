package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.TelegramMetaEntity
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TradeJournalEntity
import com.example.data.model.WatchlistEntity
import com.example.security.SecureVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecureVaultAndDatabaseTest {

    private lateinit var db: AppDatabase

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

    @Test
    fun `PBKDF2 PIN hash uses unique salt and verifies accurately`() {
        val salt1 = SecureVault.generateSalt()
        val salt2 = SecureVault.generateSalt()
        assertNotEquals(salt1, salt2)

        val hash1 = SecureVault.hashPin("4829", salt1)
        val hash2 = SecureVault.hashPin("4829", salt2)
        assertNotEquals(hash1, hash2)

        assertTrue(SecureVault.verifyPin("4829", hash1, salt1))
        assertFalse(SecureVault.verifyPin("0000", hash1, salt1))
        assertFalse(SecureVault.verifyPin("4829", "", salt1))
    }

    @Test
    fun `Room persists signals, unread count, read acknowledgement, and deletion`() = runBlocking {
        val dao = db.signalDao()
        val id = dao.insertSignal(
            TelegramSignalEntity(
                telegramUpdateId = 99L,
                sourceChat = "Alpha Desk",
                rawMessage = "BUY HAL @ 4695 SL 4480 TP1 5150",
                receivedAtMillis = System.currentTimeMillis(),
                symbol = "HAL",
                direction = "LONG",
                entryPrice = 4695.0,
                stopLoss = 4480.0,
                target1 = 5150.0,
                target2 = 0.0,
                timeframe = "SWING",
                riskRewardRatio = 2.11,
                recommendedQty = 20,
                estimatedRiskAmount = 4300.0,
                riskPctOfCapital = 0.86,
                verdict = "PASS",
                auditScore = 88,
                redFlags = "",
                auditSummary = "Clean setup",
                marketAlignment = "Risk-On",
                isAiAudited = false,
                isRead = false
            )
        )
        assertEquals(1, dao.observeUnreadCount().first())
        dao.markRead(id)
        assertEquals(0, dao.observeUnreadCount().first())
        dao.deleteSignal(id)
        assertTrue(dao.observeAllSignals().first().isEmpty())
    }

    @Test
    fun `Room watchlist and trade journal compute P&L and R-multiple accurately`() = runBlocking {
        db.watchlistDao().addSymbol(WatchlistEntity("DIXON"))
        assertTrue(db.watchlistDao().observeWatchlistSymbols().first().contains("DIXON"))
        db.watchlistDao().removeSymbol("DIXON")
        assertFalse(db.watchlistDao().observeWatchlistSymbols().first().contains("DIXON"))

        val trade = TradeJournalEntity(
            symbol = "HAL",
            direction = "LONG",
            entryPrice = 4600.0,
            stopLoss = 4400.0,
            exitPrice = 5000.0,
            quantity = 10,
            setupTag = "VCP",
            marketRegime = "RISK-ON",
            notes = "Closed at 2R"
        )
        db.journalDao().insertTrade(trade)
        val saved = db.journalDao().observeAllTrades().first().single()
        assertEquals(4000.0, saved.pnl, 0.01)
        assertEquals(2.0, saved.rMultiple, 0.01)

        db.telegramMetaDao().saveMeta(TelegramMetaEntity(id = 1, lastUpdateOffset = 777L))
        assertEquals(777L, db.telegramMetaDao().getLastOffset())
    }
}
