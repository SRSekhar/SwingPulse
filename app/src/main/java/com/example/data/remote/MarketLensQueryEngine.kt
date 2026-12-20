package com.example.data.remote

import com.example.data.model.StockItem
import kotlin.math.abs

data class FormulaValidationResult(
    val isValid: Boolean,
    val error: String? = null
)

data class SavedScreenerQuery(
    val name: String,
    val formula: String
)

/**
 * Pure-Kotlin recursive-descent evaluator for NSE MarketLens-style screening formulas.
 * Supports:
 * - Logical operators: OR, AND, NOT (precedence: NOT > AND > OR)
 * - Grouping parentheses: (...)
 * - Comparisons: >=, <=, !=, >, <, =
 * - Arithmetic expressions: +, -, *, /, unary - (e.g. "PRICE / EMA50 >= 1.04")
 * - Numeric literals & all fundamental/technical stock fields
 */
object MarketLensQueryEngine {

    val supportedFields = listOf(
        "PE", "PB", "ROE", "DE", "DIVYIELD", "PROMOTER", "PAYOUT", "MCAP",
        "EPS", "SALES", "PRICE", "EMA20", "EMA50", "EMA150", "EMA200",
        "RSI", "MFI", "RS", "SEI", "VOL", "DIST52W", "RET1W", "RET1M", "RET3M", "RET1Y"
    )

    val quickOperators = listOf("AND", "OR", "NOT", "(", ")", ">", "<", ">=", "<=", "/", "*")

    val presetQueries: List<Pair<String, String>> = listOf(
        "Growth at Discount" to "PE <= 38 AND EPS >= 20 AND RS >= 80",
        "Quality & Safety" to "PROMOTER >= 50 AND DE <= 0.5 AND ROE >= 15",
        "Income + Safety" to "DIVYIELD >= 1.5 AND DE <= 0.8 AND PE <= 30",
        "20 DMA > 50 DMA" to "EMA20 > EMA50 AND PRICE > EMA20 AND RS >= 75",
        "Near 50 EMA Pullback" to "PRICE / EMA50 >= 0.97 AND PRICE / EMA50 <= 1.06 AND RS >= 80",
        "Clean Leaders (NOT)" to "RS >= 80 AND NOT (DE > 0.6 OR PE > 55)"
    )

