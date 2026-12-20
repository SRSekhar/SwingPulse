package com.example.data.local

data class PlaybookEntry(
    val title: String,
    val style: String,
    val horizon: String,
    val whenToBuy: String,
    val whereToStop: String,
    val whenToSkip: String
)

/**
 * Concise 1-minute trader cheat sheets explaining every major SwingEdge,
 * GetMarketStrength, MarketLens, and F&O setup inside SwingPulse.
 */
object PlaybookCatalog {
    val entries: List<PlaybookEntry> = listOf(
        PlaybookEntry(
            title = "VCP (Volatility Contraction)",
            style = "Swing Breakout",
            horizon = "2–6 Weeks",
            whenToBuy = "Stock in Stage 2 with 2–4 tightening pullbacks and volume drying up, then breaks pivot on ≥1.5× volume.",
            whereToStop = "Just below the final tight contraction low (typically 4–7% below entry).",
            whenToSkip = "Avoid in RISK-OFF markets or if the stock is already >5% extended above pivot."
        ),
        PlaybookEntry(
            title = "Intraday EP (Episodic Pivot)",
            style = "Catalyst Momentum",
            horizon = "1–4 Weeks",
            whenToBuy = "Surprise earnings or news gap with massive opening volume. Enter on opening-range high break.",
            whereToStop = "Low of the gap day (tight risk if the candle isn't huge).",
            whenToSkip = "Skip weak, low-volume gaps or stocks gapping into heavy overhead Stage 3 supply."
        ),
        PlaybookEntry(
            title = "Delayed EP",
            style = "Low-Risk Flag",
            horizon = "2–8 Weeks",
            whenToBuy = "After an EP gap, let it surf the 10/20 EMA tightly for 2–10 days, then buy the flag breakout.",
            whereToStop = "Below the short flag low or a decisive close under the 20 EMA.",
            whenToSkip = "Skip if the stock gives back more than half the original gap candle on heavy selling."
        ),
        PlaybookEntry(
            title = "50 EMA Pullback",
            style = "Trend Continuation",
            horizon = "1–4 Weeks",
            whenToBuy = "High-RS leader (≥80) resting quietly on rising 50 EMA with lighter volume and a bullish reversal candle.",
            whereToStop = "2–4% below the 50 EMA or below the swing pullback low.",
            whenToSkip = "Never catch a knife slicing through the 50 EMA on surging red volume."
        ),
        PlaybookEntry(
            title = "Darvas Box / 52W High",
            style = "Momentum Breakout",
            horizon = "3–10 Weeks",
            whenToBuy = "Breakout above clean horizontal box resistance near 52-week highs with broad sector support.",
            whereToStop = "Mid-box or just beneath the bottom edge of the box.",
            whenToSkip = "Skip choppy boxes with repeated false breakouts or lagging sectors in RRG."
        ),
        PlaybookEntry(
            title = "MarketLens Quality Compounder",
            style = "Long-Term Investing",
            horizon = "1–5+ Years",
            whenToBuy = "High Invest Score (≥75): ROE ≥15%, low D/E (≤0.5), strong promoter skin, fair P/E, and steady EPS growth.",
            whereToStop = "Exit on thesis break (falling ROE, rising debt, governance issues) rather than tiny price dips.",
            whenToSkip = "Avoid overpaying at extreme P/E multiples when growth slows."
        ),
        PlaybookEntry(
            title = "F&O Defined-Risk Spreads",
            style = "Options / Hedge",
            horizon = "Days to Expiry",
            whenToBuy = "Use Bull Call Spreads when IV Rank is high (>40%) to reduce theta bleed and cap worst-case loss.",
            whereToStop = "Stick strictly to the 1% per-trade risk budget shown in the F&O Payoff Planner.",
            whenToSkip = "Never sell naked options into earnings, RBI/Fed days, or weekly expiry gamma spikes."
        )
    )
}
