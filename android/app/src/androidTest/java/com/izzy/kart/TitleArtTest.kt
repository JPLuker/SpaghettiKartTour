package com.izzy.kart

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class TitleArtTest {
    @Test fun onlyThePrivateCandidateContainsTheExactSelectedArtwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val present = context.assets.list("tester-title").orEmpty().contains("cover.jpg")
        assertEquals(BuildConfig.PRIVATE_TITLE, present)
        assertEquals(present, TitleArt.cover(context) != null)
        if (present) {
            val bytes = context.assets.open(TitleArt.BUNDLED).use { it.readBytes() }
            assertEquals("4065ef3268c938777a7c14ae17fbb36c5685fb5f6bb826b2ad9a42ea2f73c6fc",
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        }
        assertFalse(context.assets.list("title").orEmpty().contains("cover.webp"))
    }
}
