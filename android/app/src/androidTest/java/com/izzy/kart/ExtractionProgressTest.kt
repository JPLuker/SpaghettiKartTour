package com.izzy.kart

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExtractionProgressTest {
    @Test fun countsDistinctRecipeReadsInExternalStorage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.getExternalFilesDir(null), "progress-test")
        val nested = File(root, "tracks")
        nested.mkdirs()
        val first = File(root, "first.yml")
        val second = File(nested, "second.yaml")
        val config = File(root, "config.yml")
        listOf(first, second, config).forEach { it.writeText("asset: {}") }
        val values = LinkedBlockingQueue<Int>()
        val tracker = ExtractionProgress(root) { values.offer(it) }
        try {
            tracker.start()
            config.readText()
            first.readText()
            first.readText()
            second.readText()
            assertEquals(49, values.poll(5, TimeUnit.SECONDS))
            assertEquals(99, values.poll(5, TimeUnit.SECONDS))
            assertTrue(values.isEmpty())
        } finally {
            tracker.stop()
            root.deleteRecursively()
        }
    }
}
