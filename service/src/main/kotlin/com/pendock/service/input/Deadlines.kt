package com.pendock.service.input

import android.os.Handler
import android.os.SystemClock

internal class Deadlines(private val handler: Handler) {
    private data class Item(val time: Long, val run: () -> Unit)
    private val items = mutableMapOf<Any, Item>()

    private val wake = Runnable {
        val now = SystemClock.uptimeMillis()
        val due = items.toList().filter { (_, item) -> item.time <= now }.sortedBy { (_, item) -> item.time }
        for ((key, item) in due) {
            if (items.remove(key, item)) item.run()
        }
        arm()
    }

    fun set(key: Any, time: Long, run: () -> Unit) {
        items[key] = Item(time, run)
        arm()
    }

    fun remove(key: Any) {
        items.remove(key)
        arm()
    }

    fun clear() {
        items.clear()
        handler.removeCallbacks(wake)
    }

    private fun arm() {
        handler.removeCallbacks(wake)
        val next = items.values.minOfOrNull(Item::time) ?: return
        handler.postAtTime(wake, next)
    }
}