    fun validate(query: String): FormulaValidationResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return FormulaValidationResult(true)
        return try {
            val tokens = tokenize(trimmed)
            val parser = Parser(tokens, dummyStock = null)
            parser.parseOr()
            if (!parser.isAtEnd()) {
                FormulaValidationResult(false, "Unexpected token: \"${parser.peek().raw}\"")
            } else {
                FormulaValidationResult(true)
            }
        } catch (e: FormulaSyntaxException) {
            FormulaValidationResult(false, e.message ?: "Invalid formula syntax.")
        }
    }

    fun matches(stock: StockItem, query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        return try {
            val tokens = tokenize(trimmed)
            val parser = Parser(tokens, dummyStock = stock)
            val result = parser.parseOr()
            parser.isAtEnd() && result
        } catch (_: FormulaSyntaxException) {
            false
        }
    }

    fun exportCsv(stocks: List<StockItem>): String {
        val sb = StringBuilder()
        sb.appendLine("Symbol,Name,Market,Sector,Price,Change%,Stage,RS,SEI,PE,PB,ROE%,D/E,DivYield%,Promoter%,EPS_YoY%,RSI14,MFI14,Source,Patterns")
        for (s in stocks) {
            val safeName = "\"${s.name.replace("\"", "\"\"")}\""
            val safeSector = "\"${s.sector.replace("\"", "\"\"")}\""
            val safePatterns = "\"${s.patterns.joinToString(" | ").replace("\"", "\"\"")}\""
            val src = if (s.isLiveData) "LIVE" else "EOD"
            sb.appendLine(
                listOf(
                    s.symbol, safeName, s.market.name, safeSector,
                    "%.2f".format(s.price), "%.2f".format(s.changePct), s.stage.code,
                    s.rsRating.toString(), s.seiScore.toString(),
                    "%.1f".format(s.peRatio), "%.1f".format(s.pbRatio),
                    "%.1f".format(s.roePct), "%.2f".format(s.debtToEquity),
                    "%.2f".format(s.dividendYieldPct), "%.1f".format(s.promoterHoldingPct),
                    "%.1f".format(s.epsGrowthYoY), "%.1f".format(s.rsi14),
                    "%.1f".format(s.mfi14), src, safePatterns
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private class FormulaSyntaxException(msg: String) : Exception(msg)

    private enum class TokType {
        IDENT, NUMBER, OP, COMP, LPAREN, RPAREN, AND, OR, NOT, EOF
    }

    private data class Token(val type: TokType, val raw: String)

    private fun tokenize(input: String): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        val n = input.length
        while (i < n) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c == '(' -> {
                    out += Token(TokType.LPAREN, "(")
                    i++
                }
                c == ')' -> {
                    out += Token(TokType.RPAREN, ")")
                    i++
                }
                c == '+' || c == '-' || c == '*' || c == '/' -> {
                    // Check if '/' is part of P/E or P/B alias
                    val prevIdent = out.lastOrNull()?.takeIf { it.type == TokType.IDENT }?.raw?.uppercase()
                    if (c == '/' && prevIdent == "P" && i + 1 < n && (input[i + 1] == 'E' || input[i + 1] == 'B' || input[i + 1] == 'e' || input[i + 1] == 'b')) {
                        val merged = "P/${input[i + 1].uppercase()}"
                        out[out.lastIndex] = Token(TokType.IDENT, merged)
                        i += 2
                    } else {
                        out += Token(TokType.OP, c.toString())
                        i++
                    }
                }
                c == '>' || c == '<' || c == '=' || c == '!' -> {
                    val two = if (i + 1 < n) input.substring(i, i + 2) else ""
                    if (two == ">=" || two == "<=" || two == "!=" || two == "==") {
                        out += Token(TokType.COMP, if (two == "==") "=" else two)
                        i += 2
                    } else if (c == '!') {
                        throw FormulaSyntaxException("Use != or NOT instead of bare '!'")
                    } else {
                        out += Token(TokType.COMP, c.toString())
                        i++
                    }
                }
                c.isDigit() || c == '.' -> {
                    val start = i
                    var seenDot = (c == '.')
                    i++
                    while (i < n && (input[i].isDigit() || (!seenDot && input[i] == '.'))) {
                        if (input[i] == '.') seenDot = true
                        i++
                    }
                    val raw = input.substring(start, i)
                    if (raw.toDoubleOrNull() == null) {
                        throw FormulaSyntaxException("Invalid number: \"$raw\"")
                    }
                    out += Token(TokType.NUMBER, raw)
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    i++
                    while (i < n && (input[i].isLetterOrDigit() || input[i] == '_')) {
                        i++
                    }
                    val raw = input.substring(start, i)
                    when (raw.uppercase()) {
                        "AND" -> out += Token(TokType.AND, raw)
                        "OR" -> out += Token(TokType.OR, raw)
                        "NOT" -> out += Token(TokType.NOT, raw)
                        else -> out += Token(TokType.IDENT, raw)
                    }
                }
                else -> throw FormulaSyntaxException("Unexpected character: '$c'")
            }
        }
        out += Token(TokType.EOF, "")
        return out
    }

    private class Parser(
        private val tokens: List<Token>,
        private val dummyStock: StockItem?
    ) {
        private var pos = 0

        fun peek(): Token = tokens.getOrElse(pos) { tokens.last() }
        fun isAtEnd(): Boolean = peek().type == TokType.EOF

        private fun advance(): Token {
            val t = peek()
            if (!isAtEnd()) pos++
            return t
        }

        private fun match(type: TokType): Boolean {
            if (peek().type == type) {
                advance()
                return true
            }
            return false
        }

        fun parseOr(): Boolean {
            var left = parseAnd()
            while (match(TokType.OR)) {
                val right = parseAnd()
                left = left || right
            }
            return left
        }

        private fun parseAnd(): Boolean {
            var left = parseNot()
            while (match(TokType.AND)) {
                val right = parseNot()
                left = left && right
            }
            return left
        }

        private fun parseNot(): Boolean {
            if (match(TokType.NOT)) {
                return !parseNot()
            }
            return parseConditionOrGroup()
        }

        private fun parseConditionOrGroup(): Boolean {
            // Try parenthesized boolean group if it looks like a logical expression;
            // backtrack cleanly if it starts an arithmetic expression like (PRICE - EMA50) / EMA50 > 0.02
            if (peek().type == TokType.LPAREN) {
                val savedPos = pos
                advance()
                val looksBoolean = try {
                    parseOr()
                    val closed = match(TokType.RPAREN)
                    closed && peek().type !in listOf(TokType.OP, TokType.COMP)
                } catch (_: FormulaSyntaxException) {
                    false
                }
                if (looksBoolean) {
                    pos = savedPos
                    advance()
                    val inner = parseOr()
                    if (!match(TokType.RPAREN)) throw FormulaSyntaxException("Missing closing ')'")
                    return inner
                }
                pos = savedPos
            }

            val lhs = parseAddSub()
            val compTok = peek()
            if (compTok.type != TokType.COMP) {
                throw FormulaSyntaxException("Expected comparison operator (>, <, >=, <=, =, !=) near \"${compTok.raw.ifEmpty { "end" }}\"")
            }
            advance()
            val rhs = parseAddSub()
            if (dummyStock == null) return true
            if (lhs.isNaN() || rhs.isNaN() || lhs.isInfinite() || rhs.isInfinite()) return false
            return when (compTok.raw) {
                ">" -> lhs > rhs
                "<" -> lhs < rhs
                ">=" -> lhs >= rhs
                "<=" -> lhs <= rhs
                "=" -> abs(lhs - rhs) < 1e-6
                "!=" -> abs(lhs - rhs) >= 1e-6
                else -> false
            }
        }

        private fun parseAddSub(): Double {
            var value = parseMulDiv()
            while (peek().type == TokType.OP && (peek().raw == "+" || peek().raw == "-")) {
                val op = advance().raw
                val right = parseMulDiv()
                value = if (op == "+") value + right else value - right
            }
            return value
        }

        private fun parseMulDiv(): Double {
            var value = parseUnary()
            while (peek().type == TokType.OP && (peek().raw == "*" || peek().raw == "/")) {
                val op = advance().raw
                val right = parseUnary()
                value = if (op == "*") value * right
                else if (abs(right) < 1e-9) Double.NaN else value / right
            }
            return value
        }

        private fun parseUnary(): Double {
            if (peek().type == TokType.OP && peek().raw == "-") {
                advance()
                return -parseUnary()
            }
            if (peek().type == TokType.OP && peek().raw == "+") {
                advance()
                return parseUnary()
            }
            return parsePrimaryValue()
        }

        private fun parsePrimaryValue(): Double {
            val t = advance()
            return when (t.type) {
                TokType.NUMBER -> t.raw.toDouble()
                TokType.IDENT -> {
                    val key = normalizeField(t.raw)
                        ?: throw FormulaSyntaxException("Unknown field: ${t.raw}")
                    if (dummyStock == null) 1.0 else readField(dummyStock, key)
                        ?: throw FormulaSyntaxException("Missing value for field: ${t.raw}")
                }
                TokType.LPAREN -> {
                    val inner = parseAddSub()
                    if (!match(TokType.RPAREN)) throw FormulaSyntaxException("Missing closing ')'")
                    inner
                }
                else -> throw FormulaSyntaxException("Expected number or field near \"${t.raw.ifEmpty { "end" }}\"")
            }
        }
    }

    private fun normalizeField(raw: String): String? = when (raw.uppercase()) {
        "PE", "P/E" -> "PE"
        "PB", "P/B" -> "PB"
        "ROE" -> "ROE"
        "DE", "DEBT", "DEBTEQUITY" -> "DE"
        "DIV", "DIVYIELD", "DIVIDEND" -> "DIVYIELD"
        "PROMOTER", "PROM" -> "PROMOTER"
        "PAYOUT" -> "PAYOUT"
        "MCAP", "MARKETCAP" -> "MCAP"
        "EPS", "EPSGROWTH" -> "EPS"
        "SALES", "SALESGROWTH" -> "SALES"
        "PRICE", "CLOSE", "LTP" -> "PRICE"
        "EMA20", "DMA20" -> "EMA20"
        "EMA50", "DMA50" -> "EMA50"
        "EMA150", "DMA150" -> "EMA150"
        "EMA200", "DMA200" -> "EMA200"
        "RSI", "RSI14" -> "RSI"
        "MFI", "MFI14" -> "MFI"
        "RS", "RSRATING" -> "RS"
        "SEI", "SEISCORE" -> "SEI"
        "VOL", "VOLRATIO" -> "VOL"
        "DIST52W", "DIST" -> "DIST52W"
        "RET1W" -> "RET1W"
        "RET1M" -> "RET1M"
        "RET3M" -> "RET3M"
        "RET1Y" -> "RET1Y"
        else -> null
    }

    private fun readField(s: StockItem, key: String): Double? = when (key) {
        "PE" -> s.peRatio
        "PB" -> s.pbRatio
        "ROE" -> s.roePct
        "DE" -> s.debtToEquity
        "DIVYIELD" -> s.dividendYieldPct
        "PROMOTER" -> s.promoterHoldingPct
        "PAYOUT" -> s.payoutRatioPct
        "MCAP" -> s.marketCapCr
        "EPS" -> s.epsGrowthYoY
        "SALES" -> s.salesGrowthYoY
        "PRICE" -> s.price
        "EMA20" -> s.ema20
        "EMA50" -> s.ema50
        "EMA150" -> s.ema150
        "EMA200" -> s.ema200
        "RSI" -> s.rsi14
        "MFI" -> s.mfi14
        "RS" -> s.rsRating.toDouble()
        "SEI" -> s.seiScore.toDouble()
        "VOL" -> s.volumeRatio
        "DIST52W" -> s.distanceFrom52wHighPct
        "RET1W" -> s.return1W
        "RET1M" -> s.return1M
        "RET3M" -> s.return3M
        "RET1Y" -> s.return1Y
        else -> null
    }
}
