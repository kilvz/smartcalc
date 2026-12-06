package com.smarcalc.not.util

import android.app.Activity
import android.app.AlertDialog
import androidx.appcompat.view.ContextThemeWrapper
import com.smarcalc.not.R
import com.smarcalc.not.data.Store

/** Dialog yang mengikuti tema (gelap/terang). */
object Dialogs {
    fun builder(activity: Activity): AlertDialog.Builder {
        val ctx = if (Store.theme.dark) {
            ContextThemeWrapper(activity, R.style.Theme_SmartCalc_DarkDialog)
        } else {
            activity
        }
        return AlertDialog.Builder(ctx)
    }
}
