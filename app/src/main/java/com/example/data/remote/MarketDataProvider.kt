package com.example.data.remote

import com.example.data.model.IndexTicker
import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem

/**
 * Clean plug-and-play market data feed contract.
 * Ready for FYERS API v3 integration next month (implement FyersMarketDataProvider
 * against this interface and swap in MainViewModel without changing UI screens).
 */
interface MarketDataProvider {
    val providerName: String
    val supportsLiveOptionChain: Boolean
    val supportsFullUniverse: Boolean

    suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary
}

/**
 * Active on-demand quote/candle provider backed by Yahoo Finance chart API.
 * Used until a live broker API (e.g., FYERS API v3) is connected.
 */
class YahooSnapshotProvider : MarketDataProvider {
    override val providerName: String = "Yahoo Finance (On-Demand)"
    override val supportsLiveOptionChain: Boolean = false
    override val supportsFullUniverse: Boolean = false

    override suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = MarketDataService.refreshMarket(market, currentStocks, fallbackIndices)
}
