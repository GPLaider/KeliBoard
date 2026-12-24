// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.res.Configuration
import android.text.TextUtils
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CapsModeUtilsTest {
    private val allModes = TextUtils.CAP_MODE_CHARACTERS or TextUtils.CAP_MODE_WORDS or TextUtils.CAP_MODE_SENTENCES
    private val noSentenceModes = TextUtils.CAP_MODE_CHARACTERS or TextUtils.CAP_MODE_WORDS

    private fun spacing(tag: String): SpacingAndPunctuations {
        val context = ApplicationProvider.getApplicationContext<App>()
        val config = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(tag))
        }
        return SpacingAndPunctuations(context.createConfigurationContext(config).resources, true)
    }

    @Test fun dutchLeadingApostropheDoesNotCapitalizeNextLetter() {
        for (tag in listOf("nl-BE", "nl-NL")) {
            val sp = spacing(tag)
            assertTrue(sp.mUsesDutchRules)
            for (text in listOf("'", "Hallo. '", "’", "Hallo. ’")) {
                assertEquals(noSentenceModes, CapsModeUtils.getCapsMode(text, allModes, sp, false), "$tag: $text")
            }
        }
    }

    @Test fun dutchElidedArticlesRestoreSentenceCapsAfterWhitespace() {
        for (tag in listOf("nl-BE", "nl-NL")) {
            val sp = spacing(tag)
            for (text in listOf(
                "'t ", "'s ", "'n ", "'k ", "'m ", "'T ",
                "Hallo. 's ", "Hallo! 't ", "’s "
            )) {
                assertEquals(allModes, CapsModeUtils.getCapsMode(text, allModes, sp, false), "$tag: $text")
            }
        }
    }

    @Test fun midSentenceDutchApostrophesStayUnchanged() {
        for (tag in listOf("nl-BE", "nl-NL")) {
            val sp = spacing(tag)
            assertEquals(noSentenceModes, CapsModeUtils.getCapsMode("hij zei 's ", allModes, sp, false))
            assertEquals(0, CapsModeUtils.getCapsMode("hij zei 's ", TextUtils.CAP_MODE_SENTENCES, sp, false))
            assertEquals(0, CapsModeUtils.getCapsMode("hij zei 's ", TextUtils.CAP_MODE_SENTENCES, sp, true))
        }
    }

    @Test fun nonDutchLocalesKeepExistingApostropheBehavior() {
        val sp = spacing("en-US")
        assertFalse(sp.mUsesDutchRules)
        assertEquals(allModes, CapsModeUtils.getCapsMode("'", allModes, sp, false))
        assertEquals(noSentenceModes, CapsModeUtils.getCapsMode("'t ", allModes, sp, false))
        assertEquals(0, CapsModeUtils.getCapsMode("'t ", TextUtils.CAP_MODE_SENTENCES, sp, false))
        assertEquals(noSentenceModes, CapsModeUtils.getCapsMode("hij zei 's ", allModes, sp, false))
    }
}
