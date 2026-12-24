package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.MarketCatalog
import com.example.data.local.PreferencesRepository
import com.example.data.model.AuditVerdict
import com.example.data.model.BacktestResult
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.ScreenerFilter
import com.example.data.model.SectorRrgPoint
import com.example.data.model.StockItem
import com.example.data.model.TelegramMetaEntity
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TrackedSignalEntity
import com.example.data.model.TradeJournalEntity
import com.example.data.model.WatchlistEntity
import com.example.data.local.SignalDeduper
import com.example.data.local.SignalScorecardEngine
import com.example.data.remote.AiRepository
import com.example.data.remote.AppSignalGenerator
import com.example.data.remote.AttachmentPayload
import com.example.data.remote.AutonomousTelegramJobService
import com.example.data.remote.LiveSignalGrader
import com.example.data.remote.MultiAgentSignalDesk
import com.example.data.remote.SignalAlertNotifier
import com.example.data.remote.SignalParser
import com.example.data.remote.TelegramClient
import com.example.security.SecureVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "SwingPulseVM"
private const val NSE_AUTO_SCAN_INTERVAL_MS = 60_000L

sealed interface AiTextState {
    data object Idle : AiTextState
    data object Loading : AiTextState
    data class Streaming(val text: String) : AiTextState
    data class Success(val text: String) : AiTextState
    data class Error(val message: String) : AiTextState
}

sealed interface TelegramStatus {
    data object Disconnected : TelegramStatus
    data object Connecting : TelegramStatus
    data class Connected(val botUsername: String, val lastSyncLabel: String) : TelegramStatus
    data class Error(val message: String) : TelegramStatus
}

