package com.izzy.kart

import android.text.InputType
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/** The tester's token at rest (TesterToken) and its Settings dialog. The token is a made-up fixture. */
@RunWith(AndroidJUnit4::class)
class TesterTokenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val token = "github_pat_" + "B".repeat(30) + "_fixture_only"

    @After fun clean() = TesterToken.clear(context)

    @Test fun storedEncryptedWithAKeystoreKeyAndRemovedCompletely() {
        TesterToken.clear(context)
        assertFalse(TesterToken.saved(context))
        assertNull(TesterToken.read(context))
        assertTrue(TesterToken.save(context, token))
        assertTrue(TesterToken.saved(context))
        assertTrue(TesterToken.keyExistsForTest())
        val stored = TesterToken.storedForTest(context)!!
        assertFalse("never stored as text", token in stored || "github_pat_" in stored)
        val prefsFile = java.io.File(context.applicationInfo.dataDir, "shared_prefs/${TesterToken.PREFS}.xml")
        assertFalse("not in the preferences file in the clear", prefsFile.readText().contains("github_pat_"))
        assertEquals(token, TesterToken.read(context))
        TesterToken.clear(context)
        assertFalse(TesterToken.saved(context))
        assertFalse("the Keystore key goes too", TesterToken.keyExistsForTest())
        assertNull(TesterToken.read(context))
    }

    @Test fun onlyFineGrainedTokensAreAccepted() {
        for (bad in listOf("", "ghp_" + "a".repeat(36), "github_pat_short", "github_pat_" + "a".repeat(30) + " x",
                "Bearer github_pat_" + "a".repeat(30))) {
            assertFalse(bad, TesterToken.save(context, bad))
        }
        assertFalse(TesterToken.saved(context))
    }

    @Test fun leftOutOfBackupsAndTransfers() {
        for (res in listOf(R.xml.data_extraction_rules, R.xml.backup_rules)) {
            val xml = context.resources.getXml(res)
            val excluded = mutableListOf<String>()
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "exclude") {
                    excluded += "${xml.getAttributeValue(null, "domain")}:${xml.getAttributeValue(null, "path")}"
                }
            }
            assertTrue("$excluded", excluded.isNotEmpty() && excluded.all { it == "sharedpref:${TesterToken.PREFS}.xml" })
        }
        assertEquals(0, context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun theDialogIsMaskedNeverPrefilledAndSaves() {
        TesterToken.clear(context)
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var dialog: TesterTokenDialog? = null
            scenario.onActivity { dialog = TesterTokenDialog(it).also { d -> d.show() } }
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val field = dialog!!.field
                val variation = field.inputType and InputType.TYPE_MASK_VARIATION
                assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, variation)
                assertEquals("", field.text.toString())
                field.setText(token)
                dialog!!.dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
                assertEquals("the field is emptied", "", field.text.toString())
            }
            assertEquals(token, TesterToken.read(context))
            // Reopened: the saved token is never shown back.
            scenario.onActivity { dialog = TesterTokenDialog(it).also { d -> d.show() } }
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                assertEquals("", dialog!!.field.text.toString())
                assertNotNull(dialog!!.dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL))
                dialog!!.dialog.dismiss()
            }
        }
    }
}
