package com.smarcalc.not

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.smarcalc.not.databinding.ActivityPollComposerBinding
import com.smarcalc.not.util.Nav

class PollComposerActivity : BaseActivity() {

    companion object {
        const val EXTRA_QUESTION = "question"
        const val EXTRA_OPTIONS = "options"
        const val EXTRA_MULTI = "multi"
        private const val MAX_OPTIONS = 12
    }

    private lateinit var b: ActivityPollComposerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPollComposerBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        addOptionField()
        addOptionField()

        b.etQuestion.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                b.tvQCount.text = "${s?.length ?: 0}/255"
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        b.btnAddOption.setOnClickListener {
            if (b.optionsRoot.childCount >= MAX_OPTIONS) {
                Toast.makeText(this, "Maksimal $MAX_OPTIONS opsi", Toast.LENGTH_SHORT).show()
            } else {
                addOptionField()
            }
        }
        b.btnSendPoll.setOnClickListener { send() }
    }

    private fun addOptionField() {
        val dp = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
        }
        val et = EditText(this).apply {
            hint = "Opsi ${b.optionsRoot.childCount + 1}"
            setHintTextColor(Color.parseColor("#FF667781"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(100))
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
            setBackgroundResource(R.drawable.bg_poll_input)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val del = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF8696A0"))
            textSize = 16f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams((40 * dp).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener {
                if (b.optionsRoot.childCount > 2) {
                    b.optionsRoot.removeView(row)
                    renumberHints()
                } else {
                    Toast.makeText(this@PollComposerActivity, "Minimal 2 opsi", Toast.LENGTH_SHORT).show()
                }
            }
        }
        row.addView(et)
        row.addView(del)
        b.optionsRoot.addView(row)
        renumberHints()
    }

    private fun renumberHints() {
        for (i in 0 until b.optionsRoot.childCount) {
            val row = b.optionsRoot.getChildAt(i) as? LinearLayout ?: continue
            (row.getChildAt(0) as? EditText)?.hint = "Opsi ${i + 1}"
        }
    }

    private fun send() {
        val q = b.etQuestion.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) {
            Toast.makeText(this, "Isi pertanyaan dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val opts = mutableListOf<String>()
        for (i in 0 until b.optionsRoot.childCount) {
            val row = b.optionsRoot.getChildAt(i) as? LinearLayout ?: continue
            val t = (row.getChildAt(0) as? EditText)?.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) opts.add(t)
        }
        if (opts.size < 2) {
            Toast.makeText(this, "Isi minimal 2 opsi", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_QUESTION, q)
                .putStringArrayListExtra(EXTRA_OPTIONS, ArrayList(opts))
                .putExtra(EXTRA_MULTI, b.swMulti.isChecked)
        )
        finish()
    }
}
