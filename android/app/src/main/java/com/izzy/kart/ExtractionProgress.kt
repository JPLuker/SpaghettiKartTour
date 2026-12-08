package com.izzy.kart

import android.os.FileObserver
import java.io.File

/** Counts distinct recipe reads. Archive finalization owns the final percentage point. */
internal class ExtractionProgress(root: File, report: (Int) -> Unit) {
    private val recipes = root.walkTopDown().filter {
        it.isFile && it.name != "config.yml" && it.extension in setOf("yaml", "yml")
    }.toSet()
    val hasRecipes get() = recipes.isNotEmpty()
    private val remaining = recipes.toMutableSet()
    private val observers = recipes.groupBy { it.parentFile!! }.keys.map { folder ->
        @Suppress("DEPRECATION")
        object : FileObserver(folder.absolutePath, CLOSE_NOWRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == null) return
                synchronized(remaining) {
                    if (remaining.remove(File(folder, path))) {
                        report(99 * (recipes.size - remaining.size) / recipes.size)
                    }
                }
            }
        }
    }

    fun start() = observers.forEach { it.startWatching() }
    fun stop() = observers.forEach { it.stopWatching() }
}
