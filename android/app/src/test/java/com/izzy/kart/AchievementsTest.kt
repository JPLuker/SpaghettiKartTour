package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementsTest {
    private class Memory : AchievementStorage {
        val set = mutableSetOf<String>()
        override fun unlocked() = set.toSet()
        override fun unlock(ids: Set<String>) { set += ids }
        override var baselined = false
        override var bests = IntArray(16) { -1 }
    }

    /** Facts: [trophies cc-major 16][bests 16][serial, cup, class, rank, points, driver]. */
    private fun facts(trophies: Map<Pair<Int, Int>, Int> = emptyMap(), bests: Map<Int, Int> = emptyMap(),
                      serial: Int = 0, cup: Int = -1, cls: Int = -1, rank: Int = -1, points: Int = -1) =
        AchievementFacts(IntArray(AchievementFacts.SIZE).also { a ->
            trophies.forEach { (k, v) -> a[k.first * 4 + k.second] = v }
            for (t in 0 until 16) a[16 + t] = bests[t] ?: -1
            a[32] = serial; a[33] = cup; a[34] = cls; a[35] = rank; a[36] = points; a[37] = 0
        })

    private fun book(): Pair<AchievementBook, Memory> {
        val m = Memory()
        val b = AchievementBook(m)
        b.update(facts())       // first run on an empty save: baseline, nothing to announce
        return b to m
    }

    @Test fun existingTrophiesAreRecordedQuietlyOnFirstRun() {
        val m = Memory()
        val b = AchievementBook(m)
        val first = b.update(facts(trophies = mapOf((0 to 0) to 3)))
        assertTrue(first.isEmpty())
        assertTrue("gold_0_0" in m.set && "first_trophy" in m.set)
    }

    @Test fun goldAndSweepUnlockOnceFromTheSave() {
        val (b, _) = book()
        assertEquals(listOf("first_trophy", "gold_2_1"), b.update(facts(trophies = mapOf((2 to 1) to 3))).map { it.id })
        assertTrue(b.update(facts(trophies = mapOf((2 to 1) to 3))).isEmpty())   // no duplicates
        val all = (0 until 4).associate { (2 to it) to 3 }
        assertTrue(b.update(facts(trophies = all)).map { it.id }.containsAll(listOf("gold_2_0", "sweep_2")))
        // Silver doesn't count as gold; Mirror trophies aren't awarded yet.
        val (b2, _) = book()
        assertEquals(listOf("first_trophy"), b2.update(facts(trophies = mapOf((0 to 0) to 2, (3 to 0) to 3))).map { it.id })
    }

    @Test fun perfectGrandPrixOnlyFromAFinishedCup() {
        val (b, _) = book()
        // A finished cup with 36 points: once.
        assertTrue("perfect_gp" in b.update(facts(serial = 1, cup = 0, cls = 2, rank = 0, points = 36)).map { it.id })
        assertTrue(b.update(facts(serial = 1, cup = 0, cls = 2, rank = 0, points = 36)).isEmpty())
        // 35 points, or no finished cup (serial 0: practice, quit, retry): nothing.
        val (b2, _) = book()
        assertTrue("perfect_gp" !in b2.update(facts(serial = 1, rank = 0, points = 35)).map { it.id })
        assertTrue(b2.update(facts(serial = 0, rank = 0, points = 36)).none { it.id == "perfect_gp" })
    }

    @Test fun timeTrialsMilestonesAndPersonalBests() {
        val (b, _) = book()
        assertEquals(listOf("tt_first"), b.update(facts(bests = mapOf(0 to 9000))).map { it.id })
        assertTrue(b.update(facts(bests = mapOf(0 to 9000))).isEmpty())          // same record: nothing
        assertEquals(listOf("tt_pb"), b.update(facts(bests = mapOf(0 to 8800))).map { it.id })
        val cup = (0 until 4).associateWith { 9000 }
        assertEquals(listOf("tt_cup"), b.update(facts(bests = cup + (0 to 8800))).map { it.id })
        val all = (0 until 16).associateWith { 9000 }
        assertTrue("tt_all" in b.update(facts(bests = all + (0 to 8800))).map { it.id })
    }

    @Test fun everyAchievementHasItsOwnIdAndWords() {
        val ids = AchievementRules.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(21, ids.size)
        AchievementRules.ALL.forEach { assertTrue(it.title.isNotBlank() && it.description.endsWith(".")) }
    }
}
