package com.example

import com.example.data.local.MarketCatalog
import com.example.data.model.MarketUniverse
import com.example.data.model.ScannerCategory
import com.example.data.remote.MarketLensQueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketLensQueryEngineTest {

    @Test
    fun `validates syntax and rejects unknown fields or broken clauses`() {
        assertTrue(MarketLensQueryEngine.validate("").isValid)
        assertTrue(MarketLensQueryEngine.validate("PE < 30 AND ROE >= 15 AND EMA20 > EMA50").isValid)
        assertTrue(MarketLensQueryEngine.validate("DIVYIELD >= 1.5 OR PROMOTER >= 60").isValid)

        val unknownField = MarketLensQueryEngine.validate("FOOBAR > 10")
        assertFalse(unknownField.isValid)
        assertTrue(unknownField.error!!.contains("Unknown field"))

        val badClause = MarketLensQueryEngine.validate("PE < ")
        assertFalse(badClause.isValid)
    }

    @Test
    fun `evaluates AND and OR precedence and field-to-field comparisons`() {
        val hal = MarketCatalog.findStock("HAL")!!
        val hindunilvr = MarketCatalog.findStock("HINDUNILVR")!!

        // HAL: PE=36.4, DE=0.01, ROE=28.4, EMA20 > EMA50, RS=96
        assertTrue(MarketLensQueryEngine.matches(hal, "PE < 40 AND DE < 0.2 AND ROE >= 25"))
        assertTrue(MarketLensQueryEngine.matches(hal, "EMA20 > EMA50 AND PRICE > EMA20"))
        assertFalse(MarketLensQueryEngine.matches(hal, "PE < 20 AND RS >= 90"))
        // OR group lets second branch pass
        assertTrue(MarketLensQueryEngine.matches(hal, "PE < 20 OR PROMOTER >= 70"))

        // HINDUNILVR is Stage 4 (EMA20 < EMA50)
        assertFalse(MarketLensQueryEngine.matches(hindunilvr, "EMA20 > EMA50 AND PRICE > EMA20"))
    }

    @Test
    fun `MarketLens category ships 10 preset screens matched across NSE catalog`() {
        val presets = MarketCatalog.patternsForCategory(ScannerCategory.MARKETLENS)
        assertEquals(10, presets.size)
        val nse = MarketCatalog.stocksFor(MarketUniverse.NSE)
        presets.forEach { preset ->
            val hits = nse.count { stock -> stock.patterns.any { it.equals(preset, ignoreCase = true) } }
            assertTrue("Expected at least 1 NSE stock matching '$preset'", hits >= 1)
        }
    }

    @Test
    fun `exports valid CSV header and stock rows`() {
        val sample = listOf(MarketCatalog.findStock("HAL")!!, MarketCatalog.findStock("SBIN")!!)
        val csv = MarketLensQueryEngine.exportCsv(sample)
        val lines = csv.trim().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("Symbol,Name,Market,Sector,Price,"))
        assertTrue(lines[0].contains("PE,PB,ROE%,D/E,DivYield%,Promoter%"))
        assertTrue(lines[1].startsWith("HAL,\"Hindustan Aeronautics\",NSE"))
        assertTrue(lines[2].startsWith("SBIN,\"State Bank of India\",NSE"))
    }
}
