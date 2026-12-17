package com.example.testapp

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.WindowInsets

/**
 * Edge-to-edge fix (targetSdk 35): pads [root] by the system bar insets
 * on top of its XML padding, so content never slides under the firmware
 * navigation bar (bottom), status bar / notification shade (top) or a
 * camera cutout (sides). Pure framework API; pre-API-30 fallback included.
 */
@SuppressLint("NewApi")
fun applySystemBarInsets(root: View) {
    val baseLeft = root.paddingLeft
    val baseTop = root.paddingTop
    val baseRight = root.paddingRight
    val baseBottom = root.paddingBottom
    root.setOnApplyWindowInsetsListener { view, insets ->
        var left = 0
        var top = 0
        var right = 0
        var bottom = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            left = bars.left
            top = bars.top
            right = bars.right
            bottom = bars.bottom
        } else {
            @Suppress("DEPRECATION")
            val bars = insets.systemWindowInsets
            left = bars.left
            top = bars.top
            right = bars.right
            bottom = bars.bottom
        }
        view.setPadding(
            baseLeft + left,
            baseTop + top,
            baseRight + right,
            baseBottom + bottom
        )
        insets
    }
    root.requestApplyInsets()
}
