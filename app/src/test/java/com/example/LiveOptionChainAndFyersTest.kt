package com.example

import com.example.data.local.FnoCatalog
import com.example.data.model.MarketUniverse
import com.example.data.remote.FyersMarketDataProvider
import com.example.data.remote.NseOptionChainService
import com.example.data.remote.OptionChainResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveOptionChainAndFyersTest {

    @Test
    fun `NseOptionChainService parses live option chain JSON and computes PCR, Max Pain, and walls`() {
        val sampleNseJson = """
            {
              "records": {
                "expiryDates": ["29-Dec-2026", "05-Jan-2027"],
                "timestamp": "20-Dec-2026 11:30:00",
                "underlyingValue": 24912.5,
                "data": [
                  {
                    "strikePrice": 24800,
                    "expiryDate": "29-Dec-2026",
                    "CE": {"openInterest": 10000, "changeinOpenInterest": 500, "lastPrice": 185.0, "impliedVolatility": 12.1},
                    "PE": {"openInterest": 50000, "changeinOpenInterest": 9000, "lastPrice": 72.0, "impliedVolatility": 13.4}
                  },
                  {
                    "strikePrice": 24900,
                    "expiryDate": "29-Dec-2026",
                    "CE": {"openInterest": 22000, "changeinOpenInterest": 1200, "lastPrice": 120.0, "impliedVolatility": 12.5},
                    "PE": {"openInterest": 35000, "changeinOpenInterest": 6000, "lastPrice": 108.0, "impliedVolatility": 13.0}
                  },
                  {
                    "strikePrice": 25000,
                    "expiryDate": "29-Dec-2026",
                    "CE": {"openInterest": 48000, "changeinOpenInterest": 2000, "lastPrice": 68.0, "impliedVolatility": 12.8},
                    "PE": {"openInterest": 15000, "changeinOpenInterest": 1000, "lastPrice": 165.0, "impliedVolatility": 12.9}
                  },
                  {
                    "strikePrice": 25000,
                    "expiryDate": "05-Jan-2027",
                    "CE": {"openInterest": 999999, "changeinOpenInterest": 0, "lastPrice": 150.0, "impliedVolatility": 14.0},
                    "PE": {"openInterest": 999999, "changeinOpenInterest": 0, "lastPrice": 200.0, "impliedVolatility": 14.0}
                  }
                ]
              }
            }
        """.trimIndent()

        val snap = NseOptionChainService.parseNseOptionChainJson("NIFTY", sampleNseJson, lotSize = 65)
        assertNotNull(snap)
        snap!!
        assertTrue(snap.isLiveData)
        assertTrue(snap.asOfLabel.startsWith("LIVE NSE"))
        assertEquals(65, snap.lotSize)
        assertEquals(24912.5, snap.spotPrice, 0.01)
        // Nearest expiry only: totalCallOi = 80,000, totalPutOi = 100,000 -> PCR = 1.25
        assertEquals(1.25, snap.pcr, 0.001)
        assertEquals(25000.0, snap.callWall, 0.01)
        assertEquals(24800.0, snap.putWall, 0.01)
        assertEquals(24900.0, snap.maxPain, 0.01)
        assertTrue(snap.strikes.first { it.isAtm }.strike == 24900.0)
        assertEquals(12.75, snap.atmIvPct ?: 0.0, 0.01)
    }

    @Test
    fun `FyersMarketDataProvider parses options-chain-v3 JSON and rejects missing credentials honestly`() = runBlocking {
        val unconfigured = FyersMarketDataProvider(appId = "", accessToken = "")
        assertTrue(unconfigured.supportsLiveOptionChain)
        val err = unconfigured.fetchOptionChain("NIFTY", MarketUniverse.NSE)
        assertTrue("Expected honest Error when token missing", err is OptionChainResult.Error)

        val fyersJson = """
            {
              "s": "ok",
              "code": 200,
              "callOi": 900000,
              "putOi": 1170000,
              "expiryData": [{"date": "29-12-2026", "expiry": 1798502400}],
              "optionsChain": [
                {"symbol": "NSE:NIFTY50-INDEX", "strike_price": -1, "ltp": 25010.0, "fp": 25085.0},
                {"symbol": "CE1", "strike_price": 24900, "option_type": "CE", "ltp": 190.0, "oi": 200000, "oich": 5000, "greeks": {"iv": 12.2}},
                {"symbol": "PE1", "strike_price": 24900, "option_type": "PE", "ltp": 75.0, "oi": 600000, "oich": 25000, "greeks": {"iv": 13.0}},
                {"symbol": "CE2", "strike_price": 25000, "option_type": "CE", "ltp": 125.0, "oi": 300000, "oich": 10000, "greeks": {"iv": 12.6}},
                {"symbol": "PE2", "strike_price": 25000, "option_type": "PE", "ltp": 112.0, "oi": 420000, "oich": 18000, "greeks": {"iv": 12.8}},
                {"symbol": "CE3", "strike_price": 25100, "option_type": "CE", "ltp": 70.0, "oi": 400000, "oich": 12000, "greeks": {"iv": 13.1}},
                {"symbol": "PE3", "strike_price": 25100, "option_type": "PE", "ltp": 170.0, "oi": 150000, "oich": 3000, "greeks": {"iv": 13.3}}
              ]
            }
        """.trimIndent()

        val snap = FyersMarketDataProvider.parseFyersOptionChainJson("NIFTY", fyersJson, lotSize = 65)
        assertNotNull(snap)
        snap!!
        assertTrue(snap.isLiveData)
        assertTrue(snap.asOfLabel.startsWith("FYERS LIVE"))
        assertEquals(25010.0, snap.spotPrice, 0.01)
        assertEquals(1.30, snap.pcr, 0.001)
        assertEquals(25100.0, snap.callWall, 0.01)
        assertEquals(24900.0, snap.putWall, 0.01)
        assertEquals(0.2998, snap.futuresBasisPct, 0.01)
        assertEquals(65, FnoCatalog.officialLotSize("NIFTY"))
        assertEquals(30, FnoCatalog.officialLotSize("BANKNIFTY"))
        assertEquals(150, FnoCatalog.officialLotSize("HAL"))
    }
}
