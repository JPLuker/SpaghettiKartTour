package com.izzy.kart

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app under test is the build CI packaged: CI passes what it built
 * (instrumentation arguments expectTesterFeed, expectVersionCode,
 * expectGitSha) and this checks the installed app says the same, so each
 * job's results belong to its own APK. Run by hand without them, it skips.
 */
@RunWith(AndroidJUnit4::class)
class BuildUnderTestTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun theInstalledAppIsTheBuildCiPackaged() {
        val feed = args.getString("expectTesterFeed")
        assumeTrue("no expectations passed (a hand run)", feed != null)
        assertEquals("tester feed configured", feed == "true", BuildConfig.TESTER_FEED_URL.isNotEmpty())
        assertEquals(feed == "true", BuildConfig.TESTER_FEED_KEY.isNotEmpty())
        if (feed == "true") assertEquals(GitHubAccess.FEED_URL, BuildConfig.TESTER_FEED_URL)
        args.getString("expectVersionCode")?.let { assertEquals(it.toInt(), BuildConfig.VERSION_CODE) }
        args.getString("expectGitSha")?.let { assertEquals(it.take(10), BuildConfig.GIT_SHA) }
        // And the installed package itself reports that version.
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        assertEquals(BuildConfig.VERSION_CODE, info.versionCode)
    }
}
