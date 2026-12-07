package com.izzy.kart

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.concurrent.thread

/**
 * The one setup job: check the ROM the player picked, extract the game from
 * it, and say when it is ready. It belongs to the app, not to the setup
 * screen: leaving the screen, locking the phone or reopening the app never
 * restarts it or starts a second one, and the screen just shows where it is.
 */
internal object SetupJob {
    /**
     * ART: setup's last step, course art for the title, done by the game
     * itself (MainActivity, SceneryPass) while this job keeps the app running
     * in the foreground, the phone awake and the one notification up to date.
     */
    enum class Phase { IDLE, CHECKING, EXTRACTING, ART, READY, FAILED }

    /** [percent] is -1 until the extractor reports real progress. */
    data class State(val phase: Phase, val percent: Int = -1, val message: String? = null,
                     /** The ROM itself was refused: Retry won't help, choose another file. */
                     val romRefused: Boolean = false)

    @Volatile var state = State(Phase.IDLE)
        private set
    private val listeners = CopyOnWriteArraySet<(State) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    val running get() = state.phase == Phase.CHECKING || state.phase == Phase.EXTRACTING
    /** Any step of setup still going, course art included. */
    val busy get() = running || state.phase == Phase.ART

    /** The game screen (MainActivity) exists / is in front: course art needs the first. */
    @Volatile var hostAlive = false
    @Volatile var hostVisible = false

    /** Course art's place on setup's bar (MainActivity reports it). */
    fun artProgress(percent: Int) {
        val now = state
        if (now.phase == Phase.ART && now.percent != percent) update(State(Phase.ART, percent))
    }

    /** Course art is over; [problem]: why some pictures are missing, or null. */
    fun artDone(problem: String?) {
        if (state.phase == Phase.ART) update(State(Phase.READY, 100, message = problem))
    }

    /** Calls [listener] on the main thread now and on every change; returns the way to stop. */
    fun observe(listener: (State) -> Unit): () -> Unit {
        listeners += listener
        main.post { if (listener in listeners) listener(state) }
        return { listeners -= listener }
    }

    /** How many runs have been claimed. */
    @Volatile var runs = 0
        private set

    /** Claims the job for one run; false if one is already running. */
    @Synchronized fun claim(first: Phase): Boolean {
        if (busy) return false
        runs++
        update(State(first))
        return true
    }

    fun update(next: State) {
        state = next
        main.post { listeners.forEach { it(next) } }
    }

    /** Back to the start after a failure the player has seen (choosing again). */
    @Synchronized fun clearFailure() {
        if (state.phase == Phase.FAILED) update(State(Phase.IDLE))
    }
}

/**
 * Runs [SetupJob] in the foreground, so extraction carries on with the app in
 * the background or the screen locked, and shows its progress in the
 * notification shade (when notifications are allowed; the setup screen shows
 * the same progress either way). Tapping the notification opens setup.
 */
