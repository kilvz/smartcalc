package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.TextView
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityCalculatorBinding
import com.smarcalc.not.util.CalcEngine
import com.smarcalc.not.util.Crypto

class CalculatorActivity : BaseActivity() {

    private lateinit var b: ActivityCalculatorBinding
    private var expr = ""
    private var justEvaluated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCalculatorBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        val keys = listOf(
            b.btnAc to "AC",
            b.btnBack to "⌫",
            b.btnPercent to "%",
            b.btnDiv to "÷",
            b.btn7 to "7",
            b.btn8 to "8",
            b.btn9 to "9",
            b.btnMul to "×",
            b.btn4 to "4",
            b.btn5 to "5",
            b.btn6 to "6",
            b.btnSub to "−",
            b.btn1 to "1",
            b.btn2 to "2",
            b.btn3 to "3",
            b.btnAdd to "+",
            b.btnSign to "±",
            b.btn0 to "0",
            b.btnDot to ".",
            b.btnEq to "="
        )
        for ((view, token) in keys) {
            view.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                press(token)
            }
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        // Selalu kembali dalam keadaan kalkulator kosong setelah keluar dari chat.
        expr = ""
        b.tvHistory.text = ""
        justEvaluated = false
        render()
    }

    private fun press(token: String) {
        // Setelah "=", angka baru memulai perhitungan baru (perilaku kalkulator standar).
        if (justEvaluated && (token == "." || token.first().isDigit())) {
            expr = ""
            b.tvHistory.text = ""
            justEvaluated = false
        }
        when (token) {
            "AC" -> {
                expr = ""
                b.tvHistory.text = ""
                justEvaluated = false
            }
            "⌫" -> if (expr.isNotEmpty()) expr = expr.dropLast(1)
            "=" -> {
                equals()
                return
            }
            "%" -> if (expr.isNotEmpty() && expr.last().isDigit()) expr += "%"
            "±" -> toggleSign()
            "+", "−", "×", "÷" -> appendOperator(token)
            "." -> appendDot()
            else -> if (expr.length < 40) expr += token
        }
        render()
    }

    private fun appendOperator(op: String) {
        if (expr.isEmpty()) {
            if (op == "−") expr = "−"
            return
        }
        val last = expr.last()
        if (last in "+−×÷") {
            expr = expr.dropLast(1) + op
        } else {
            expr += op
        }
    }

    private fun appendDot() {
        val start = expr.indexOfLast { it in "+−×÷()" } + 1
        val segment = expr.substring(start)
        if (segment.contains(".")) return
        if (segment.isEmpty()) expr += "0."
        else expr += "."
    }

    private fun toggleSign() {
        if (expr.isEmpty()) return
        val start = expr.indexOfLast { it in "+−×÷()" }
        val segStart = start + 1
        if (segStart >= expr.length) return
        if (segStart > 0 && expr[segStart - 1] == '−') {
            expr = expr.removeRange(segStart - 1, segStart)
        } else {
            expr = expr.substring(0, segStart) + "−" + expr.substring(segStart)
        }
    }

    private fun equals() {
        val e = expr.trim()
        if (e.isEmpty()) return

        // Pintu rahasia: PIN pengguna + "=" membuka chat.
        if (!Store.onboarded) {
            if (e.matches(Regex("^[0-9]{4,8}$"))) {
                expr = ""
                b.tvHistory.text = ""
                render()
                startActivity(Intent(this, OnboardingActivity::class.java))
                return
            }
        } else if (Store.pinHash.isNotEmpty() && e.matches(Regex("^[0-9]{4,8}$"))) {
            if (Crypto.pinHash(Store.phone, e) == Store.pinHash) {
                expr = ""
                b.tvHistory.text = ""
                render()
                startActivity(Intent(this, ChatListActivity::class.java))
                return
            }
        }

        val value = CalcEngine.evaluate(e)
        if (value == null) {
            b.tvDisplay.text = "Error"
            expr = ""
            return
        }
        val out = CalcEngine.format(value)
        b.tvHistory.text = "$e ="
        expr = out
        justEvaluated = true
        b.tvDisplay.text = out
    }

    private fun render() {
        b.tvDisplay.text = if (expr.isEmpty()) "0" else expr
    }
}
