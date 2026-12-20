package com.example.data.local

import com.example.data.model.StockItem

enum class AlertCondition(val label: String) {
    ABOVE_OR_EQUAL("≥ Above"),
    BELOW_OR_EQUAL("≤ Below")
}

data class PriceAlertRule(
    val id: String,
    val symbol: String,
    val label: String, // e.g. "Breakout Pivot", "Stop Loss", "Target Exit"
    val targetPrice: Double,
    val condition: AlertCondition,
    val isTriggered: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun matchesPrice(currentPrice: Double): Boolean = when (condition) {
        AlertCondition.ABOVE_OR_EQUAL -> currentPrice >= targetPrice
        AlertCondition.BELOW_OR_EQUAL -> currentPrice <= targetPrice
    }
}

object PriceAlertEngine {
    private const val REC_SEP = "###"
    private const val FIELD_SEP = "|||"

    fun encode(rules: List<PriceAlertRule>): String =
        rules.joinToString(REC_SEP) { r ->
            listOf(
                r.id,
                r.symbol,
                r.label.replace(FIELD_SEP, " ").replace(REC_SEP, " "),
                r.targetPrice.toString(),
                r.condition.name,
                r.isTriggered.toString(),
                r.createdAtMillis.toString()
            ).joinToString(FIELD_SEP)
        }

    fun decode(raw: String): List<PriceAlertRule> {
        if (raw.isBlank()) return emptyList()
        return raw.split(REC_SEP).mapNotNull { entry ->
            val p = entry.split(FIELD_SEP)
            if (p.size >= 7) {
                val price = p[3].toDoubleOrNull() ?: return@mapNotNull null
                val cond = runCatching { AlertCondition.valueOf(p[4]) }.getOrDefault(AlertCondition.ABOVE_OR_EQUAL)
                PriceAlertRule(
                    id = p[0],
                    symbol = p[1],
                    label = p[2],
                    targetPrice = price,
                    condition = cond,
                    isTriggered = p[5].toBooleanStrictOrNull() ?: false,
                    createdAtMillis = p[6].toLongOrNull() ?: 0L
                )
            } else null
        }
    }

    /**
     * Evaluates active (untriggered) alert rules against current quotes.
     * Returns pair of (newlyTriggeredAlerts, updatedFullRuleList).
     */
    fun evaluate(
        rules: List<PriceAlertRule>,
        stocks: List<StockItem>
    ): Pair<List<PriceAlertRule>, List<PriceAlertRule>> {
        val bySym = stocks.associateBy { it.symbol.uppercase() }
        val triggered = mutableListOf<PriceAlertRule>()
        val updated = rules.map { rule ->
            if (rule.isTriggered) return@map rule
            val stock = bySym[rule.symbol.uppercase()] ?: return@map rule
            if (rule.matchesPrice(stock.price)) {
                val fired = rule.copy(isTriggered = true)
                triggered += fired
                fired
            } else {
                rule
            }
        }
        return triggered to updated
    }
}
