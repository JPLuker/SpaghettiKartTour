package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * The title's own picture (TitleArt): what the player picks is copied into the
 * app's private files and shown; not-a-picture is refused with the old choice
 * kept; Default removes only that copy. Skipped where a picture is already
 * chosen, so a tester's choice is never touched.
 */
@RunWith(AndroidJUnit4::class)
class TitleArtTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun png(w: Int, h: Int, color: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test fun aChosenPictureIsKeptShownAndCanBeReset() {
        assumeFalse("a title picture is already chosen here", TitleArt.file(context).exists())
        try {
            assertNull(TitleArt.load(context))
            assertTrue(TitleArt.save(context, png(640, 480, Color.BLUE).inputStream()))
            val shown = TitleArt.load(context)
            assertNotNull(shown)
            assertEquals(640, shown!!.width)
            assertEquals(480, shown.height)
            assertTrue("kept in the app's own files", TitleArt.file(context).path.startsWith(context.filesDir.path))
            // Not a picture: refused, the choice kept.
            assertFalse(TitleArt.save(context, "not a picture".toByteArray().inputStream()))
            assertEquals(Color.BLUE, TitleArt.load(context)!!.getPixel(10, 10))
            // A very large one is scaled down to the screen's size at most.
            assertTrue(TitleArt.save(context, png(4800, 3600, Color.RED).inputStream()))
            val big = TitleArt.load(context)!!
            assertTrue("${big.width}x${big.height}", maxOf(big.width, big.height) <= TitleArt.MAX_SIDE)
            assertEquals(Color.RED, big.getPixel(5, 5))
            TitleArt.clear(context)
            assertNull("back to the branded cover", TitleArt.load(context))
            assertFalse(TitleArt.file(context).exists())
        } finally {
            TitleArt.clear(context)
        }
    }

    /**
     * The order the title picks its cover in: the player's picture over the bundled scene,
     * the bundled scene over the branded cover. This build ships no bundled scene (no cleared
     * art yet, docs/ASSETS.md), so without a picture of their own the title is branded.
     */
    @Test fun thePlayersPictureComesFirstThenTheBundledScene() {
        assumeFalse("a title picture is already chosen here", TitleArt.file(context).exists())
        val bundled = TitleArt.bundled(context)
        val shipped = runCatching { context.assets.open(TitleArt.BUNDLED).close(); true }.getOrDefault(false)
        assertEquals("a bundled scene shows only with its provenance", shipped && runCatching {
            context.assets.open(TitleArt.PROVENANCE).close(); true }.getOrDefault(false), bundled != null)
        try {
            if (bundled == null) assertNull("branded cover by default", TitleArt.cover(context))
            else assertTrue("the bundled scene by default", TitleArt.cover(context) === bundled)
            assertTrue(TitleArt.save(context, png(320, 240, Color.GREEN).inputStream()))
            assertEquals("the player's own picture comes first", Color.GREEN, TitleArt.cover(context)!!.getPixel(4, 4))
        } finally {
            TitleArt.clear(context)
        }
        if (bundled == null) assertNull(TitleArt.cover(context)) else assertTrue(TitleArt.cover(context) === bundled)
    }
}
