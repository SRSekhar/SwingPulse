package com.example.data.remote

import com.example.data.local.FnoSnapshot
import com.example.data.model.IndexTicker
import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem

sealed interface OptionChainResult {
    data class Success(val snapshot: FnoSnapshot) : OptionChainResult
    data class Error(val message: String) : OptionChainResult
}

/**
 * Clean plug-and-play market data feed contract.
 * Implemented by [FyersMarketDataProvider] (FYERS API v3) and [YahooSnapshotProvider]
 * (Yahoo OHLCV + real NSE public option chain endpoint).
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

    suspend fun fetchOptionChain(
        symbol: String,
        market: MarketUniverse
    ): OptionChainResult
}

/**
 * Default zero-API-key provider backed by Yahoo Finance OHLCV charts and
 * NSE India's public option chain JSON endpoint for NSE derivatives.
 */
class YahooSnapshotProvider : MarketDataProvider {
    override val providerName: String = "Yahoo OHLCV + NSE Option Chain"
    override val supportsLiveOptionChain: Boolean = true
    override val supportsFullUniverse: Boolean = false

    override suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = MarketDataService.refreshMarket(market, currentStocks, fallbackIndices)

    override suspend fun fetchOptionChain(
        symbol: String,
        market: MarketUniverse
    ): OptionChainResult = NseOptionChainService.fetchOptionChain(symbol, market)
}

/**
 * Primary zero-API-key provider: uses official NSE India MCP endpoints
 * (`nse-bhavcopy` + `cm-market`) for NSE equities, with automatic Yahoo Finance
 * fallback for any missing symbols/indices and for US markets.
 * F&O option chains continue using NseOptionChainService until Fyers/Kotak Neo is enabled.
 */
class NseMcpWithYahooFallbackProvider : MarketDataProvider {
    override val providerName: String = "NSE MCP (Primary) + Yahoo Fallback"
    override val supportsLiveOptionChain: Boolean = true
    override val supportsFullUniverse: Boolean = false

    override suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = when (market) {
        MarketUniverse.NSE -> NseMcpClient.refreshNseMarketWithFallback(currentStocks, fallbackIndices)
        MarketUniverse.US -> MarketDataService.refreshMarket(market, currentStocks, fallbackIndices)
    }

    override suspend fun fetchOptionChain(
        symbol: String,
        market: MarketUniverse
    ): OptionChainResult = NseOptionChainService.fetchOptionChain(symbol, market)
}
