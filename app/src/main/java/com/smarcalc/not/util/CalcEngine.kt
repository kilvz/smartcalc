package com.smarcalc.not.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Evaluator ekspresi aritmetika: + − × ÷ % ^ ! ² ³, kurung,
 * fungsi sin/cos/tan (derajat), ln, log, abs, √, konstanta π dan e,
 * serta perkalian implisit (2π, 2(3+4)).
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

    private fun factorial(x: Double): Double {
        if (x < 0) throw IllegalArgumentException("neg")
        if (x == x.toLong().toDouble() && x <= 170) {
            var r = 1.0
            var i = 2.0
            while (i <= x) {
                r *= i
                i++
            }
            return r
        }
        return gamma(x + 1.0)
    }

    private fun gamma(z: Double): Double {
        val p = doubleArrayOf(
            0.99999999999980993, 676.5203681218851, -1259.1392167224028,
            771.32342877765313, -176.61502916214059, 12.507343278686905,
            -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
        )
        if (z < 0.5) {
            return PI / (sin(PI * z) * gamma(1.0 - z))
        }
        val z1 = z - 1.0
        var x = p[0]
        for (i in 1 until p.size) {
            x += p[i] / (z1 + i)
        }
        val t = z1 + 7.5
        return sqrt(2 * PI) * t.pow(z1 + 0.5) * exp(-t) * x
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
                    else -> {
                        val c = peek()
                        if (c != null && (c.isDigit() || c == '(' || c == 'π' || c == '√' || c.isLetter())) {
                            v *= parseFactor()
                        } else {
                            return v
                        }
                    }
                }
            }
        }

        private fun parseFactor(): Double {
            when (peek()) {
                '+' -> { pos++; return parseFactor() }
                '-' -> { pos++; return -parseFactor() }
            }
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            return if (peek() == '^') {
                pos++
                base.pow(parseFactor())
            } else {
                base
            }
        }

        private fun parsePostfix(): Double {
            var v = parsePrimary()
            while (true) {
                when (peek()) {
                    '%' -> { pos++; v /= 100.0 }
                    '!' -> { pos++; v = factorial(v) }
                    '²' -> { pos++; v *= v }
                    '³' -> { pos++; v = v * v * v }
                    else -> return v
                }
            }
        }

        private fun parsePrimary(): Double {
            val c = peek() ?: throw IllegalArgumentException("end")
            return when {
                c == '(' -> {
                    pos++
                    val v = parseExpression()
                    if (peek() == ')') pos++ else throw IllegalArgumentException("paren")
                    v
                }
                c == '√' -> {
                    pos++
                    val v = parseFactor()
                    if (v < 0) throw IllegalArgumentException("sqrt")
                    sqrt(v)
                }
                c == 'π' -> { pos++; PI }
                c.isDigit() || c == '.' -> parseNumber()
                c.isLetter() -> parseFunctionOrConstant()
                else -> throw IllegalArgumentException("char")
            }
        }

        private fun parseFunctionOrConstant(): Double {
            val start = pos
            while (peek()?.isLetter() == true) pos++
            val name = s.substring(start, pos)
            return when (name) {
                "e" -> kotlin.math.E
                "sin" -> sin(Math.toRadians(parseFactor()))
                "cos" -> cos(Math.toRadians(parseFactor()))
                "tan" -> tan(Math.toRadians(parseFactor()))
                "ln" -> {
                    val v = parseFactor()
                    if (v <= 0) throw IllegalArgumentException("ln")
                    ln(v)
                }
                "log" -> {
                    val v = parseFactor()
                    if (v <= 0) throw IllegalArgumentException("log")
                    log10(v)
                }
                "abs" -> abs(parseFactor())
                "sqrt" -> {
                    val v = parseFactor()
                    if (v < 0) throw IllegalArgumentException("sqrt")
                    sqrt(v)
                }
                else -> throw IllegalArgumentException("name")
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            val c = peek()
            if (c == 'e' || c == 'E') {
                var j = pos + 1
                if (j < s.length && (s[j] == '+' || s[j] == '-')) j++
                if (j < s.length && s[j].isDigit()) {
                    pos = j
                    while (peek()?.isDigit() == true) pos++
                }
            }
            if (start == pos) throw IllegalArgumentException("num")
            return s.substring(start, pos).toDouble()
        }
    }
}
