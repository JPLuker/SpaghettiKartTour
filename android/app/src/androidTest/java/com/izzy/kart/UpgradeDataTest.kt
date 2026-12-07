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
 * folder, a course picture in internal files, and a tester token (a fixture,
 * never a real one) under its Android Keystore key. Skipped unless the script
 * passes `upgradeStep`, so the ordinary suite never writes any of it.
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
        assertTrue("the fixture token stores under its Keystore key", TesterToken.save(context, fixtureToken))
        expectVersion()
        println("UPGRADE-SEED versionCode=${installedVersion()} gitSha=${installedGitSha()}")
    }

    @Test fun verify() {
        assumeTrue("run by upgrade_check.sh", step() == "verify")
        expectVersion()
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals("settings", "settings survive", settings.getString(probe, null))
        val seededAt = settings.getInt("$probe.version", -1)
        assertTrue("seeded by an older build ($seededAt) than this one (${installedVersion()})",
            seededAt in 1 until installedVersion())
        assertEquals("updated in place, not reinstalled", settings.getLong("$probe.firstInstall", -1), info.firstInstallTime)
        assertTrue("achievements", achievements.getBoolean(probe, false))
        assertArrayEquals("save file", bytes("save", 16 * 1024), saveFile.readBytes())
        assertArrayEquals("course picture", bytes("scene", 48 * 1024), sceneFile.readBytes())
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
        TesterToken.clear(context)
    }

    private fun expectVersion() {
        args.getString("expectVersionCode")?.let { assertEquals("the installed build", it.toInt(), installedVersion()) }
    }
}
