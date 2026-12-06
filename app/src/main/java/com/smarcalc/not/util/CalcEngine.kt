package com.smarcalc.not.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Evaluator ekspresi aritmetika sederhana (+, −, ×, ÷, %, tanda kurung).
 * Ditulis manual supaya tidak butuh dependency tambahan.
 */
object CalcEngine {

    fun evaluate(raw: String): Double? {
        if (raw.isBlank()) return null
        val s = raw.replace("×", "*").replace("÷", "/").replace("−", "-").replace(",", ".")
        return try {
            val p = Parser(s)
            val v = p.parseExpression()
            if (p.done()) v else null
        } catch (_: Exception) {
            null
        }
    }

    fun format(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "Error"
        val bd = BigDecimal(v).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        var out = bd.toPlainString()
        if (out.length > 16) {
            out = String.format(Locale.US, "%.8e", v)
        }
        if (out == "-0") out = "0"
        return out
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun done(): Boolean = pos == s.length

        private fun peek(): Char? = if (pos < s.length) s[pos] else null

        fun parseExpression(): Double {
            var v = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += parseTerm() }
                    '-' -> { pos++; v -= parseTerm() }
                    else -> return v
                }
            }
        }

        private fun parseTerm(): Double {
            var v = parseFactor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("divide by zero")
                        v /= d
                    }
                    else -> return v
                }
            }
        }

        private fun parseFactor(): Double {
            var v: Double
            when (peek()) {
                '+' -> { pos++; v = parseFactor() }
                '-' -> { pos++; v = -parseFactor() }
                '(' -> {
                    pos++
                    v = parseExpression()
                    if (peek() == ')') pos++ else throw IllegalArgumentException("kurung")
                }
                else -> v = parseNumber()
            }
            while (peek() == '%') { pos++; v /= 100.0 }
            return v
        }

        private fun parseNumber(): Double {
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            if (start == pos) throw IllegalArgumentException("angka")
            return s.substring(start, pos).toDouble()
        }
    }
}
