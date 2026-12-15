package dev.bags156.launcher.search

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.pow

/**
 * The calculator behind search. Handles + - * / ^ %, brackets, "x" and "×" for times, thousands
 * separators ("1,240"), "15% of 80", sqrt(), pi and e. Returns null for anything that isn't a sum,
 * so plain words and phone numbers never turn into calculator results.
 */
object Calculator {
    data class Result(val expression: String, val value: Double) {
        val display: String get() = format(value)
    }

    private val percentOf = Regex("""^\s*([0-9.,]+)\s*%\s*of\s*([0-9.,]+)\s*$""", RegexOption.IGNORE_CASE)

    fun evaluate(input: String): Result? {
        val raw = input.trim()
        if (raw.length < 3 || raw.length > 120) return null
        percentOf.find(raw)?.let { m ->
            val a = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
            val b = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
            return Result("${m.groupValues[1]}% of ${m.groupValues[2]}", a / 100.0 * b)
        }
        var s = raw.lowercase()
            .replace('×', '*').replace('÷', '/').replace('−', '-').replace('–', '-')
            .replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
            .replace(Regex("""(?<=[\d)\s])x(?=[\s\d(])"""), "*")
            .replace("sqrt", "√").replace("π", "pi")
        // Needs a digit and an operator (or a function) to count as a sum.
        if (!s.any { it.isDigit() } && !s.contains("pi")) return null
        val hasOperator = Regex("""[\d)\s.]\s*[+\-*/^%]|√|\(""").containsMatchIn(s) ||
            Regex("""^\s*-?\s*\d""").containsMatchIn(s) && s.contains("^")
        if (!hasOperator) return null
        // A phone number like 555-1234 or +1 (555) 123 shouldn't be "calculated".
        if (Regex("""^\+?[\d\s()-]{7,}$""").matches(s) && !s.contains("*") && !s.contains("/")) {
            val digits = s.count { it.isDigit() }
            if (digits >= 7) return null
        }
        s = s.replace(" ", "")
        return try {
            val p = Parser(s)
            val v = p.parse()
            if (v.isNaN() || v.isInfinite()) null else Result(raw, v)
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double): String {
        if (v == 0.0) return "0"
        val bd = BigDecimal(v).round(MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros()
        val abs = bd.abs()
        if (abs >= BigDecimal("1e15") || (abs < BigDecimal("1e-6") && abs.signum() != 0)) {
            return String.format(java.util.Locale.US, "%.6g", v)
        }
        val plain = bd.toPlainString()
        val neg = plain.startsWith("-")
        val body = plain.removePrefix("-")
        val intPart = body.substringBefore('.')
        val frac = body.substringAfter('.', "")
        val grouped = intPart.reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + if (frac.isNotEmpty()) ".$frac" else ""
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun parse(): Double {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException("Unexpected '${s[i]}'")
            return v
        }

        private fun peek(): Char? = s.getOrNull(i)

        private fun expr(): Double {
            var v = term()
            while (true) {
                v = when (peek()) {
                    '+' -> { i++; v + term() }
                    '-' -> { i++; v - term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = power()
            while (true) {
                v = when (peek()) {
                    '*' -> { i++; v * power() }
                    '/' -> { i++; v / power() }
                    '(' -> v * power()
                    else -> return v
                }
            }
        }

        private fun power(): Double {
            val base = unary()
            return if (peek() == '^') { i++; base.pow(power()) } else base
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> postfix()
        }

        private fun postfix(): Double {
            var v = atom()
            while (peek() == '%') { i++; v /= 100.0 }
            return v
        }

        private fun atom(): Double {
            val c = peek() ?: throw IllegalArgumentException("End of input")
            return when {
                c == '(' -> { i++; val v = expr(); if (peek() == ')') i++; v }
                c == '√' -> { i++; kotlin.math.sqrt(unary()) }
                s.startsWith("pi", i) -> { i += 2; Math.PI }
                c == 'e' && (i + 1 >= s.length || !s[i + 1].isLetter()) -> { i++; Math.E }
                c.isDigit() || c == '.' -> number()
                else -> throw IllegalArgumentException("Unexpected '$c'")
            }
        }

        private fun number(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(start, i).toDouble()
        }
    }
}
