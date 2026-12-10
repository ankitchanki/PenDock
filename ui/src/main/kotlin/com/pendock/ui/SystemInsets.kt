package com.pendock.ui

import android.app.Activity
import android.os.Build
import android.view.WindowInsets
import android.widget.ScrollView

@Suppress("DEPRECATION")
internal fun Activity.applySystemInsets(scroll: ScrollView) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        // API 30: opt into edge-to-edge and apply system bars and cutouts to the viewport.
        window.setDecorFitsSystemWindows(false)
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            // API 30: typed insets for bars and display cutouts.
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        scroll.requestApplyInsets()
    }
}
