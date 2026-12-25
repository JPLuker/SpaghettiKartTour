package com.izzy.kart

import android.content.Intent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommunityLinksTest {
    @Test fun helpSettingsOnlyListBothReportingRoutes() {
        val section = GameSettings.sections.single { it.title == "Help" }
        assertEquals(listOf("GitHub Issues", "Discord Issues"),
            section.entries.filterIsInstance<GameSettings.Link>().map { it.label })
        assertEquals("Report an issue", section.entries.filterIsInstance<GameSettings.Header>().single().label)
    }

    @Test fun socialPopupKeepsCommunityLinksSeparateAndClosesBeforeOpeningThem() {
        val opened = mutableListOf<CommunityLink>()
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val popup = SocialPopup(activity) { opened += it }
                popup.dialog().apply {
                    show()
                    window!!.decorView.findViewWithTag<View>("social-discord").performClick()
                    assertTrue(!isShowing)
                }
                popup.dialog().apply {
                    show()
                    window!!.decorView.findViewWithTag<View>("social-github").performClick()
                    assertTrue(!isShowing)
                }
                popup.dialog().apply {
                    show()
                    window!!.decorView.findViewWithTag<View>("social-close").performClick()
                    assertTrue(!isShowing)
                }
            }
        }
        assertEquals(listOf(CommunityLink.DISCORD, CommunityLink.GITHUB), opened)
    }

    @Test fun externalDestinationsDoNotAttachPlayerData() {
        val destinations = mapOf(
            CommunityLink.DISCORD to "https://discord.gg/yxdYrFNqvN",
            CommunityLink.GITHUB to "https://github.com/JPLuker/SpaghettiKartTour",
            CommunityLink.GITHUB_ISSUES to "https://github.com/JPLuker/SpaghettiKartTour/issues",
            CommunityLink.DISCORD_ISSUES to "https://discord.gg/9D2TJx49WU",
        )
        for ((link, url) in destinations) {
            val intent = link.intent()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(url, intent.dataString)
            assertTrue(Intent.CATEGORY_BROWSABLE in intent.categories.orEmpty())
            assertNull(intent.extras)
            assertNull(intent.clipData)
        }
    }
}
