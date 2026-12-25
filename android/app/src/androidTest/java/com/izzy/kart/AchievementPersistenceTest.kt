package com.izzy.kart

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Offline achievements on the phone's own storage: unlocked once, still
 * unlocked (and not announced again) after the app starts over, which a fresh
 * storage and book over the same preferences stand in for. Time Trials bests
 * the book keeps survive the same way.
 */
@RunWith(AndroidJUnit4::class)
class AchievementPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs get() = context.getSharedPreferences("com.izzy.kart.achievements", Context.MODE_PRIVATE)
    private var saved: Map<String, *> = emptyMap<String, Any>()

    @Before fun keepThePlayersOwn() {
        saved = prefs.all.toMap()
        prefs.edit().clear().commit()
    }

    @After fun putThemBack() {
        prefs.edit().clear().apply {
            saved.forEach { (k, v) ->
                @Suppress("UNCHECKED_CAST")
                when (v) {
                    is Boolean -> putBoolean(k, v)
                    is Int -> putInt(k, v)
                    is Long -> putLong(k, v)
                    is String -> putString(k, v)
                    is Set<*> -> putStringSet(k, v as Set<String>)
                }
            }
        }.commit()
    }

    private fun facts(gold: Boolean, best: Int) = AchievementFacts(IntArray(AchievementFacts.SIZE).also { a ->
        if (gold) a[2 * 4 + 1] = 3
        for (t in 0 until 16) a[16 + t] = -1
        a[16 + 4] = best
        a[32] = 0; a[33] = -1; a[34] = -1; a[35] = -1; a[36] = -1
    })

    @Test fun unlocksAndBestsSurviveARestart() {
        val first = AchievementBook(PrefsAchievementStorage(context))
        first.update(facts(gold = false, best = -1))                  // first run: baseline
        val unlocked = first.update(facts(gold = true, best = 9000)).map { it.id }
        assertTrue(unlocked.toString(), "gold_2_1" in unlocked)
        Thread.sleep(200)                                              // apply() is asynchronous

        // The app starts over: new storage, new book, same phone.
        val again = AchievementBook(PrefsAchievementStorage(context))
        assertTrue("gold_2_1" in again.unlocked)
        assertEquals("nothing is announced twice", emptyList<String>(),
            again.update(facts(gold = true, best = 9000)).map { it.id })
        assertEquals(9000, PrefsAchievementStorage(context).bests[4])
    }
}
