package com.izzy.kart

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * One half of the two-version update check (android/tests/upgrade_check.sh),
 * which installs build A, runs `seed`, updates to build B in place and runs
 * `verify`. Synthetic data only, in every place real data lives: the app's
 * settings and achievements preferences, a save-sized file in the game
 * folder, course pictures in the older scene folders (scenes2, and scenes3
 * with a real still named for a course), the player's own title picture
 * (files/title/cover.png, as 1105's Settings › Title picture stores it), and a tester token (a fixture,
 * never a real one) under its Android Keystore key. Skipped unless the script
 * passes `upgradeStep`, so the ordinary suite never writes any of it.
 *
 * `verify` first starts and draws the updated app's menus (the title and a
 * cup picker), so anything that start-up would delete or rewrite is caught by
 * the checks that follow: older builds' still caches (scenes2, scenes3) stay
 * byte for byte, the title shows the player's own picture, and the cup picker
 * shows the app's own card, never those cached stills.
 */
@RunWith(AndroidJUnit4::class)
class UpgradeDataTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val probe = "upgradeProbe"
    private val fixtureToken = "github_pat_" + "UPGRADEFIXTURE".repeat(2) + "_not_a_real_token"

    /** Deterministic bytes, so seed and verify agree without passing data around. */
    private fun bytes(label: String, size: Int): ByteArray {
        val out = ByteArray(size)
        var block = MessageDigest.getInstance("SHA-256").digest(label.toByteArray())
        var i = 0
        while (i < size) {
            block.copyInto(out, i, 0, minOf(block.size, size - i))
            i += block.size
            block = MessageDigest.getInstance("SHA-256").digest(block)
        }
        return out
    }

    private val saveFile get() = File(GameAssets.gameDir(context), "upgrade-probe.sav")
    private val sceneFile get() = File(File(context.filesDir, "scenes2"), "upgrade-probe.webp")
    /** A real, decodable still in the folder build 1103 used, named as it named Luigi Raceway's. */
    private val staleStill get() = File(File(context.filesDir, "scenes3"), "luigiraceway_l.webp")
    /** Where 1105 keeps the player's title picture (TitleArt.file), written here by path so any build can seed it. */
    private val titlePicture get() = File(File(context.filesDir, "title"), "cover.png")
    private val titleColor = android.graphics.Color.rgb(20, 180, 90)
    private fun sha(data: ByteArray) = TesterUpdates.toHex(MessageDigest.getInstance("SHA-256").digest(data))
    private val settings get() = context.getSharedPreferences("com.izzy.kart.prefs", Context.MODE_PRIVATE)
    private val achievements get() = context.getSharedPreferences("com.izzy.kart.achievements", Context.MODE_PRIVATE)

    private fun step(): String? = args.getString("upgradeStep")

    // BuildConfig's fields are compile-time constants, so this test APK carries build A's values
    // baked in. After the update, only the installed package and the app's own class know B's.
    @Suppress("DEPRECATION")
    private fun installedVersion(): Int = context.packageManager.getPackageInfo(context.packageName, 0).versionCode

    private fun installedGitSha(): String =
        BuildConfig::class.java.getField("GIT_SHA").get(null) as String // read at run time from the app's class

    @Test fun seed() {
        assumeTrue("run by upgrade_check.sh", step() == "seed")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        settings.edit().putString(probe, "settings survive").putInt("$probe.version", installedVersion())
            .putLong("$probe.firstInstall", info.firstInstallTime).commit()
        achievements.edit().putBoolean(probe, true).commit()
        saveFile.writeBytes(bytes("save", 16 * 1024))
        sceneFile.parentFile!!.mkdirs()
        sceneFile.writeBytes(bytes("scene", 48 * 1024))
        staleStill.parentFile!!.mkdirs()
        val still = android.graphics.Bitmap.createBitmap(1280, 576, android.graphics.Bitmap.Config.ARGB_8888)
            .apply { eraseColor(android.graphics.Color.rgb(200, 30, 160)) }
        staleStill.outputStream().use { still.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        settings.edit().putString("$probe.staleStill", sha(staleStill.readBytes())).commit()
        titlePicture.parentFile!!.mkdirs()
        val picture = android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888)
            .apply { eraseColor(titleColor) }
        titlePicture.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        settings.edit().putString("$probe.titlePicture", sha(titlePicture.readBytes())).commit()
        assertTrue("the fixture token stores under its Keystore key", TesterToken.save(context, fixtureToken))
        expectVersion()
        println("UPGRADE-SEED versionCode=${installedVersion()} gitSha=${installedGitSha()}")
    }

    @Test fun verify() {
        assumeTrue("run by upgrade_check.sh", step() == "verify")
        expectVersion()
        startMenus()
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals("settings", "settings survive", settings.getString(probe, null))
        val seededAt = settings.getInt("$probe.version", -1)
        assertTrue("seeded by an older build ($seededAt) than this one (${installedVersion()})",
            seededAt in 1 until installedVersion())
        assertEquals("updated in place, not reinstalled", settings.getLong("$probe.firstInstall", -1), info.firstInstallTime)
        assertTrue("achievements", achievements.getBoolean(probe, false))
        assertArrayEquals("save file", bytes("save", 16 * 1024), saveFile.readBytes())
        assertArrayEquals("course picture (scenes2)", bytes("scene", 48 * 1024), sceneFile.readBytes())
        assertTrue("scenes3 kept", staleStill.isFile)
        assertEquals("course still (scenes3)", settings.getString("$probe.staleStill", null), sha(staleStill.readBytes()))
        assertEquals("the player's title picture", settings.getString("$probe.titlePicture", null), sha(titlePicture.readBytes()))
        assertEquals("the Keystore key and token survive", fixtureToken, TesterToken.read(context))
        args.getString("expectSigner")?.let {
            assertEquals("the installed app's signing certificate", it, TesterInstall.installed(context)?.signer)
        }
        println("UPGRADE-VERIFY versionCode=${installedVersion()} gitSha=${installedGitSha()} seededBy=$seededAt")
    }

    @Test fun clean() {
        assumeTrue("run by upgrade_check.sh", step() == "clean")
        settings.edit().remove(probe).remove("$probe.version").remove("$probe.firstInstall").commit()
        achievements.edit().remove(probe).commit()
        saveFile.delete()
        sceneFile.delete()
        staleStill.delete()
        titlePicture.delete()
        settings.edit().remove("$probe.staleStill").remove("$probe.titlePicture").commit()
        TesterToken.clear(context)
    }

    /** The updated app's menus, started and drawn as the game does (no game data needed). */
    private fun startMenus() {
        val host = object : TourUi.Host {
            override fun goal(kind: Int, value: Int, confirm: Boolean) {}
            override fun choosePause(option: Int) {}
            override fun names(kind: Int) = emptyArray<String>()
            override fun openSettings() {}
            override fun manualDrift(held: Boolean) {}
            override fun swipeDrift() {}
            override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
            override val driftButton = true
            override val driftSwipe = true
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val slots = { pairs: List<Pair<Int, Int>> ->
                TourState(IntArray(TourState.SLOT_COUNT).apply { pairs.forEach { (k, v) -> this[k] = v } })
            }
            for (s in listOf(slots(listOf(TourState.SCREEN to TourState.TITLE)),
                slots(listOf(TourState.SCREEN to TourState.COURSE_MENU, TourState.MODE to TourState.GRAND_PRIX,
                    TourState.CUP_COUNT to 1, TourState.CUP to 0, TourState.COURSE_COUNT to 4)))) {
                val view = ClassicMenuView(context, host)
                view.show(s, arrayOf("Mushroom Cup"),
                    arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), android.graphics.Rect())
                view.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 1080, 2400)
                val bitmap = android.graphics.Bitmap.createBitmap(1080, 2400, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                bitmap.recycle()
                if (s.screen == TourState.TITLE) {
                    assertTrue("legacy art is not drawn", !view.shownTitlePicture && view.shownSkyOffsets != null)
                    assertTrue("legacy copy retained", titlePicture.exists())
                    assertTrue("legacy copy no longer drives the title", TitleArt.cover(context)?.getPixel(320, 240) != titleColor)
                }
                if (s.screen == TourState.COURSE_MENU) {
                    assertEquals("the cup picker draws the course card", "Luigi Raceway", view.shownPreview)
                }
            }
        }
    }

    private fun expectVersion() {
        args.getString("expectVersionCode")?.let { assertEquals("the installed build", it.toInt(), installedVersion()) }
    }
}
