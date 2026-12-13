package com.izzy.kart

import android.content.Context

/**
 * SpaghettiKartTour's Local Achievements: offline, on this phone, no account,
 * points, leaderboards or Hardcore mode, and not RetroAchievements. Our own
 * names and rules, all grounded in what the game has committed:
 *
 *  - cup trophies and Time Trials records as stored in the game's save, and
 *  - each finished Grand Prix, reported when the game saves its trophy
 *    (TourAchievements.c).
 *
 * A practice drive, a quit, a retry or an unfinished cup never reaches those,
 * so nothing is awarded for them, and every achievement unlocks once.
 * Mirror trophies, rocket starts and mini-turbos wait until their game paths
 * and events are verified on a device (docs/ANDROID_HANDOFF.md).
 */
internal data class Achievement(val id: String, val title: String, val description: String, val group: String)

/** Facts from the game (MainActivity.achievementFacts / ACHIEVEMENT_FACTS). */
internal class AchievementFacts(private val raw: IntArray) {
    /** 0 none, 1 bronze, 2 silver, 3 gold. cc: 0 50cc, 1 100cc, 2 150cc, 3 Mirror. */
    fun trophy(cc: Int, cup: Int) = raw.getOrElse(cc * 4 + cup) { 0 }
    /** Best three-lap record in hundredths for course 0..15 (cup * 4 + course), or -1. */
    fun best(track: Int) = raw.getOrElse(16 + track) { -1 }
    val cupSerial get() = raw.getOrElse(32) { 0 }
    val cup get() = raw.getOrElse(33) { -1 }
    val cupClass get() = raw.getOrElse(34) { -1 }
    val cupRank get() = raw.getOrElse(35) { -1 }
    val cupPoints get() = raw.getOrElse(36) { -1 }
    val cupDriver get() = raw.getOrElse(37) { -1 }

    companion object {
        const val SIZE = 38
        const val GOLD = 3
    }
}

internal object AchievementRules {
    val CUPS = listOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup")
    val CLASSES = listOf("50cc", "100cc", "150cc")

    val ALL: List<Achievement> = buildList {
        add(Achievement("first_trophy", "On the Podium", "Finish any Grand Prix in the top three.", "Grand Prix"))
        add(Achievement("perfect_gp", "Clean Sweep", "Win all four races of a Grand Prix: 36 points.", "Grand Prix"))
        CLASSES.forEachIndexed { cc, cls ->
            CUPS.forEachIndexed { cup, name ->
                val eligibleClasses = if (cc < CLASSES.lastIndex) "$cls or higher (excluding Mirror)" else cls
                add(Achievement("gold_${cc}_$cup", "$name · $cls", "Take the gold trophy in the $name at $eligibleClasses.", "Cup golds"))
            }
            add(Achievement("sweep_$cc", "Gold Across $cls", "Take gold in all four cups at $cls.", "Cup golds"))
        }
        add(Achievement("tt_first", "On the Clock", "Set a Time Trials record on any course.", "Time Trials"))
        add(Achievement("tt_cup", "Cup on the Clock", "Set Time Trials records on all four courses of one cup.", "Time Trials"))
        add(Achievement("tt_all", "Full Timesheet", "Set a Time Trials record on all 16 courses.", "Time Trials"))
        add(Achievement("tt_pb", "Beat Yourself", "Improve your own Time Trials record on a course.", "Time Trials"))
    }

    fun byId(id: String) = ALL.firstOrNull { it.id == id }

    /** Everything the save itself shows as done. */
    fun fromSave(f: AchievementFacts): Set<String> = buildSet {
        var anyTrophy = false
        for (cc in 0 until 3) {
            var all = true
            for (cup in 0 until 4) {
                val t = f.trophy(cc, cup)
                if (t > 0) anyTrophy = true
                if (t >= AchievementFacts.GOLD) add("gold_${cc}_$cup") else all = false
            }
            if (all) add("sweep_$cc")
        }
        if (anyTrophy) add("first_trophy")
        val records = (0 until 16).map { f.best(it) > 0 }
        if (records.any { it }) add("tt_first")
        if ((0 until 4).any { cup -> (0 until 4).all { records[cup * 4 + it] } }) add("tt_cup")
        if (records.all { it }) add("tt_all")
    }

    /** A finished Grand Prix, as the game reported it. */
    fun fromCup(f: AchievementFacts): Set<String> = buildSet {
        if (f.cupRank in 0..2) add("first_trophy")
        if (f.cupPoints == 36 && f.cupRank == 0) add("perfect_gp")
    }

    /** A course whose record got faster than the one seen before. */
    fun improved(before: IntArray, f: AchievementFacts): Boolean =
        (0 until 16).any { t -> before.getOrElse(t) { -1 } > 0 && f.best(t) > 0 && f.best(t) < before[t] }
}

/** Where unlocks live: SharedPreferences on the device, a map in tests. */
internal interface AchievementStorage {
    fun unlocked(): Set<String>
    fun unlock(ids: Set<String>)
    var baselined: Boolean
    var bests: IntArray
}

/**
 * Turns facts into one-time unlocks. The first time it ever runs, whatever the
 * save already shows is recorded quietly (no burst of notifications for old
 * trophies); after that, each new unlock is returned once for a notification.
 */
internal class AchievementBook(private val storage: AchievementStorage) {
    // Finished cups are counted per app process: the game's serial starts at 0.
    private var seenSerial = 0

    val unlocked get() = storage.unlocked()

    fun update(f: AchievementFacts): List<Achievement> {
        val have = storage.unlocked()
        val now = AchievementRules.fromSave(f).toMutableSet()
        if (f.cupSerial != seenSerial && f.cupSerial > 0) {
            seenSerial = f.cupSerial
            now += AchievementRules.fromCup(f)
        }
        if (AchievementRules.improved(storage.bests, f)) now += "tt_pb"
        storage.bests = IntArray(16) { f.best(it) }
        val fresh = now - have
        if (!storage.baselined) {
            if (fresh.isNotEmpty()) storage.unlock(fresh)
            storage.baselined = true
            return emptyList()
        }
        if (fresh.isEmpty()) return emptyList()
        storage.unlock(fresh)
        return fresh.mapNotNull { AchievementRules.byId(it) }.sortedBy { AchievementRules.ALL.indexOf(it) }
    }
}

internal class PrefsAchievementStorage(context: Context) : AchievementStorage {
    private val prefs = context.getSharedPreferences("com.izzy.kart.achievements", Context.MODE_PRIVATE)
    override fun unlocked(): Set<String> = prefs.getStringSet("unlocked", emptySet()).orEmpty().toSet()
    override fun unlock(ids: Set<String>) {
        val all = unlocked() + ids
        prefs.edit().putStringSet("unlocked", all).apply {
            ids.forEach { putLong("at_$it", System.currentTimeMillis()) }
        }.apply()
    }
    override var baselined: Boolean
        get() = prefs.getBoolean("baselined", false)
        set(value) { prefs.edit().putBoolean("baselined", value).apply() }
    override var bests: IntArray
        get() = IntArray(16) { prefs.getInt("best_$it", -1) }
        set(value) { prefs.edit().apply { value.forEachIndexed { i, v -> putInt("best_$i", v) } }.apply() }
}
