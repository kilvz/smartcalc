package com.smarcalc.not.util

import android.app.Activity
import android.content.Intent
import com.smarcalc.not.R

object Nav {
    fun open(a: Activity, intent: Intent) {
        a.startActivity(intent)
        a.overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    fun close(a: Activity) {
        a.finish()
        a.overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }
}
