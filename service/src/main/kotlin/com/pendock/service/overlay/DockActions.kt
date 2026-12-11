package com.pendock.service.overlay

import android.content.Context
import com.pendock.core.action.PenAction
import com.pendock.service.R

internal fun PenAction.icon(): Int = when (this) {
    PenAction.BACK, PenAction.SEEK_BACKWARD -> R.drawable.ic_overlay_back
    PenAction.FORWARD -> R.drawable.ic_overlay_forward
    PenAction.RELOAD -> R.drawable.ic_overlay_reload
    PenAction.NEW_TAB -> R.drawable.ic_overlay_tab
    PenAction.SCREENSHOT -> R.drawable.ic_overlay_screenshot
    PenAction.PLAY_PAUSE -> R.drawable.ic_overlay_media
    PenAction.SEEK_FORWARD -> R.drawable.ic_overlay_seek
    PenAction.SCROLL_UP -> R.drawable.ic_overlay_scroll_up
    PenAction.SCROLL_DOWN -> R.drawable.ic_overlay_scroll_menu
    PenAction.UNDO -> R.drawable.ic_overlay_undo
    PenAction.REDO -> R.drawable.ic_overlay_redo
    PenAction.HIGHLIGHT, PenAction.HIGHLIGHTER -> R.drawable.ic_overlay_highlight
    PenAction.LASSO -> R.drawable.ic_overlay_lasso
    PenAction.PEN_WIDTH_2PT -> R.drawable.ic_overlay_thin
    PenAction.PEN_WIDTH_5PT -> R.drawable.ic_overlay_thick
    PenAction.HOME -> R.drawable.ic_overlay_home
    PenAction.RECENTS -> R.drawable.ic_overlay_recents
    else -> if (inkColor != null) R.drawable.ic_overlay_swatch else R.drawable.ic_overlay_pen
}

internal fun PenAction.labelId(): Int = when (this) {
    PenAction.BACK -> R.string.overlay_back
    PenAction.FORWARD -> R.string.overlay_forward
    PenAction.RELOAD -> R.string.overlay_reload
    PenAction.NEW_TAB -> R.string.overlay_tab
    PenAction.SCREENSHOT -> R.string.overlay_screenshot
    PenAction.PLAY_PAUSE -> R.string.overlay_media
    PenAction.SEEK_FORWARD -> R.string.overlay_seek
    PenAction.SEEK_BACKWARD -> R.string.dock_seek_back
    PenAction.SCROLL_UP -> R.string.overlay_scroll_up
    PenAction.SCROLL_DOWN -> R.string.overlay_scrolling
    PenAction.UNDO -> R.string.overlay_undo
    PenAction.REDO -> R.string.overlay_redo
    PenAction.PEN -> R.string.overlay_pen_select
    PenAction.HIGHLIGHT -> R.string.overlay_highlight
    PenAction.HIGHLIGHTER -> R.string.overlay_highlighter
    PenAction.LASSO -> R.string.overlay_lasso
    PenAction.PEN_WIDTH_2PT -> R.string.overlay_thin
    PenAction.PEN_WIDTH_5PT -> R.string.overlay_thick
    PenAction.PEN_BLACK -> R.string.overlay_black
    PenAction.PEN_BLUE -> R.string.overlay_blue
    PenAction.PEN_RED -> R.string.overlay_red
    PenAction.PEN_YELLOW -> R.string.dock_yellow
    PenAction.PEN_GREEN -> R.string.dock_green
    PenAction.PEN_PURPLE -> R.string.dock_purple
    PenAction.PEN_CYAN -> R.string.dock_cyan
    PenAction.PEN_PINK -> R.string.dock_pink
    PenAction.HOME -> R.string.dock_home
    PenAction.RECENTS -> R.string.dock_recents
}

internal fun PenAction.label(context: Context): String = context.getString(labelId())
