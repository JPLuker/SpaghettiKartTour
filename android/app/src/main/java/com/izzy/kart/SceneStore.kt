package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.HandlerThread
import java.io.File
import java.io.FileOutputStream

/**
 * Sharp, HUD-free course stills for the menus, captured from the player's own
 * game by setup's course-art pass (SceneryPass): on each course's starting
 * grid the showcase camera (GameCamera.cpp, TourShowcaseCamera) frames the
 * course, the game drops its HUD, road guide and intro text for a few frames,
 * and the game's surface (not the app's overlay) is copied at full screen
 * resolution. One picture per course is kept in the app's private files;
 * nothing is bundled and nothing comes from a player's race.
 *
 * A course with no picture shows the menus' cup card instead; the game's own
 * small course previews are never enlarged to stand in for one.
 */
internal class SceneStore private constructor(context: Context) {
    /**
     * Versioned: only stills from the current capture (the showcase camera, shot
     * wide, HUD and course intro hidden) are ever read. Older folders (race grid
     * grabs, tall frames) are left exactly as they are, never read and never
     * deleted: an update touches none of the player's existing files.
     */
    private val dir = prepare(context.filesDir)
    /** Decoded scenes by file name, with the file's timestamp so a replaced file is decoded again. */
    private val cache = HashMap<String, Pair<Long, Bitmap>>()

    /** Course name ("Luigi Raceway") to its file key ("luigiraceway"). */
    fun key(course: String) = course.lowercase().filter { it.isLetterOrDigit() }

    private fun file(course: String, portrait: Boolean) = File(dir, "${key(course)}_${if (portrait) "p" else "l"}.webp")

    fun has(course: String, portrait: Boolean) = course.isNotBlank() && file(course, portrait).isFile

    /** True if a usable scene can be shown for [course] (either orientation). */
    fun usable(course: String, portrait: Boolean) = course.isNotBlank() && scene(course, portrait) != null

    /** The scene for [course], preferring the given orientation; null if never captured. */
    fun scene(course: String, portrait: Boolean): Bitmap? = synchronized(cache) {
        val wanted = file(course, portrait)
        val other = file(course, !portrait)
        for (f in listOf(wanted, other)) {
            if (!f.isFile) continue
            val stamp = f.lastModified()
            cache[f.name]?.let { (at, bitmap) -> if (at == stamp) return bitmap }
            val bitmap = runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()
            if (bitmap != null && bitmap.width >= MIN_SIDE && bitmap.height >= MIN_SIDE) {
                cache[f.name] = stamp to bitmap
                return bitmap
            }
            // Unreadable or too small to be a real capture: drop it so the
            // menus fall back to the brand background and the next race
            // captures it again. Only this scene file is touched.
            runCatching { f.delete() }
            cache.remove(f.name)
        }
        null
    }

    /**
     * The most recently captured course key that has a usable scene, preferring
     * [portrait]'s orientation; null if none. The title shows the player's latest race.
     */
    fun latest(portrait: Boolean): String? {
        val files = dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".webp") }
            .sortedByDescending { it.lastModified() }
        val suffix = if (portrait) "_p.webp" else "_l.webp"
        val ordered = files.filter { it.name.endsWith(suffix) } + files.filterNot { it.name.endsWith(suffix) }
        return ordered.map { it.name.substringBefore('_') }.firstOrNull { usable(it, portrait) }
    }

    /** Every captured course key, best for [portrait] first. */
    fun captured(): Set<String> = dir.list().orEmpty().mapNotNull { it.substringBefore('_').takeIf { k -> k.isNotEmpty() } }.toSet()

    /**
     * Stores a frame the game read for [course] (TourCapture.cpp): [rgba] is
     * [width] x [height] RGBA rows, bottom row first as GL reads them. The
     * orientation is the frame's own. Decoding, the blank check and the file
     * write happen on the worker thread; [done] is called there with the result.
     */
    fun save(rgba: ByteArray, width: Int, height: Int, course: String, done: (Boolean) -> Unit = {}) {
        if (width <= 0 || height <= 0 || course.isBlank() || rgba.size < width * height * 4) return done(false)
        worker.post {
            val ok = runCatching {
                val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                raw.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rgba, 0, width * height * 4))
                // GL's rows run bottom-up; the game's frame has no transparency.
                val flip = android.graphics.Matrix().apply { preScale(1f, -1f) }
                val full = Bitmap.createBitmap(raw, 0, 0, width, height, flip, false)
                raw.recycle()
                full.setHasAlpha(false)
                if (blank(full)) return@runCatching false
                val bitmap = shrink(full)
                val f = file(course, height > width)
                val tmp = File(f.path + ".part")
                FileOutputStream(tmp).use { bitmap.compress(webp(), 90, it) }
                check(tmp.renameTo(f))
                synchronized(cache) { cache.remove(f.name) }
                true
            }.getOrDefault(false)
            done(ok)
        }
    }

    /**
     * At most [MAX_WIDTH] wide, halving first while it is more than twice that,
     * so it stays sharp. The menus' cards are smaller than a phone screen; a
     * full-screen still for every course would hold far more memory than they
     * can show (16 x 2400x1080 is about 166 MB decoded).
     */
    private fun shrink(full: Bitmap): Bitmap {
        if (full.width <= MAX_WIDTH) return full
        var step = full
        while (step.width / 2 >= MAX_WIDTH) {
            val half = Bitmap.createScaledBitmap(step, step.width / 2, step.height / 2, true)
            if (step !== full) step.recycle()
            step = half
        }
        if (step.width == MAX_WIDTH) return step
        val height = (step.height.toLong() * MAX_WIDTH / step.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(step, MAX_WIDTH, height, true).also { if (step !== full && it !== step) step.recycle() }
    }

    /** A black or single-colour frame (fade, loading) isn't worth keeping. */
    private fun blank(bitmap: Bitmap): Boolean {
        val step = maxOf(1, minOf(bitmap.width, bitmap.height) / 24)
        var lit = 0
        var total = 0
        var first = -1
        var varied = false
        var y = step / 2
        while (y < bitmap.height) {
            var x = step / 2
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                if (first == -1) first = p else if (p != first) varied = true
                val luma = ((p shr 16 and 0xff) * 3 + (p shr 8 and 0xff) * 6 + (p and 0xff)) / 10
                if (luma > 24) lit++
                total++
                x += step
            }
            y += step
        }
        return !varied || lit < total / 4
    }

    @Suppress("DEPRECATION")
    private fun webp() = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    companion object {
        /** Real captures are full-screen; anything smaller is a broken file. */
        const val MIN_SIDE = 240
        /** Stills are kept at most this wide: a card's width on a phone, a little over. */
        const val MAX_WIDTH = 1440
        /** Scene folder, versioned (see [dir]). */
        const val DIR = "scenes4"

        /** The current folder under [filesDir], made if missing; nothing else there is touched. */
        internal fun prepare(filesDir: File): File = File(filesDir, DIR).apply { mkdirs() }
        private val worker by lazy { Handler(HandlerThread("tour-scenes").apply { start() }.looper) }
        @Volatile private var shared: SceneStore? = null
        fun get(context: Context): SceneStore = shared ?: synchronized(this) {
            shared ?: SceneStore(context.applicationContext).also { shared = it }
        }
    }
}
