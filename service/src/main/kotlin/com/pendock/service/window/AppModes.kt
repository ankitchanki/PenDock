package com.pendock.service.window

internal enum class AppMode { NOTES, BROWSER, READING_MEDIA, IDLE }

internal object AppModes {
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