class SetupService : Service() {
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val rom = intent?.getParcelableExtraCompat(EXTRA_ROM)
        // A run was claimed after this was asked for (two asks at once: the
        // screen and a tap): that run was the answer, even if it has already
        // ended by the time this arrives. Never a second run from one ask.
        val asked = intent?.getIntExtra(EXTRA_ASKED_AT_RUN, -1) ?: -1
        val artOnly = intent?.getBooleanExtra(EXTRA_ART_ONLY, false) == true
        val first = when {
            artOnly -> SetupJob.Phase.ART
            rom != null -> SetupJob.Phase.CHECKING
            else -> SetupJob.Phase.EXTRACTING
        }
        val answered = asked >= 0 && asked != SetupJob.runs
        // Already running (a second tap, the screen reopened): keep the one job.
        channel()
        if (answered || !SetupJob.claim(first)) {
            if (!SetupJob.busy) {
                // Started as a foreground service, so it has to say so once
                // (or Android stops the app), then it leaves the shade as it was.
                runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(SetupJob.state), foregroundType())
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                }
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        if (artOnly) SetupJob.update(SetupJob.State(SetupJob.Phase.ART, 0))
        val starting = notification(SetupJob.state)
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, starting, foregroundType()) }
        val wake = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SpaghettiKartTour:setup").apply {
                setReferenceCounted(false)
                acquire(WAKE_LIMIT_MS)
            }
        val runId = SetupJob.runs
        thread(name = "mk64-setup") {
            try {
                if (artOnly) awaitArt() else run(rom)
            } finally {
                if (wake.isHeld) wake.release()
                // Serialize the final notification with MainActivity.onResume.
                // An older run's delayed completion must not touch a newer run.
                main.post {
                    if (runId != SetupJob.runs) return@post
                    val final = SetupJob.state
                    // Course art on its own (an update) leaves nothing in the shade either way.
                    if (ArtPolicy.removeNotification(final.phase == SetupJob.Phase.READY, SetupJob.hostVisible, artOnly)) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        clearNotification(this)
                    } else {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                        post(final)
                    }
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun run(rom: Uri?) {
        if (rom != null) {
            val refused = importRom(rom)
            if (refused != null) {
                SetupJob.update(SetupJob.State(SetupJob.Phase.FAILED, message = refused, romRefused = true))
                return
            }
            SetupJob.update(SetupJob.State(SetupJob.Phase.EXTRACTING))
        }
        if (!GameAssets.romFile(this).isFile) {
            SetupJob.update(SetupJob.State(SetupJob.Phase.FAILED, message = "No ROM has been chosen yet.", romRefused = true))
            return
        }
        post(SetupJob.state)
        var shown = -1
        var postedAt = 0L
        val error = runCatching {
            GameAssets.generateGameArchive(this) { value ->
                if (value > shown) {
                    shown = value
                    SetupJob.update(SetupJob.State(SetupJob.Phase.EXTRACTING, value))
                    // The shade is told at most a few times a second.
                    val now = SystemClock.uptimeMillis()
                    if (now - postedAt > 400) {
                        postedAt = now
                        post(SetupJob.state)
                    }
                }
            }
        }.getOrElse { it.message ?: "Extraction failed." }
        if (error != null) {
            SetupJob.update(SetupJob.State(SetupJob.Phase.FAILED, message = error))
        } else if (CourseArt.follows) {
            // The game takes over on the same bar (MainActivity) and this job
            // keeps it going in the background until the art is done.
            SetupJob.update(SetupJob.State(SetupJob.Phase.ART, CourseArt.ART_START))
            awaitArt()
        } else {
            SetupJob.update(SetupJob.State(SetupJob.Phase.READY, 100))
        }
    }

    /**
     * Setup's course-art step: the game does the work (MainActivity draws it
     * off screen, so it carries on with the app in the background or the phone
     * locked); this keeps the app in the foreground, the phone awake and the
     * notification showing the real progress until the game says it is done.
     */
    private fun awaitArt() {
        val started = SystemClock.uptimeMillis()
        var shown = Int.MIN_VALUE
        var hostLostAt = 0L
        var everHosted = false
        while (SetupJob.state.phase == SetupJob.Phase.ART) {
            val now = SystemClock.uptimeMillis()
            val state = SetupJob.state
            if (state.percent != shown) {
                shown = state.percent
                post(state)
            }
            if (SetupJob.hostAlive) {
                hostLostAt = 0L
                everHosted = true
            } else if (hostLostAt == 0L) {
                hostLostAt = now
            } else if (now - hostLostAt > HOST_GONE_MS) {
                SetupJob.artDone(artDeferredMessage(everHosted))
                break
            }
            if (now - started > ART_LIMIT_MS) {
                SetupJob.artDone("Course art took too long.")
                break
            }
            Thread.sleep(250)
        }
    }

    /** Checks the pick and stores its canonical bytes; returns why it was refused, or null. */
    private fun importRom(uri: Uri): String? = runCatching {
        val target = GameAssets.romFile(this)
        val partial = File(target.parentFile, "${GameAssets.ROM_NAME}.part")
        partial.delete()
        // Read the pick (never more than any N64 ROM could be), check it, and
        // store the canonical .z64 bytes. The picked file is left as it was.
        val bytes = contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "The file couldn't be opened." }
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(1 shl 17)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                buffer.write(chunk, 0, read)
                if (buffer.size() > RomImport.MAX_BYTES) error("That file is too big to be an N64 ROM.")
            }
            buffer.toByteArray()
        }
        val canonical = when (val checked = RomImport.check(bytes)) {
            is RomImport.Result.Rejected -> error(checked.message)
            is RomImport.Result.Ok -> checked.bytes
        }
        FileOutputStream(partial).use { output ->
            output.write(canonical)
            output.fd.sync()
        }
        if (target.exists() && !target.delete()) {
            partial.delete()
            error("Couldn't replace the previous ROM.")
        }
        check(partial.renameTo(target)) { "Couldn't store the ROM in the app's files." }
        null
    }.getOrElse { it.message ?: "That file couldn't be read." }

    private fun foregroundType() = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

    private fun channel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Game setup", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Progress while the game is extracted from your ROM." })
        }
    }

    private fun notification(state: SetupJob.State) = Companion.notification(this, state)

    private fun post(state: SetupJob.State) {
        // Without the permission (or with notifications off) this does nothing;
        // the setup screen shows the same progress.
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification(state)) }
    }

    @Suppress("DEPRECATION")
    private fun Intent.getParcelableExtraCompat(key: String): Uri? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, Uri::class.java) else getParcelableExtra(key)

    companion object {
        const val EXTRA_ROM = "rom"
        private const val EXTRA_ART_ONLY = "artOnly"
        /** Longest the course-art step may keep the phone awake. */
        private const val ART_LIMIT_MS = 6 * 60 * 1000L
        /** Without the game screen this long, the course-art step ends. */
        internal const val HOST_GONE_MS = 10_000L

        /**
         * Why the art waits. It needs the game screen, which Android only lets
         * the app open while it is in front: if the player left during the first
         * moments of extraction (before LauncherActivity handed over), the game
         * screen was never opened and the art can't start until they come back.
         * Either way nothing is lost: the next time the game opens it makes only
         * the missing pictures (CourseArt.needed), before the title.
         */
        internal fun artDeferredMessage(everHosted: Boolean) = if (everHosted) {
            "Course art stopped when the game was closed. Open the game and it finishes the pictures first."
        } else {
            "Course art waits for you: open the game and it makes the course pictures before the title."
        }
        private const val EXTRA_ASKED_AT_RUN = "askedAtRun"
        private const val CHANNEL = "setup"
        private const val NOTIFICATION_ID = 64
        /** Never hold the phone awake longer than this, whatever happens. */
        private const val WAKE_LIMIT_MS = 30 * 60 * 1000L

        /**
         * Starts the job, checking [rom] first if given. Does nothing if one is
         * running, or if a run has been claimed since run [askedAtRun] (the
         * ask has had its answer).
         */
        fun start(context: Context, rom: Uri?, askedAtRun: Int = SetupJob.runs) {
            if (SetupJob.busy) return
            val intent = Intent(context, SetupService::class.java)
            intent.putExtra(EXTRA_ASKED_AT_RUN, askedAtRun) // see onStartCommand
            if (rom != null) {
                intent.putExtra(EXTRA_ROM, rom)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        /**
         * Course art on its own (an install that already has the game): from
         * the game screen while it is in front, as Android requires.
         */
        fun startArt(context: Context) {
            if (SetupJob.busy) return
            val intent = Intent(context, SetupService::class.java).putExtra(EXTRA_ART_ONLY, true)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            }
        }

        /** Clear only setup's own shade entry, including any left by an older build. */
        internal fun clearNotification(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
        }

        internal fun notification(context: Context, state: SetupJob.State): android.app.Notification {
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            when (state.phase) {
                SetupJob.Phase.CHECKING, SetupJob.Phase.IDLE -> builder
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Checking ROM")
                    .setContentText("Making sure it's a supported Mario Kart 64 dump")
                    .setProgress(0, 0, true).setOngoing(true)
                SetupJob.Phase.EXTRACTING -> {
                    // One bar for all of setup: with course art to follow, extraction is its first 85%.
                    val whole = CourseArt.overall(state.percent)
                    builder
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setContentTitle(if (whole >= 0) "Preparing your game · $whole%" else "Preparing your game")
                        .setContentText("Getting the game ready from your ROM")
                        .setProgress(100, whole.coerceAtLeast(0), whole < 0).setOngoing(true)
                }
                SetupJob.Phase.ART -> {
                    val whole = state.percent.coerceIn(0, 100)
                    builder
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setContentTitle("Preparing course art · $whole%")
                        .setContentText("Getting course pictures from your game for the title")
                        .setProgress(100, whole, false).setOngoing(true)
                }
                SetupJob.Phase.READY -> if (state.message != null) builder
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Course art incomplete")
                    .setContentText(state.message)
                    .setAutoCancel(true)
                else builder
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Ready")
                    .setContentText("Tap to start racing")
                    .setAutoCancel(true)
                SetupJob.Phase.FAILED -> builder
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Setup stopped")
                    .setContentText(state.message ?: "Tap to try again")
                    .setAutoCancel(true)
            }
            return builder.build()
        }
    }
}
