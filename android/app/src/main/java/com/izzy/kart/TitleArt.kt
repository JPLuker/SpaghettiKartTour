package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Only the private candidate can contain Joseph's exact cover. Legacy user files are never opened. */
internal object TitleArt {
    const val BUNDLED = "tester-title/cover.jpg"
    private var cached: Bitmap? = null
    fun isBundled(picture: Bitmap) = cached === picture
    fun cover(context: Context): Bitmap? {
        if (!BuildConfig.PRIVATE_TITLE) return null
        return cached ?: context.assets.open(BUNDLED).use { BitmapFactory.decodeStream(it) }.also { cached = it }
    }
}