data class RiskCalcPrefill(
    val symbol: String = "",
    val entry: Double = 0.0,
    val stop: Double = 0.0,
    val target: Double = 0.0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val signalDao = db.signalDao()
    private val trackedSignalDao = db.trackedSignalDao()
    private val watchlistDao = db.watchlistDao()
    private val journalDao = db.journalDao()
    private val metaDao = db.telegramMetaDao()
    private val prefsRepo = PreferencesRepository(application)
    private val aiRepo = AiRepository()

    val preferences: StateFlow<AppPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    private val _prefsLoaded = MutableStateFlow(false)
    val prefsLoaded: StateFlow<Boolean> = _prefsLoaded.asStateFlow()

    // Security / Auth Lock state
    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _failedPinAttempts = MutableStateFlow(0)
    val failedPinAttempts: StateFlow<Int> = _failedPinAttempts.asStateFlow()

    private val _lockoutRemainingSec = MutableStateFlow(0)
    val lockoutRemainingSec: StateFlow<Int> = _lockoutRemainingSec.asStateFlow()

    private var lastBackgroundMillis: Long = 0L
    private var lockoutJob: Job? = null

    // Market Universe, Live Data & Breadth
    private val _selectedMarket = MutableStateFlow(MarketUniverse.NSE)
    val selectedMarket: StateFlow<MarketUniverse> = _selectedMarket.asStateFlow()

    private val _allStocks = MutableStateFlow(MarketCatalog.allStocks)
    val allStocks: StateFlow<List<StockItem>> = _allStocks.asStateFlow()
    private val _liveIndicesByMarket = MutableStateFlow<Map<MarketUniverse, Pair<List<com.example.data.model.IndexTicker>, String>>>(emptyMap())

    private val _isRefreshingLive = MutableStateFlow(false)
    val isRefreshingLive: StateFlow<Boolean> = _isRefreshingLive.asStateFlow()

    private val _liveFeedError = MutableStateFlow<String?>(null)
    val liveFeedError: StateFlow<String?> = _liveFeedError.asStateFlow()

    val breadthSnapshot: StateFlow<MarketBreadthSnapshot> = combine(
        _selectedMarket,
        _liveIndicesByMarket,
        _allStocks
    ) { m, liveMap, stocks ->
        val liveEntry = liveMap[m]
        MarketCatalog.computeLiveBreadth(
            market = m,
            stocks = stocks,
            liveIndices = liveEntry?.first,
            liveLabel = liveEntry?.second
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MarketCatalog.breadthSnapshot(MarketUniverse.NSE))

    val sectors: StateFlow<List<SectorRrgPoint>> = combine(_selectedMarket, _allStocks) { m, stocks ->
        MarketCatalog.computeLiveSectors(m, stocks)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MarketCatalog.sectors(MarketUniverse.NSE))

    // Screener & Watchlist
    private val _filter = MutableStateFlow(ScreenerFilter())
    val filter: StateFlow<ScreenerFilter> = _filter.asStateFlow()

    val watchlist: StateFlow<Set<String>> = watchlistDao.observeWatchlistSymbols()
        .combine(_selectedMarket) { list, _ -> list.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val filteredStocks: StateFlow<List<StockItem>> = combine(
        _selectedMarket,
        _filter,
        watchlistDao.observeWatchlistSymbols(),
        _allStocks
    ) { market, f, watch, allStocks ->
        val watchSet = watch.toSet()
        allStocks.filter { it.market == market }.filter { stock ->
            val matchesQuery = f.query.isBlank() ||
                stock.symbol.contains(f.query, ignoreCase = true) ||
                stock.name.contains(f.query, ignoreCase = true) ||
                stock.sector.contains(f.query, ignoreCase = true)
            val matchesPatterns = f.selectedPatterns.isEmpty() ||
                f.selectedPatterns.all { req -> stock.patterns.any { it.equals(req, ignoreCase = true) } }
            val matchesRs = stock.rsRating in f.minRsRating..f.maxRsRating
            val matchesSei = stock.seiScore >= f.minSeiScore
            val matchesRsi = stock.rsi14 in f.minRsi..f.maxRsi
            val matchesMfi = stock.mfi14 >= f.minMfi
            val matchesTurnover = stock.avgTurnoverCr >= f.minTurnoverCr
            val matchesMinervini = !f.minerviniOnly || stock.passesMinervini8
            val matchesStage = f.stages.isEmpty() || stock.stage in f.stages
            val matchesDist = kotlin.math.abs(stock.distanceFrom52wHighPct) <= f.maxDistanceFromHighPct
            val matchesVol = stock.volumeRatio >= f.minVolumeRatio
            val matchesEps = stock.epsGrowthYoY >= f.minEpsGrowthPct
            val matchesSector = f.selectedSector == null || stock.sector.equals(f.selectedSector, ignoreCase = true)
            val matchesWatch = !f.watchlistOnly || stock.symbol in watchSet
            val matchesFormula = f.formulaQuery.isBlank() ||
                com.example.data.remote.MarketLensQueryEngine.matches(stock, f.formulaQuery)

            matchesQuery && matchesPatterns && matchesRs && matchesSei &&
                matchesRsi && matchesMfi && matchesTurnover && matchesMinervini &&
                matchesStage && matchesDist && matchesVol && matchesEps && matchesSector &&
                matchesWatch && matchesFormula
        }.sortedByDescending { it.seiScore }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MarketCatalog.stocksFor(MarketUniverse.NSE))

    // Selected Stock Detail & Compare & Tools handoff
    private val _selectedStock = MutableStateFlow<StockItem?>(null)
    val selectedStock: StateFlow<StockItem?> = _selectedStock.asStateFlow()

    private val _riskPrefill = MutableStateFlow(RiskCalcPrefill())
    val riskPrefill: StateFlow<RiskCalcPrefill> = _riskPrefill.asStateFlow()

    private val _compareLeftSymbol = MutableStateFlow("HAL")
    val compareLeftSymbol: StateFlow<String> = _compareLeftSymbol.asStateFlow()

    private val _compareRightSymbol = MutableStateFlow("DIXON")
    val compareRightSymbol: StateFlow<String> = _compareRightSymbol.asStateFlow()

    // Market data provider (NSE MCP primary + Yahoo fallback; swappable to Fyers/Kotak Neo later)
    private val marketDataProvider: com.example.data.remote.MarketDataProvider =
        com.example.data.remote.NseMcpWithYahooFallbackProvider()

    // Live F&O Option Chain state (never silently falls back to static fixtures)
    private val _fnoSnapshots = MutableStateFlow<List<com.example.data.local.FnoSnapshot>>(emptyList())
    val fnoSnapshots: StateFlow<List<com.example.data.local.FnoSnapshot>> = _fnoSnapshots.asStateFlow()

    private val _isFnoLoading = MutableStateFlow(false)
    val isFnoLoading: StateFlow<Boolean> = _isFnoLoading.asStateFlow()

    private val _fnoError = MutableStateFlow<String?>(null)
    val fnoError: StateFlow<String?> = _fnoError.asStateFlow()
    private var lastFnoMarketLoaded: MarketUniverse? = null

    // Backtest (real bar-by-bar OHLCV historical execution)
    private val _selectedStrategy = MutableStateFlow(MarketCatalog.strategyNames.first())
    val selectedStrategy: StateFlow<String> = _selectedStrategy.asStateFlow()

    private val _lookbackYears = MutableStateFlow(3)
    val lookbackYears: StateFlow<Int> = _lookbackYears.asStateFlow()

    private val _isBacktestLoading = MutableStateFlow(false)
    val isBacktestLoading: StateFlow<Boolean> = _isBacktestLoading.asStateFlow()

    private val _historyCache = MutableStateFlow<Map<String, Map<String, List<com.example.data.model.Candle>>>>(emptyMap())
    private val _backtestFetchError = MutableStateFlow<String?>(null)

    val backtestComparisons: StateFlow<List<BacktestResult>> = combine(
        _selectedMarket,
        _lookbackYears,
        _historyCache,
        _backtestFetchError
    ) { market, years, cache, fetchErr ->
        val key = "${market.name}_$years"
        val candles = cache[key]
        if (!candles.isNullOrEmpty()) {
            MarketCatalog.strategyNames.map { strat ->
                com.example.data.remote.HistoricalBacktestEngine.run(strat, years, candles)
            }
        } else {
            val reason = fetchErr ?: "Tap Run Real Backtest to load ${years}Y daily OHLCV candles from Yahoo Finance."
            MarketCatalog.strategyNames.map { strat ->
                com.example.data.remote.HistoricalBacktestEngine.emptyError(strat, years, reason)
            }
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        MarketCatalog.strategyNames.map {
            com.example.data.remote.HistoricalBacktestEngine.emptyError(
                it,
                3,
                "Tap Run Real Backtest to load 3Y daily OHLCV candles from Yahoo Finance."
            )
        }
    )

    val backtestResult: StateFlow<BacktestResult> = combine(_selectedStrategy, backtestComparisons) { s, list ->
        list.firstOrNull { it.strategyName == s } ?: list.first()
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        com.example.data.remote.HistoricalBacktestEngine.emptyError(
            MarketCatalog.strategyNames.first(),
            3,
            "Tap Run Real Backtest to load 3Y daily OHLCV candles from Yahoo Finance."
        )
    )

    // AI States
    private val _marketBriefState = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val marketBriefState: StateFlow<AiTextState> = _marketBriefState.asStateFlow()

    private val _rotationBriefState = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val rotationBriefState: StateFlow<AiTextState> = _rotationBriefState.asStateFlow()

    private val _stockAiState = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val stockAiState: StateFlow<AiTextState> = _stockAiState.asStateFlow()

    private val _aiScreenerStatus = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val aiScreenerStatus: StateFlow<AiTextState> = _aiScreenerStatus.asStateFlow()

    // Telegram & Signals
    val signals: StateFlow<List<TelegramSignalEntity>> = signalDao.observeAllSignals()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val unreadSignalCount: StateFlow<Int> = signalDao.observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val _telegramStatus = MutableStateFlow<TelegramStatus>(TelegramStatus.Disconnected)
    val telegramStatus: StateFlow<TelegramStatus> = _telegramStatus.asStateFlow()

    private val _isAuditingSignal = MutableStateFlow(false)
    val isAuditingSignal: StateFlow<Boolean> = _isAuditingSignal.asStateFlow()

    private val _signalAuditError = MutableStateFlow<String?>(null)
    val signalAuditError: StateFlow<String?> = _signalAuditError.asStateFlow()

    private var pollingJob: Job? = null
    private var nseAutoScanJob: Job? = null
    private val isSyncingTelegram = java.util.concurrent.atomic.AtomicBoolean(false)
    private val isScanningNse = java.util.concurrent.atomic.AtomicBoolean(false)
    private var isAppInForeground: Boolean = true
    private var hasRunClosedMarketScanThisSession: Boolean = false
    private var lastAutoGradeMillis: Long = 0L

    // Trade Journal
    val journalTrades: StateFlow<List<TradeJournalEntity>> = journalDao.observeAllTrades()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Live Signal Tracking & 6-Month Scorecard
    val trackedSignals: StateFlow<List<TrackedSignalEntity>> = trackedSignalDao.observeAllTrackedSignals()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _isGradingSignals = MutableStateFlow(false)
    val isGradingSignals: StateFlow<Boolean> = _isGradingSignals.asStateFlow()

    val scorecardSummary: StateFlow<SignalScorecardEngine.ScorecardSummary> = combine(
        trackedSignals,
        preferences,
        backtestComparisons
    ) { tracked, prefs, btList ->
        val btMap = btList.associateBy { it.strategyName }
        SignalScorecardEngine.compute(
            signals = tracked,
            trackingStartedAtMillis = prefs.trackingStartedAtMillis,
            historicalByStrategy = btMap
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        SignalScorecardEngine.compute(emptyList(), 0L, emptyMap())
    )

    // Global transient toast/banner feedback
    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    init {
        SignalAlertNotifier.ensureChannel(application)
        viewModelScope.launch {
            val firstPrefs = prefsRepo.preferencesFlow.first()
            _prefsLoaded.value = true
            if (firstPrefs.hasTelegramToken) {
                val restoredName = firstPrefs.lastTelegramBotUsername.ifBlank { "Telegram Bot" }
                _telegramStatus.value = TelegramStatus.Connected(
                    botUsername = restoredName,
                    lastSyncLabel = firstPrefs.lastAutonomousSyncLabel
                )
                if (firstPrefs.telegramAutoPoll) {
                    startTelegramPolling()
                }
            }
            if (AutonomousTelegramJobService.shouldSchedule(firstPrefs)) {
                AutonomousTelegramJobService.scheduleIfNeeded(
                    context = getApplication(),
                    wifiOnly = firstPrefs.wifiOnlySync
                )
            }
            if (firstPrefs.autoGenerateSignals || firstPrefs.autoGenerateFnoSignals) {
                startNseAutoScanner()
            }
            cleanupDuplicateSignalsSafely()
            maybeAutoGradePendingSignals()
        }
        viewModelScope.launch {
            preferences.collect { prefs ->
                if (AutonomousTelegramJobService.shouldSchedule(prefs)) {
                    AutonomousTelegramJobService.scheduleIfNeeded(
                        context = getApplication(),
                        wifiOnly = prefs.wifiOnlySync
                    )
                }
                if (prefs.hasTelegramToken && prefs.telegramAutoPoll && pollingJob?.isActive != true) {
                    startTelegramPolling()
                } else if ((!prefs.hasTelegramToken || !prefs.telegramAutoPoll) && pollingJob?.isActive == true) {
                    stopTelegramPolling()
                }
                val wantNseAuto = (prefs.autoGenerateSignals || prefs.autoGenerateFnoSignals) && isAppInForeground
                if (wantNseAuto && nseAutoScanJob?.isActive != true) {
                    startNseAutoScanner()
                } else if (!wantNseAuto && nseAutoScanJob?.isActive == true) {
                    stopNseAutoScanner()
                }
            }
        }
    }

    private suspend fun cleanupDuplicateSignalsSafely() {
        try {
            val all = signalDao.getAllSignalsSnapshot()
            val dupIds = SignalDeduper.findDuplicateIds(all)
            if (dupIds.isNotEmpty()) {
                val removed = signalDao.deleteSignalsByIds(dupIds)
                Log.i(TAG, "Cleaned up $removed duplicate signal(s)")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Duplicate cleanup skipped: ${e.javaClass.simpleName}")
        }
    }

    private fun maybeAutoGradePendingSignals(minIntervalMs: Long = 60L * 60L * 1000L) {
        val now = System.currentTimeMillis()
        if (_isGradingSignals.value) return
        if (lastAutoGradeMillis > 0L && (now - lastAutoGradeMillis) < minIntervalMs) return
        viewModelScope.launch {
            val pending = runCatching { trackedSignalDao.getPendingSignals() }.getOrDefault(emptyList())
            if (pending.isEmpty()) return@launch
            lastAutoGradeMillis = now
            _isGradingSignals.value = true
            try {
                LiveSignalGrader.gradePendingSignals(getApplication(), nowMillis = now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto EOD grading skipped: ${e.javaClass.simpleName}")
            } finally {
                _isGradingSignals.value = false
            }
        }
    }

    fun consumeUserMessage() {
        _userMessage.value = null
    }

    private fun postMessage(msg: String) {
        _userMessage.value = msg
    }

    // ---- Auth & Security ----
    fun setupPin(pin: String) {
        viewModelScope.launch {
            prefsRepo.savePin(pin)
            _failedPinAttempts.value = 0
            _isUnlocked.value = true
            postMessage("PIN vault configured and secured with PBKDF2.")
        }
    }

    fun verifyPin(pin: String): Boolean {
        if (_lockoutRemainingSec.value > 0) return false
        val prefs = preferences.value
        val ok = SecureVault.verifyPin(pin, prefs.pinHash, prefs.pinSalt)
        if (ok) {
            _failedPinAttempts.value = 0
            _isUnlocked.value = true
        } else {
            val attempts = _failedPinAttempts.value + 1
            _failedPinAttempts.value = attempts
            if (attempts >= 5) {
                startPinLockout(30)
            }
        }
        return ok
    }

    private fun startPinLockout(seconds: Int) {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _lockoutRemainingSec.value = remaining
                delay(1000L)
            }
            _lockoutRemainingSec.value = 0
            _failedPinAttempts.value = 0
        }
    }

    fun unlockWithBiometric() {
        _failedPinAttempts.value = 0
        _isUnlocked.value = true
    }

    fun lockNow() {
        _isUnlocked.value = false
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        lastBackgroundMillis = System.currentTimeMillis()
        stopNseAutoScanner()
    }

    fun onAppForegrounded() {
        isAppInForeground = true
        val prefs = preferences.value
        if (AutonomousTelegramJobService.shouldSchedule(prefs)) {
            AutonomousTelegramJobService.scheduleIfNeeded(
                context = getApplication(),
                wifiOnly = prefs.wifiOnlySync
            )
        }
        if (prefs.hasTelegramToken && prefs.telegramAutoPoll) {
            if (pollingJob?.isActive != true) {
                startTelegramPolling()
            } else {
                viewModelScope.launch { syncTelegramInternal() }
            }
        }
        if (prefs.autoGenerateSignals || prefs.autoGenerateFnoSignals) {
            if (nseAutoScanJob?.isActive != true) {
                startNseAutoScanner()
            } else {
                viewModelScope.launch { runNseAutoScanOnce(force = false) }
            }
        }
        maybeAutoGradePendingSignals()
        if (!_isUnlocked.value) return
        val timeoutSec = prefs.autoLockSeconds
        if (timeoutSec >= 0 && lastBackgroundMillis > 0L) {
            val elapsedSec = (System.currentTimeMillis() - lastBackgroundMillis) / 1000L
            if (elapsedSec >= timeoutSec) {
                _isUnlocked.value = false
            }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBiometricEnabled(enabled) }
    }

    fun setAutoLockSeconds(seconds: Int) {
        viewModelScope.launch { prefsRepo.setAutoLockSeconds(seconds) }
    }

    fun changePin(newPin: String) {
        viewModelScope.launch {
            prefsRepo.savePin(newPin)
            postMessage("Security PIN updated.")
        }
    }

    // ---- Market & Screener ----
    fun selectMarket(market: MarketUniverse) {
        _selectedMarket.value = market
        _filter.value = _filter.value.copy(selectedSector = null)
        _marketBriefState.value = AiTextState.Idle
        _rotationBriefState.value = AiTextState.Idle
        _liveFeedError.value = null
        val marketStocks = _allStocks.value.filter { it.market == market }
        if (marketStocks.size >= 2) {
            _compareLeftSymbol.value = marketStocks[0].symbol
            _compareRightSymbol.value = marketStocks[1].symbol
        }
    }

    fun refreshLiveMarketData() {
        if (_isRefreshingLive.value) return
        val market = _selectedMarket.value
        viewModelScope.launch {
            _isRefreshingLive.value = true
            _liveFeedError.value = null
            try {
                val marketStocks = _allStocks.value.filter { it.market == market }
                val summary = marketDataProvider.refreshMarket(
                    market = market,
                    currentStocks = marketStocks,
                    fallbackIndices = MarketCatalog.breadthSnapshot(market).indices
                )
                val updatedMap = summary.updatedStocks.associateBy { it.symbol }
                _allStocks.value = _allStocks.value.map { updatedMap[it.symbol] ?: it }
                val nextIndices = _liveIndicesByMarket.value.toMutableMap()
                nextIndices[market] = summary.updatedIndices to summary.updatedAtLabel
                _liveIndicesByMarket.value = nextIndices
                _selectedStock.value?.let { sel ->
                    updatedMap[sel.symbol]?.let { _selectedStock.value = it }
                }
                val firedCount = evaluateAndNotifyPriceAlerts(_allStocks.value)
                if (summary.errorNote != null) {
                    _liveFeedError.value = summary.errorNote
                    postMessage("Live feed unreachable — showing EOD snapshot.")
                } else if (firedCount > 0) {
                    postMessage("Refreshed ${summary.liveCount}/${summary.totalAttempted} quotes • $firedCount alert(s) triggered!")
                } else {
                    postMessage("Refreshed ${summary.liveCount}/${summary.totalAttempted} live quotes (${market.label}).")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live quote refresh failed", e)
                _liveFeedError.value = "Live refresh failed: ${e.localizedMessage ?: "network error"}."
            } finally {
                _isRefreshingLive.value = false
            }
        }
    }

    fun updateFilter(transform: (ScreenerFilter) -> ScreenerFilter) {
        _filter.value = transform(_filter.value)
    }

    fun togglePatternFilter(pattern: String) {
        updateFilter { current ->
            val updated = current.selectedPatterns.toMutableSet()
            if (!updated.add(pattern)) updated.remove(pattern)
            current.copy(selectedPatterns = updated)
        }
    }

    fun resetFilters() {
        _filter.value = ScreenerFilter()
        _aiScreenerStatus.value = AiTextState.Idle
    }

    fun filterBySector(sectorName: String) {
        _filter.value = ScreenerFilter(selectedSector = sectorName)
    }

    fun toggleWatchlist(symbol: String) {
        viewModelScope.launch {
            if (symbol in watchlist.value) {
                watchlistDao.removeSymbol(symbol)
                postMessage("Removed $symbol from watchlist")
            } else {
                watchlistDao.addSymbol(WatchlistEntity(symbol))
                postMessage("Added $symbol to watchlist")
            }
        }
    }

    fun openStockDetail(stock: StockItem) {
        _selectedStock.value = stock
        _stockAiState.value = AiTextState.Idle
    }

    fun closeStockDetail() {
        _selectedStock.value = null
    }

    fun prefillRiskCalculator(stock: StockItem) {
        _riskPrefill.value = RiskCalcPrefill(
            symbol = stock.symbol,
            entry = stock.pivotPrice,
            stop = stock.stopLossSuggestion,
            target = stock.targetSuggestion
        )
    }

    fun prefillRiskCalculatorFromSignal(signal: TelegramSignalEntity) {
        _riskPrefill.value = RiskCalcPrefill(
            symbol = signal.symbol,
            entry = signal.entryPrice,
            stop = signal.stopLoss,
            target = signal.target1
        )
    }

    fun prefillCompare(symbol: String) {
        val currentLeft = _compareLeftSymbol.value
        if (currentLeft != symbol) {
            _compareRightSymbol.value = currentLeft
            _compareLeftSymbol.value = symbol
        }
    }

    fun setCompareSymbols(left: String, right: String) {
        _compareLeftSymbol.value = left
        _compareRightSymbol.value = right
    }

    fun setBacktestParams(strategy: String, years: Int) {
        val yearsChanged = _lookbackYears.value != years
        _selectedStrategy.value = strategy
        _lookbackYears.value = years
        if (yearsChanged) {
            refreshBacktestHistory(forceRefresh = false)
        }
    }

    fun refreshBacktestHistory(forceRefresh: Boolean = false) {
        val market = _selectedMarket.value
        val years = _lookbackYears.value
        val key = "${market.name}_$years"
        if (!forceRefresh && _historyCache.value.containsKey(key)) return
        if (_isBacktestLoading.value) return

        viewModelScope.launch {
            _isBacktestLoading.value = true
            _backtestFetchError.value = null
            try {
                val symbols = MarketCatalog.stocksFor(market).map { it.symbol }
                val fetched = if (market == MarketUniverse.NSE) {
                    val mcpHistory = runCatching {
                        com.example.data.remote.NseMcpClient.fetchUniverseHistory(symbols, years)
                    }.getOrDefault(emptyMap())
                    val missing = symbols.filterNot { it in mcpHistory }
                    val yahooHistory = if (missing.isNotEmpty()) {
                        com.example.data.remote.MarketDataService.fetchUniverseHistory(
                            market = market,
                            symbols = missing,
                            lookbackYears = years
                        )
                    } else emptyMap()
                    mcpHistory + yahooHistory
                } else {
                    com.example.data.remote.MarketDataService.fetchUniverseHistory(
                        market = market,
                        symbols = symbols,
                        lookbackYears = years
                    )
                }
                if (fetched.isEmpty()) {
                    _backtestFetchError.value =
                        "Could not fetch ${years}Y historical OHLCV candles from NSE MCP or Yahoo Finance (network/firewall blocked). No simulated numbers shown."
                } else {
                    _historyCache.value = _historyCache.value + (key to fetched)
                    val feedLabel = if (market == MarketUniverse.NSE) "NSE MCP/Yahoo" else "Yahoo"
                    postMessage("Backtested on real ${years}Y $feedLabel candles (${fetched.size}/${symbols.size} ${market.label} stocks)")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _backtestFetchError.value = "Historical data fetch failed (${e.javaClass.simpleName})."
            } finally {
                _isBacktestLoading.value = false
            }
        }
    }

    fun refreshLiveOptionChains(forceRefresh: Boolean = false) {
        val market = _selectedMarket.value
        val existing = _fnoSnapshots.value
        val newestMs = existing.maxOfOrNull { it.fetchedAtMillis } ?: 0L
        val isFresh = newestMs > 0L && (System.currentTimeMillis() - newestMs) < 5L * 60L * 1000L
        if (!forceRefresh && lastFnoMarketLoaded == market && existing.isNotEmpty() && isFresh) return
        if (_isFnoLoading.value) return

        viewModelScope.launch {
            _isFnoLoading.value = true
            _fnoError.value = null
            try {
                val symbols = com.example.data.local.FnoCatalog.trackedSymbolsFor(market)
                val loaded = mutableListOf<com.example.data.local.FnoSnapshot>()
                val errors = mutableListOf<String>()
                for (sym in symbols) {
                    when (val res = marketDataProvider.fetchOptionChain(sym, market)) {
                        is com.example.data.remote.OptionChainResult.Success -> loaded.add(res.snapshot)
                        is com.example.data.remote.OptionChainResult.Error -> errors.add("$sym: ${res.message}")
                    }
                }
                _fnoSnapshots.value = loaded
                lastFnoMarketLoaded = if (loaded.isNotEmpty()) market else null
                _fnoError.value = when {
                    loaded.isEmpty() -> "F&O data unavailable — ${errors.firstOrNull() ?: "No live option chain for ${market.label}."}"
                    errors.isNotEmpty() -> "F&O data partially unavailable (${loaded.size}/${symbols.size}): ${errors.first()}"
                    else -> null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fnoSnapshots.value = emptyList()
                _fnoError.value = "F&O data unavailable — request failed (${e.javaClass.simpleName})."
            } finally {
                _isFnoLoading.value = false
            }
        }
    }

    // ---- AI Features (Firebase AI Logic) ----
    fun runAiScreener(naturalQuery: String) {
        if (naturalQuery.isBlank()) return
        viewModelScope.launch {
            _aiScreenerStatus.value = AiTextState.Loading
            try {
                val sectorNames = sectors.value.map { it.name }
                val (parsedFilter, explanation) = aiRepo.parseAiScreener(
                    naturalQuery = naturalQuery,
                    allowedPatterns = MarketCatalog.allPatternTags,
                    availableSectors = sectorNames
                )
                _filter.value = parsedFilter
                _aiScreenerStatus.value = AiTextState.Success(explanation)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI Screener timed out", e)
                _aiScreenerStatus.value = AiTextState.Error("AI Screener timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Screener failed", e)
                _aiScreenerStatus.value = AiTextState.Error(e.localizedMessage ?: "AI Screener failed.")
            }
        }
    }

    fun generateMarketPulseBrief() {
        viewModelScope.launch {
            _marketBriefState.value = AiTextState.Loading
            try {
                val final = aiRepo.streamMarketPulseBrief(
                    breadth = breadthSnapshot.value,
                    topSectors = sectors.value.sortedByDescending { it.return1M }
                ) { partial ->
                    _marketBriefState.value = AiTextState.Streaming(partial)
                }
                _marketBriefState.value = if (final.isNotBlank()) AiTextState.Success(final)
                else AiTextState.Error("Empty response from AI.")
            } catch (e: TimeoutCancellationException) {
                _marketBriefState.value = AiTextState.Error("Request timed out. Retry shortly.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Market brief error", e)
                _marketBriefState.value = AiTextState.Error(e.localizedMessage ?: "Could not generate brief.")
            }
        }
    }

    fun generateRotationBrief() {
        viewModelScope.launch {
            _rotationBriefState.value = AiTextState.Loading
            try {
                val final = aiRepo.streamRotationBrief(
                    sectors = sectors.value,
                    market = _selectedMarket.value
                ) { partial ->
                    _rotationBriefState.value = AiTextState.Streaming(partial)
                }
                _rotationBriefState.value = if (final.isNotBlank()) AiTextState.Success(final)
                else AiTextState.Error("Empty response from AI.")
            } catch (e: TimeoutCancellationException) {
                _rotationBriefState.value = AiTextState.Error("Request timed out. Retry shortly.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Rotation brief error", e)
                _rotationBriefState.value = AiTextState.Error(e.localizedMessage ?: "Could not analyze rotation.")
            }
        }
    }

    fun askAiAboutStock(stock: StockItem, question: String) {
        if (question.isBlank()) return
        viewModelScope.launch {
            _stockAiState.value = AiTextState.Loading
            try {
                val liveEntry = _liveIndicesByMarket.value[stock.market]
                val final = aiRepo.streamStockResearch(
                    stock = stock,
                    question = question,
                    breadth = MarketCatalog.computeLiveBreadth(
                        market = stock.market,
                        stocks = _allStocks.value,
                        liveIndices = liveEntry?.first,
                        liveLabel = liveEntry?.second
                    )
                ) { partial ->
                    _stockAiState.value = AiTextState.Streaming(partial)
                }
                _stockAiState.value = if (final.isNotBlank()) AiTextState.Success(final)
                else AiTextState.Error("Empty response from AI.")
            } catch (e: TimeoutCancellationException) {
                _stockAiState.value = AiTextState.Error("Request timed out. Retry shortly.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask AI stock error", e)
                _stockAiState.value = AiTextState.Error(e.localizedMessage ?: "Failed to analyze ${stock.symbol}.")
            }
        }
    }

    // ---- Telegram Connection, Polling & Signal Auditing ----
    fun saveAndVerifyTelegram(token: String, chatIdFilter: String, autoPoll: Boolean, pollIntervalSec: Int) {
        viewModelScope.launch {
            val cleanToken = TelegramClient.normalizeToken(token)
            if (cleanToken.isBlank()) {
                prefsRepo.saveTelegramConfig("", chatIdFilter, false, pollIntervalSec)
                stopTelegramPolling()
                _telegramStatus.value = TelegramStatus.Disconnected
                postMessage("Telegram configuration cleared.")
                return@launch
            }
            if (!TelegramClient.isValidTokenFormat(cleanToken)) {
                _telegramStatus.value = TelegramStatus.Error("Invalid bot token format. Expected 123456:ABC-DEF...")
                return@launch
            }

            _telegramStatus.value = TelegramStatus.Connecting
            try {
                val me = TelegramClient.getMe(cleanToken)
                if (me.ok && me.result != null) {
                    prefsRepo.saveTelegramConfig(cleanToken, chatIdFilter, autoPoll, pollIntervalSec)
                    val name = me.result.username?.let { "@$it" } ?: me.result.firstName.orEmpty()
                    prefsRepo.setLastTelegramBotUsername(name)
                    _telegramStatus.value = TelegramStatus.Connected(name, "Verified just now")
                    if (preferences.value.autonomousBackgroundSync) {
                        AutonomousTelegramJobService.schedule(getApplication(), wifiOnly = preferences.value.wifiOnlySync)
                    }
                    postMessage("Connected to Telegram bot $name")
                    if (autoPoll) {
                        startTelegramPolling(tokenOverride = cleanToken, chatIdFilterOverride = chatIdFilter)
                    } else {
                        syncTelegramInternal(tokenOverride = cleanToken, chatIdFilterOverride = chatIdFilter)
                    }
                } else {
                    _telegramStatus.value = TelegramStatus.Error(me.description ?: "Telegram rejected token.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Telegram verification failed: ${e.javaClass.simpleName}")
                _telegramStatus.value = TelegramStatus.Error(
                    TelegramClient.describeError(e, prefix = "Telegram verification failed")
                )
            }
        }
    }

    fun toggleTelegramAutoPoll(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setTelegramAutoPoll(enabled) }
    }

    fun toggleAutonomousBackgroundSync(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutonomousBackgroundSync(enabled)
            val app = getApplication<Application>()
            val wifiOnly = preferences.value.wifiOnlySync
            if (enabled) {
                val ok = AutonomousTelegramJobService.schedule(app, wifiOnly = wifiOnly)
                val netLabel = if (wifiOnly) "Wi-Fi only" else "Wi-Fi + Mobile"
                val msg = if (ok) "24x7 background sync scheduled (~15 min • $netLabel)" else "Unable to schedule background sync"
                prefsRepo.setLastAutonomousSyncLabel(if (ok) "Scheduled • $netLabel" else "Schedule failed")
                postMessage(msg)
            } else {
                val keepForNse = preferences.value.autoGenerateSignals || preferences.value.autoGenerateFnoSignals
                if (!keepForNse) {
                    AutonomousTelegramJobService.cancel(app)
                    prefsRepo.setLastAutonomousSyncLabel("Paused")
                }
                postMessage(
                    if (keepForNse) "Telegram BG sync paused (NSE 15m BG still active)."
                    else "Background sync paused."
                )
            }
        }
    }

    fun toggleWifiOnlySync(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setWifiOnlySync(enabled)
            val app = getApplication<Application>()
            if (AutonomousTelegramJobService.shouldSchedule(preferences.value)) {
                AutonomousTelegramJobService.schedule(app, wifiOnly = enabled)
            }
            val label = if (enabled) "Wi-Fi only active (mobile data protected)" else "Mobile data allowed for sync & files"
            prefsRepo.setLastAutonomousSyncLabel(if (enabled) "Mode: Wi-Fi only" else "Mode: Wi-Fi + Mobile")
            postMessage(label)
        }
    }

    fun toggleAnalyzeAttachments(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAnalyzeAttachments(enabled)
            postMessage(if (enabled) "PDF, CSV/TXT & chart OCR enabled" else "Attachment analysis paused")
        }
    }

    fun toggleAutoGenerateSignals(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoGenerateSignals(enabled)
            val app = getApplication<Application>()
            if (enabled) {
                AutonomousTelegramJobService.scheduleIfNeeded(app, wifiOnly = preferences.value.wifiOnlySync)
                startNseAutoScanner(forceImmediate = true)
                postMessage("NSE Stock auto-scan ON (every 1m live • 15m BG)")
            } else {
                val nextPrefs = preferences.value.copy(autoGenerateSignals = false)
                if (!AutonomousTelegramJobService.shouldSchedule(nextPrefs)) {
                    AutonomousTelegramJobService.cancel(app)
                }
                postMessage("Auto-generate stocks paused (manual button still active)")
            }
        }
    }

    fun setSignalRetentionCap(cap: Int) {
        viewModelScope.launch {
            prefsRepo.setSignalRetentionCap(cap)
            if (cap > 0) {
                val removed = signalDao.pruneOldReadSignals(cap)
                postMessage(
                    if (removed > 0) "Signal cap set to $cap • pruned $removed old read signal(s)"
                    else "Signal cap set to $cap (unread signals always kept)"
                )
            } else {
                postMessage("Signal retention set to Unlimited")
            }
        }
    }

    fun pruneOldReadSignalsNow() {
        viewModelScope.launch {
            val cap = preferences.value.signalRetentionCap.takeIf { it > 0 } ?: 200
            val removed = signalDao.pruneOldReadSignals(cap)
            postMessage(
                if (removed > 0) "Pruned $removed old read signal(s)"
                else "Feed is already lean (under $cap signals)"
            )
        }
    }

    fun generateAppSignalsNow() {
        viewModelScope.launch {
            _isAuditingSignal.value = true
            _signalAuditError.value = null
            try {
                val market = _selectedMarket.value
                var currentPool = _allStocks.value
                if (currentPool.none { it.market == market && it.isLiveData }) {
                    val summary = marketDataProvider.refreshMarket(
                        market = market,
                        currentStocks = currentPool.filter { it.market == market },
                        fallbackIndices = MarketCatalog.breadthSnapshot(market).indices
                    )
                    val updatedMap = summary.updatedStocks.associateBy { it.symbol }
                    currentPool = currentPool.map { updatedMap[it.symbol] ?: it }
                    _allStocks.value = currentPool
                    val nextIndices = _liveIndicesByMarket.value.toMutableMap()
                    nextIndices[market] = summary.updatedIndices to summary.updatedAtLabel
                    _liveIndicesByMarket.value = nextIndices
                }
                val (count, note) = AppSignalGenerator.generateAndPersistSignals(
                    context = getApplication(),
                    market = market,
                    prefs = preferences.value,
                    maxCount = 5,
                    aiRepo = aiRepo,
                    useAiEnrichment = true,
                    stocksOverride = currentPool
                )
                if (!note.isNullOrBlank()) _signalAuditError.value = note
                if (count > 0) {
                    prefsRepo.setLastAutonomousSyncLabel("Generated $count complete ${market.label} setup(s)")
                    postMessage("Generated $count complete ${market.label} signal(s) from live quotes!")
                } else if (!note.isNullOrBlank()) {
                    postMessage(note)
                } else {
                    postMessage("Today's top ${market.label} signals are already in your feed.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _signalAuditError.value = "Signal generator failed: ${e.javaClass.simpleName}"
            } finally {
                _isAuditingSignal.value = false
            }
        }
    }

    fun toggleAutoGenerateFnoSignals(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoGenerateFnoSignals(enabled)
            val app = getApplication<Application>()
            if (enabled) {
                AutonomousTelegramJobService.scheduleIfNeeded(app, wifiOnly = preferences.value.wifiOnlySync)
                startNseAutoScanner(forceImmediate = true)
                postMessage("APEX F&O auto-scan ON (every 1m live • 15m BG)")
            } else {
                val nextPrefs = preferences.value.copy(autoGenerateFnoSignals = false)
                if (!AutonomousTelegramJobService.shouldSchedule(nextPrefs)) {
                    AutonomousTelegramJobService.cancel(app)
                }
                postMessage("Auto-generate F&O paused (manual button still active)")
            }
        }
    }

    fun gradeTrackedSignalsNow() {
        if (_isGradingSignals.value) return
        viewModelScope.launch {
            _isGradingSignals.value = true
            try {
                val report = LiveSignalGrader.gradePendingSignals(getApplication())
                val msg = when {
                    report.pendingChecked == 0 -> "No open pending signals to grade right now."
                    report.newlyGraded > 0 -> "Graded ${report.newlyGraded} signal(s) • ${report.stillPending} still pending (${report.dataGaps} gap)"
                    !report.fetchErrorNote.isNullOrBlank() -> "Checked ${report.pendingChecked} open signal(s) — ${report.fetchErrorNote}"
                    else -> "Checked ${report.pendingChecked} open signal(s) — all still within holding window."
                }
                postMessage(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Signal grading failed: ${e.javaClass.simpleName}")
                postMessage("Live grading failed (${e.javaClass.simpleName}). Will retry automatically.")
            } finally {
                _isGradingSignals.value = false
            }
        }
    }

    fun generateFnoSignalsNow() {
        viewModelScope.launch {
            _isAuditingSignal.value = true
            _signalAuditError.value = null
            try {
                val market = _selectedMarket.value
                val (count, note) = com.example.data.remote.FnoSignalGenerator.generateAndPersistFnoSignals(
                    context = getApplication(),
                    market = market,
                    prefs = preferences.value,
                    maxCount = 4,
                    provider = marketDataProvider
                )
                if (!note.isNullOrBlank()) _signalAuditError.value = note
                if (count > 0) {
                    prefsRepo.setLastAutonomousSyncLabel("Generated $count ${market.label} F&O plan(s)")
                    postMessage("Generated $count ${market.label} F&O signal(s) with lot sizing & Expiry Guard!")
                } else {
                    postMessage("Today's ${market.label} F&O setups are already in your feed.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _signalAuditError.value = "F&O generator failed: ${e.javaClass.simpleName}"
            } finally {
                _isAuditingSignal.value = false
            }
        }
    }

    private fun startNseAutoScanner(forceImmediate: Boolean = false) {
        nseAutoScanJob?.cancel()
        nseAutoScanJob = viewModelScope.launch {
            var firstRun = true
            while (isActive) {
                val prefs = preferences.value
                if (!prefs.autoGenerateSignals && !prefs.autoGenerateFnoSignals) break
                if (isAppInForeground) {
                    runNseAutoScanOnce(force = firstRun && forceImmediate)
                }
                firstRun = false
                delay(NSE_AUTO_SCAN_INTERVAL_MS)
            }
        }
    }

    private fun stopNseAutoScanner() {
        nseAutoScanJob?.cancel()
        nseAutoScanJob = null
    }

    private suspend fun runNseAutoScanOnce(force: Boolean) {
        val prefs = preferences.value
        if (!prefs.autoGenerateSignals && !prefs.autoGenerateFnoSignals) return
        val market = _selectedMarket.value
        val sessionOpen = com.example.data.remote.FnoSignalGenerator.isMarketSessionOpen(market)
        if (!sessionOpen && !force && hasRunClosedMarketScanThisSession) return
        if (!isScanningNse.compareAndSet(false, true)) return

        try {
            val report = MultiAgentSignalDesk.runNseAutoGenerators(
                context = getApplication(),
                defaultMarket = market,
                prefsOverride = prefs,
                stocksOverride = _allStocks.value,
                aiRepo = aiRepo,
                useAiEnrichment = false,
                highConvictionOnly = true,
                skipIfBusy = true,
                provider = marketDataProvider
            )
            if (report.skippedBusy) return
            report.liveRefreshSummary?.let { summary ->
                val updatedMap = summary.updatedStocks.associateBy { it.symbol }
                _allStocks.value = _allStocks.value.map { updatedMap[it.symbol] ?: it }
                val nextIndices = _liveIndicesByMarket.value.toMutableMap()
                nextIndices[market] = summary.updatedIndices to summary.updatedAtLabel
                _liveIndicesByMarket.value = nextIndices
            }
            if (!sessionOpen) {
                hasRunClosedMarketScanThisSession = true
            } else {
                hasRunClosedMarketScanThisSession = false
            }
            val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            val modeTag = if (sessionOpen) "NSE 1m Live" else "NSE EOD Check"
            val label = if (report.totalCreated > 0) {
                "$modeTag $clock • +${report.stocksCreated}S/+${report.fnoCreated}O new"
            } else {
                "$modeTag $clock • Active (no new PASS)"
            }
            prefsRepo.setLastAutonomousSyncLabel(label)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "NSE auto-scan skipped: ${e.javaClass.simpleName}")
        } finally {
            isScanningNse.set(false)
        }
    }

    private fun startTelegramPolling(
        tokenOverride: String? = null,
        chatIdFilterOverride: String? = null
    ) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            var firstRun = true
            while (isActive) {
                syncTelegramInternal(
                    tokenOverride = if (firstRun) tokenOverride else null,
                    chatIdFilterOverride = if (firstRun) chatIdFilterOverride else null
                )
                firstRun = false
                val waitMs = (preferences.value.telegramPollIntervalSec.coerceIn(10, 300)) * 1000L
                delay(waitMs)
            }
        }
    }

    private fun stopTelegramPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun syncTelegramNow() {
        viewModelScope.launch { syncTelegramInternal() }
    }

    private suspend fun syncTelegramInternal(
        tokenOverride: String? = null,
        chatIdFilterOverride: String? = null
    ) {
        val prefs = preferences.value
        val token = tokenOverride?.takeIf { it.isNotBlank() } ?: prefs.telegramBotToken
        if (token.isBlank()) return
        if (!isSyncingTelegram.compareAndSet(false, true)) return

        _isAuditingSignal.value = true
        try {
            var resolvedName = (_telegramStatus.value as? TelegramStatus.Connected)?.botUsername
                ?.takeIf { it.isNotBlank() && it != "Telegram Bot" }
                ?: prefs.lastTelegramBotUsername.takeIf { it.isNotBlank() }
            if (resolvedName == null) {
                val me = runCatching { TelegramClient.getMe(token) }.getOrNull()
                if (me?.ok == true && me.result != null) {
                    resolvedName = me.result.username?.let { "@$it" } ?: me.result.firstName.orEmpty()
                    if (resolvedName.isNotBlank()) prefsRepo.setLastTelegramBotUsername(resolvedName)
                }
            }

            val report = MultiAgentSignalDesk.syncTelegramAndRunAgents(
                context = getApplication(),
                tokenOverride = token,
                chatIdFilterOverride = chatIdFilterOverride ?: prefs.telegramChatIdFilter,
                allowAttachmentsOverride = prefs.analyzeAttachments,
                wifiOnlyOverride = prefs.wifiOnlySync,
                defaultMarket = _selectedMarket.value,
                aiRepo = aiRepo,
                useAi = true,
                stocksOverride = _allStocks.value,
                runNseGenerators = false
            )
            val err = report.lastError
            val isFatalTelegramErr = MultiAgentSignalDesk.isFatalTelegramErrorMessage(err)
            val isTransientTelegramErr = MultiAgentSignalDesk.isTransientTelegramErrorMessage(err)
            if (isFatalTelegramErr) {
                _signalAuditError.value = err
                _telegramStatus.value = TelegramStatus.Error(err!!)
            } else {
                val botName = resolvedName ?: "Telegram Bot"
                if (isTransientTelegramErr) {
                    _telegramStatus.value = TelegramStatus.Connected(
                        botUsername = botName,
                        lastSyncLabel = "Reconnecting… (${err.orEmpty().take(56)})"
                    )
                } else {
                    if (!err.isNullOrBlank()) {
                        _signalAuditError.value = err
                    }
                    val label = report.agentTrace.ifBlank { prefs.lastAutonomousSyncLabel }
                    _telegramStatus.value = TelegramStatus.Connected(botName, label)
                    if (report.agentTrace.isNotBlank() && report.agentTrace != "Sync already active") {
                        prefsRepo.setLastAutonomousSyncLabel("Synced • ${report.agentTrace}")
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Telegram poll error: ${e.javaClass.simpleName}")
            val errMsg = TelegramClient.describeError(e, prefix = "Telegram sync error")
            val hadConnectedBot = _telegramStatus.value is TelegramStatus.Connected ||
                preferences.value.lastTelegramBotUsername.isNotBlank() ||
                preferences.value.hasTelegramToken
            if (MultiAgentSignalDesk.isTransientTelegramError(e) && hadConnectedBot) {
                val botName = (_telegramStatus.value as? TelegramStatus.Connected)?.botUsername
                    ?.takeIf { it.isNotBlank() }
                    ?: preferences.value.lastTelegramBotUsername.ifBlank { "Telegram Bot" }
                _telegramStatus.value = TelegramStatus.Connected(
                    botUsername = botName,
                    lastSyncLabel = "Reconnecting… (${e.javaClass.simpleName})"
                )
            } else {
                _telegramStatus.value = TelegramStatus.Error(errMsg)
            }
        } finally {
            isSyncingTelegram.set(false)
            _isAuditingSignal.value = false
        }
    }

    fun submitManualSignalForAudit(rawMessage: String, sourceChat: String = "Manual Paste") {
        if (rawMessage.isBlank()) return
        viewModelScope.launch {
            _isAuditingSignal.value = true
            _signalAuditError.value = null
            try {
                val (count, err) = MultiAgentSignalDesk.analyzeAndPersist(
                    context = getApplication(),
                    rawText = rawMessage.trim(),
                    sourceChat = sourceChat,
                    telegramUpdateId = 0L,
                    attachment = null,
                    prefs = preferences.value,
                    defaultMarket = _selectedMarket.value,
                    aiRepo = aiRepo,
                    useAi = true,
                    stocksOverride = _allStocks.value
                )
                if (!err.isNullOrBlank()) _signalAuditError.value = err
                postMessage(if (count > 0) "4-Agent desk audited $count signal(s)" else "No actionable trade signal detected.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _signalAuditError.value = "Audit failed: ${e.javaClass.simpleName}"
            } finally {
                _isAuditingSignal.value = false
            }
        }
    }

    fun analyzeLocalFileUri(uri: Uri) {
        viewModelScope.launch {
            _isAuditingSignal.value = true
            _signalAuditError.value = null
            try {
                val app = getApplication<Application>()
                val resolver = app.contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } ?: "uploaded_file"
                val mime = MultiAgentSignalDesk.inferMimeType(displayName, resolver.getType(uri))
                if (!MultiAgentSignalDesk.isSupportedAttachment(displayName, mime)) {
                    _signalAuditError.value = "Unsupported file type ($displayName). Use PDF, PNG/JPG, CSV, or TXT."
                    return@launch
                }
                val bytes = resolver.openInputStream(uri)?.use { stream ->
                    val data = stream.readBytes()
                    if (data.size > TelegramClient.MAX_ATTACHMENT_BYTES) {
                        throw IllegalArgumentException("File exceeds 10 MB limit.")
                    }
                    data
                } ?: run {
                    _signalAuditError.value = "Could not open selected file."
                    return@launch
                }

                val (count, err) = MultiAgentSignalDesk.analyzeAndPersist(
                    context = app,
                    rawText = "",
                    sourceChat = "Local File",
                    telegramUpdateId = 0L,
                    attachment = AttachmentPayload(displayName, mime, bytes),
                    prefs = preferences.value,
                    defaultMarket = _selectedMarket.value,
                    aiRepo = aiRepo,
                    useAi = true,
                    stocksOverride = _allStocks.value
                )
                if (!err.isNullOrBlank()) _signalAuditError.value = err
                postMessage(
                    if (count > 0) "Agents extracted & audited $count signal(s) from $displayName"
                    else "No trade setups found in $displayName"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _signalAuditError.value = e.message ?: "File analysis failed (${e.javaClass.simpleName})."
            } finally {
                _isAuditingSignal.value = false
            }
        }
    }

    private suspend fun ingestAndAuditSignal(
        rawMessage: String,
        sourceChat: String,
        telegramUpdateId: Long,
        useAi: Boolean
    ) {
        _isAuditingSignal.value = true
        _signalAuditError.value = null
        try {
            val prefs = preferences.value
            val parsed = SignalParser.parse(rawMessage)
            val livePool = _allStocks.value
            val matchedStock = livePool.firstOrNull { it.symbol.equals(parsed.symbol, ignoreCase = true) }
                ?: MarketCatalog.findStock(parsed.symbol)
            val targetMkt = matchedStock?.market ?: _selectedMarket.value
            val liveIdx = _liveIndicesByMarket.value[targetMkt]
            val relevantBreadth = MarketCatalog.computeLiveBreadth(targetMkt, livePool, liveIdx?.first, liveIdx?.second)
            val quant = SignalParser.computeQuantRisk(
                rawMessage = rawMessage,
                parsed = parsed,
                riskProfile = prefs.riskProfile,
                breadth = relevantBreadth,
                matchedStock = matchedStock
            )

            var finalSymbol = parsed.symbol
            var finalDir = parsed.direction.name
            var finalEntry = parsed.entryPrice
            var finalSl = parsed.stopLoss
            var finalTp1 = parsed.target1
            var finalTp2 = parsed.target2
            var finalVerdict = quant.verdict
            var finalScore = quant.score
            var finalFlags = quant.redFlags
            var finalSummary = quant.summary
            var finalAlignment = quant.marketAlignment
            var aiUsed = false

            if (useAi) {
                try {
                    val aiResult = aiRepo.auditTelegramSignal(
                        rawMessage = rawMessage,
                        parsed = parsed,
                        quant = quant,
                        riskProfile = prefs.riskProfile,
                        breadth = relevantBreadth,
                        matchedStock = matchedStock
                    )
                    finalSymbol = aiResult.symbol
                    finalDir = aiResult.direction
                    if (aiResult.entryPrice > 0) finalEntry = aiResult.entryPrice
                    if (aiResult.stopLoss > 0) finalSl = aiResult.stopLoss
                    if (aiResult.target1 > 0) finalTp1 = aiResult.target1
                    if (aiResult.target2 > 0) finalTp2 = aiResult.target2
                    finalVerdict = aiResult.verdict
                    finalScore = aiResult.auditScore
                    finalFlags = aiResult.redFlags
                    finalSummary = aiResult.auditSummary
                    finalAlignment = aiResult.marketAlignment
                    aiUsed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = MultiAgentSignalDesk.formatAiFailureReason(e)
                    Log.w(TAG, "AI audit failed ($reason); saving deterministic quant audit", e)
                    _signalAuditError.value = "AI audit unavailable ($reason). Saved deterministic risk audit."
                }
            }

            // Recompute final quantitative sizing with refined prices
            val refinedParsed = parsed.copy(
                symbol = finalSymbol,
                entryPrice = finalEntry,
                stopLoss = finalSl,
                target1 = finalTp1,
                target2 = finalTp2
            )
            val refinedQuant = SignalParser.computeQuantRisk(
                rawMessage = rawMessage,
                parsed = refinedParsed,
                riskProfile = prefs.riskProfile,
                breadth = relevantBreadth,
                matchedStock = _allStocks.value.firstOrNull { it.symbol.equals(finalSymbol, ignoreCase = true) }
                    ?: MarketCatalog.findStock(finalSymbol)
            )

            val shouldAlert = when (finalVerdict) {
                AuditVerdict.PASS -> prefs.alertOnPass
                AuditVerdict.CAUTION -> prefs.alertOnCaution
                AuditVerdict.REJECT -> prefs.alertOnReject
            }

            val generatedAt = System.currentTimeMillis()
            val dayStart = SignalDeduper.startOfLocalDay(generatedAt)
            val existingToday = signalDao.getSignalsSince(dayStart)
            if (existingToday.any {
                    SignalDeduper.isDuplicateCandidate(
                        existing = it,
                        telegramUpdateId = telegramUpdateId,
                        symbol = finalSymbol,
                        direction = finalDir,
                        entryPrice = finalEntry,
                        stopLoss = finalSl,
                        sourceChat = sourceChat,
                        nowMillis = generatedAt
                    )
                }
            ) {
                postMessage("Duplicate signal skipped: $finalSymbol ($finalDir) already audited today.")
                return
            }

            val draftEntity = TelegramSignalEntity(
                telegramUpdateId = telegramUpdateId,
                sourceChat = sourceChat,
                rawMessage = rawMessage,
                receivedAtMillis = generatedAt,
                symbol = finalSymbol,
                direction = finalDir,
                entryPrice = finalEntry,
                stopLoss = finalSl,
                target1 = finalTp1,
                target2 = finalTp2,
                timeframe = parsed.timeframe,
                riskRewardRatio = refinedQuant.riskRewardRatio,
                recommendedQty = refinedQuant.recommendedQty,
                estimatedRiskAmount = refinedQuant.estimatedRiskAmount,
                riskPctOfCapital = refinedQuant.riskPctOfCapital,
                verdict = finalVerdict.name,
                auditScore = finalScore,
                redFlags = finalFlags.joinToString("|"),
                auditSummary = finalSummary,
                marketAlignment = finalAlignment,
                isAiAudited = aiUsed,
                isRead = false,
                alertSent = false
            )
            val insertedId = signalDao.insertSignal(draftEntity)
            LiveSignalGrader.recordTelegramSignal(
                context = getApplication(),
                symbol = finalSymbol,
                direction = finalDir,
                entryPrice = finalEntry,
                stopLoss = finalSl,
                target1 = finalTp1,
                target2 = finalTp2,
                verdict = finalVerdict.name,
                auditScore = finalScore,
                sourceChat = sourceChat,
                market = matchedStock?.market ?: _selectedMarket.value,
                reasoning = "$finalSummary | $finalAlignment",
                generatedAtMillis = generatedAt,
                telegramUpdateId = telegramUpdateId,
                telegramSignalId = insertedId
            )

            if (shouldAlert) {
                SignalAlertNotifier.sendSignalAlert(
                    context = getApplication(),
                    signal = draftEntity.copy(id = insertedId),
                    currencySymbol = prefs.riskProfile.currencySymbol
                )
            }
            postMessage("Signal audited: $finalSymbol • ${finalVerdict.name} ($finalScore/100)")
        } finally {
            _isAuditingSignal.value = false
        }
    }

    fun clearSignalAuditError() {
        _signalAuditError.value = null
    }

    fun markSignalRead(id: Long) {
        viewModelScope.launch { signalDao.markRead(id) }
    }

    fun markAllSignalsRead() {
        viewModelScope.launch { signalDao.markAllRead() }
    }

    fun deleteSignal(id: Long) {
        viewModelScope.launch { signalDao.deleteSignal(id) }
    }

    fun saveAlertRules(onPass: Boolean, onCaution: Boolean, onReject: Boolean) {
        viewModelScope.launch { prefsRepo.saveAlertRules(onPass, onCaution, onReject) }
    }

    // ---- Risk Profile & Trade Journal ----
    fun saveRiskProfile(profile: RiskProfile) {
        viewModelScope.launch {
            prefsRepo.saveRiskProfile(profile)
            postMessage("Risk profile saved.")
        }
    }

    fun addJournalTrade(trade: TradeJournalEntity) {
        viewModelScope.launch {
            journalDao.insertTrade(trade)
            postMessage("Logged ${trade.symbol} to trade journal.")
        }
    }

    fun closeJournalTrade(trade: TradeJournalEntity, exitPrice: Double) {
        viewModelScope.launch {
            journalDao.updateTrade(trade.copy(exitPrice = exitPrice, closedAtMillis = System.currentTimeMillis()))
            postMessage("Closed ${trade.symbol} trade.")
        }
    }

    fun deleteJournalTrade(id: Long) {
        viewModelScope.launch { journalDao.deleteTrade(id) }
    }

    // ---- Saved Custom Screeners ----
    fun saveCustomScreen(name: String, formula: String) {
        viewModelScope.launch {
            prefsRepo.saveCustomScreen(name, formula)
            postMessage("Saved custom screen \"$name\".")
        }
    }

    fun deleteCustomScreen(name: String) {
        viewModelScope.launch {
            prefsRepo.deleteCustomScreen(name)
            postMessage("Removed screen \"$name\".")
        }
    }

    // ---- Price / Pivot / Stop-Loss Alerts ----
    fun addPriceAlert(symbol: String, label: String, targetPrice: Double, condition: com.example.data.local.AlertCondition) {
        viewModelScope.launch {
            val rule = com.example.data.local.PriceAlertRule(
                id = "${symbol}_${label}_${System.currentTimeMillis()}",
                symbol = symbol,
                label = label,
                targetPrice = targetPrice,
                condition = condition
            )
            prefsRepo.addPriceAlert(rule)
            postMessage("Alert set: $symbol $label at ${"%.2f".format(targetPrice)}")
        }
    }

    fun deletePriceAlert(id: String) {
        viewModelScope.launch {
            prefsRepo.deletePriceAlert(id)
            postMessage("Price alert removed.")
        }
    }

    fun checkPriceAlertsNow() {
        viewModelScope.launch {
            val fired = evaluateAndNotifyPriceAlerts(_allStocks.value)
            postMessage(
                if (fired > 0) "$fired price alert(s) triggered!"
                else "All active alerts checked — none triggered yet."
            )
        }
    }

    private suspend fun evaluateAndNotifyPriceAlerts(stocks: List<StockItem>): Int {
        val currentRules = preferences.value.priceAlerts
        if (currentRules.isEmpty()) return 0
        val (triggered, updated) = com.example.data.local.PriceAlertEngine.evaluate(currentRules, stocks)
        if (triggered.isNotEmpty()) {
            val bySym = stocks.associateBy { it.symbol.uppercase() }
            triggered.forEach { rule ->
                val stk = bySym[rule.symbol.uppercase()]
                if (stk != null) {
                    SignalAlertNotifier.sendPriceAlert(
                        context = getApplication(),
                        rule = rule,
                        currentPrice = stk.price,
                        currencySymbol = stk.market.currencySymbol
                    )
                }
            }
            prefsRepo.replacePriceAlerts(updated)
        }
        return triggered.size
    }
}
