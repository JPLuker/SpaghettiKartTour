package com.izzy.kart

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.app.NotificationManagerCompat

/**
 * Setup's "Preparing course art" step, the bookkeeping around SceneryPass:
 * whether the title still needs course pictures, how setup's one progress
 * bar is shared between extraction and course art, and attempts and
 * failures (kept, and written to the race log when it is on). The
 * notification is setup's own (SetupService, phase ART).
 *
 * An install upgraded from an older build that already has a valid ROM and
 * extracted game but no course art does only this step (LauncherActivity
 * goes straight to the game, which shows the setup screen over itself).
 */
internal object CourseArt {
    /** Tries without the player's say-so; after that the title keeps its brand fallback. */
    const val MAX_ATTEMPTS = 2
    /** Where course art starts on setup's bar when it follows extraction. */
    const val ART_START = 85

    private const val PREFS = "com.izzy.kart.prefs"
    // New keys with the new scene folder (SceneStore.DIR): an earlier give-up
    // or failure doesn't stop these stills being taken once.
    private const val ATTEMPTS = "courseStillAttempts"
    private const val FAILED = "courseStillFailed"
    private const val CHANNEL = "setup"
    private const val NOTIFICATION_ID = 64

    /** Set when setup begins: course art will follow extraction on the same bar. */
    @Volatile var follows = false
    /** The game screen may take setup over mid-extraction (cleared if it can't draw off screen). */
    @Volatile var handoff = true

    fun portrait(context: Context) =
        context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    /**
     * The default courses (cup * 4 + course) with no picture in either
     * orientation (SceneStore.usable takes either). Only files are looked at,
     * so it is quick enough before the game starts; the pass itself checks
     * each picture decodes, and an unreadable one is dropped (SceneStore.scene)
     * and so counts as missing next time.
     */
    fun missing(context: Context): List<Int> {
        val store = SceneStore.get(context)
        return SceneryPass.DEFAULT_COURSES.filter { value ->
            val course = CourseNames.cupCourses.getOrNull(value) ?: return@filter false
            !store.has(course, true) && !store.has(course, false)
        }
    }

    /** Course art still to prepare, and tries left to do it unasked. */
    fun needed(context: Context) = attempts(context) < MAX_ATTEMPTS && missing(context).isNotEmpty()

    fun attempts(context: Context) = prefs(context).getInt(ATTEMPTS, 0)

    /** A pass begins: it counts as a try even if the app is closed partway. */
    fun started(context: Context) {
        prefs(context).edit().putInt(ATTEMPTS, attempts(context) + 1).apply()
    }

    /** A pass ended back on the title; [failed] courses got no picture. */
    fun finished(context: Context, failed: List<Int>) {
        val names = failed.mapNotNull { CourseNames.cupCourses.getOrNull(it)?.let(CourseNames::display) }
        prefs(context).edit().apply {
            // All done: a later need (the other orientation) may try again.
            if (failed.isEmpty()) putInt(ATTEMPTS, 0)
            putString(FAILED, names.joinToString(", "))
        }.apply()
    }

    /** Courses the last pass couldn't picture, for the failure screen and the log. */
    fun lastFailed(context: Context): String = prefs(context).getString(FAILED, "").orEmpty()

    /** The player chose to go on without the rest: no more unasked tries. */
    fun givenUp(context: Context) {
        prefs(context).edit().putInt(ATTEMPTS, MAX_ATTEMPTS).apply()
    }

    /** Extraction's [percent] on setup's whole bar. */
    fun overall(percent: Int) = if (follows && percent >= 0) percent * ART_START / 100 else percent

    /** The course-art pass's [progress] (0..1) on setup's whole bar, from [base]. */
    fun overallArt(base: Int, progress: Float) =
        (base + (100 - base) * progress.coerceIn(0f, 1f)).toInt().coerceIn(base, 100)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun channel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Game setup", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Progress while the game is extracted from your ROM." })
        }
    }

    fun clearNotification(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}
