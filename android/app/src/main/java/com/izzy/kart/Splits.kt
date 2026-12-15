package com.izzy.kart

import com.izzy.kart.TourState.Companion as S

/**
 * Time Trial splits: for each course and set of race rules, the lap splits of
 * the best complete, valid run. A split is the game clock (hundredths) when a
 * lap was completed, as the game records it, so a delta at lap n is the
 * difference in cumulative race time at that line.
 *
 * Kept apart from the game's own records (its save file), which this never
 * reads or writes: an install that only has legacy best times simply has no
 * splits to compare with yet, and shows no delta until a run here completes.
 */
internal class SplitBook(private val store: Store) {
    interface Store {
        fun get(key: String): String?
        fun put(key: String, value: String)
    }

    /** The best run's three splits for [key], or null if there is none (or it doesn't read as one). */
    fun best(key: String): IntArray? {
        val parts = store.get(key)?.split(',') ?: return null
        val splits = parts.map { it.toIntOrNull() ?: return null }.toIntArray()
        return if (valid(splits)) splits else null
    }

    /**
     * A complete run: kept if valid and faster overall than the one stored
     * (an equal time keeps the older run). Returns whether it was kept.
     */
    fun offer(key: String, splits: IntArray): Boolean {
        if (!valid(splits)) return false
        val old = best(key)
        if (old != null && old[LAPS - 1] <= splits[LAPS - 1]) return false
        store.put(key, splits.joinToString(","))
        return true
    }

    companion object {
        const val LAPS = 3
        /** The game's clock stops at 99'59"99. */
        const val MAX_TIME = 599_999

        fun key(course: String, rules: Int) = "tt.$rules.$course"

        /** Three laps, each split later than the last, all on the game's clock. */
        fun valid(splits: IntArray) = splits.size == LAPS && splits[0] > 0 &&
            (1 until LAPS).all { splits[it] > splits[it - 1] } && splits[LAPS - 1] <= MAX_TIME

        /**
         * Delta text: never by colour alone. Negative is ahead of the best
         * run ("-0.42 AHEAD"), positive behind ("+1.05 BEHIND").
         */
        fun describe(delta: Int): String {
            val a = kotlin.math.abs(delta)
            val number = "${a / 100}.${(a % 100).toString().padStart(2, '0')}"
            return when {
                delta < 0 -> "-$number AHEAD"
                delta > 0 -> "+$number BEHIND"
                else -> "$number EVEN"
            }
        }
    }
}

/**
 * Follows one Time Trials race at a time (refresh by refresh) against the
 * best run that was stored when the race began. The baseline never changes
 * during a race, even if this race is about to beat it.
 *
 * Only a run that completes all three laps, under the rules it started with,
 * and isn't Practice Drive, is offered to the book. A retry, a quit, a pause
 * that quits, or leaving the race before the line stores nothing.
 */
internal class SplitTracker(private val book: SplitBook, private val course: () -> String) {
    /** The latest lap's comparison, to show for a moment. */
    class Delta(val lap: Int, val delta: Int) {
        val text get() = "LAP $lap  ${SplitBook.describe(delta)}"
        val ahead get() = delta < 0
    }

    private var key: String? = null
    private var rules = 0
    private var baseline: IntArray? = null
    private var seen = 0
    private var stored = false
    private var lastRaceState = 0

    /** The latest delta (null before the first lap, without a comparable run, or outside Time Trials). */
    var latest: Delta? = null
        private set

    /** The run in progress compares with a stored run. */
    val comparing get() = key != null && baseline != null

    fun update(state: TourState) {
        val timeTrial = state.mode == S.TIME_TRIALS && !state.practice && !state.scenery &&
            (state.screen == S.RACE || state.screen == S.PAUSED || state.screen == S.RESULTS)
        if (!timeTrial) {
            end()
            lastRaceState = 0
            return
        }
        val splits = state.splits
        // A new race: first entry, or a retry (the grid again, the game's laps start over).
        val regrid = lastRaceState >= S.RACE_IN_PROGRESS && state.raceState in S.RACE_SETUP..S.RACE_STAGING
        lastRaceState = state.raceState
        if (key == null || regrid || splits.size < seen) {
            end()
            // Only from the grid or the race itself, before any lap: never join a race half run.
            if (state.raceState !in S.RACE_SETUP..S.RACE_IN_PROGRESS || splits.isNotEmpty()) return
            rules = state.rules
            key = SplitBook.key(course(), rules)
            baseline = book.best(key!!)
        }
        val k = key ?: return
        if (state.rules != rules) {
            // The rules changed mid-race: nothing here compares or counts any more.
            baseline = null
            stored = true
        }
        if (splits.size > seen) {
            val lap = splits.size
            val base = baseline
            latest = if (base != null) Delta(lap, splits[lap - 1] - base[lap - 1]) else null
            seen = lap
            if (lap == SplitBook.LAPS && !stored) {
                stored = true
                book.offer(k, splits)
            }
        }
    }

    private fun end() {
        key = null
        baseline = null
        seen = 0
        stored = false
        latest = null
    }
}

/** The split book on this phone: its own preferences file, apart from the game's save. */
internal class PrefsSplitStore(context: android.content.Context) : SplitBook.Store {
    private val prefs = context.getSharedPreferences("com.izzy.kart.splits", android.content.Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}

/**
 * The latest lap's comparison with the best run, under the race HUD's top
 * row: "LAP 2  -0.42 AHEAD" on green, "+1.05 BEHIND" on red. The words carry
 * the meaning; the colour only repeats it.
 */
internal class SplitBadgeView(context: android.content.Context) : android.view.View(context) {
    private val kit = UiKit.get(context)
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    var delta: SplitTracker.Delta? = null
        set(value) { if (field !== value) { field = value; contentDescription = value?.text; invalidate() } }
    /** Where the badge's top edge goes, in this view's coordinates (TourUi: under the top row). */
    var badgeTop = 0f

    /** The laid-out badge (for tests). */
    internal val badge = android.graphics.RectF()

    override fun onDraw(canvas: android.graphics.Canvas) {
        val d = delta ?: return
        val size = kit.dp(17f)
        paint.typeface = kit.display
        paint.textSize = size
        val textW = paint.measureText(d.text)
        val h = size * 1.9f
        val w = textW + size * 1.6f
        badge.set((width - w) / 2, badgeTop, (width + w) / 2, badgeTop + h)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = when {
            d.delta < 0 -> 0xe61b7a3a.toInt()
            d.delta > 0 -> 0xe6a3242b.toInt()
            else -> 0xe60e1730.toInt()
        }
        canvas.drawRoundRect(badge, h / 2, h / 2, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = kit.dp(2f)
        paint.color = 0xd9ffffff.toInt()
        canvas.drawRoundRect(badge, h / 2, h / 2, paint)
        kit.label(canvas, d.text, badge.centerX(), badge.centerY() + size * 0.36f, size, android.graphics.Color.WHITE,
            kit.display, android.graphics.Paint.Align.CENTER, shadow = true)
    }
}
