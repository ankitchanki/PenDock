package com.pendock.core.profile

import com.pendock.core.action.PenAction
import com.pendock.core.action.PenAction.*
import kotlinx.serialization.Serializable

@Serializable
enum class AppMode { NOTES, BROWSER, READING_MEDIA, IDLE }

fun AppMode.dockTools(): List<PenAction> = when (this) {
    AppMode.NOTES -> listOf(UNDO, REDO, SCROLL_DOWN, PEN)
    AppMode.BROWSER -> listOf(SCROLL_DOWN, BACK, FORWARD, RELOAD, NEW_TAB)
    AppMode.READING_MEDIA -> listOf(SCROLL_DOWN, HIGHLIGHT, SCREENSHOT, PLAY_PAUSE, SEEK_FORWARD)
    AppMode.IDLE -> listOf(UNDO, REDO, SCROLL_DOWN, PEN, BACK, SCREENSHOT)
}

object AppModes {
    private val defaults = mapOf(
        AppMode.NOTES to setOf(
            "com.samsung.android.app.notes", "com.microsoft.office.onenote", "com.goodnotes.android.app",
            "org.krita", "com.adsk.sketchbook",
        ),
        AppMode.BROWSER to setOf("com.android.chrome", "com.microsoft.emmx", "com.brave.browser", "com.sec.android.app.sbrowser"),
        AppMode.READING_MEDIA to setOf("com.xodo.pdf.reader", "com.adobe.reader", "com.google.android.youtube"),
    ).flatMap { (mode, packages) -> packages.map { it to mode } }.toMap()

    fun forPackage(packageName: String): AppMode = defaults[packageName] ?: AppMode.IDLE
}
