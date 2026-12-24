// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@RunWith(RobolectricTestRunner::class)
class LanguageOnSpacebarUtilsTest {
    private lateinit var latinIME: LatinIME
    private var originalSpaceBarText: String? = null

    @Before fun setUp() {
        latinIME = Robolectric.setupService(LatinIME::class.java)
        val prefs = latinIME.prefs()
        originalSpaceBarText = prefs.getString(Settings.PREF_SPACE_BAR_TEXT, null)
        prefs.edit().remove(Settings.PREF_SPACE_BAR_TEXT).commit()
        Settings.getInstance().loadSettings(
            latinIME,
            Locale.US,
            InputAttributes(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, latinIME.packageName)
        )
    }

    @After fun tearDown() {
        LanguageOnSpacebarUtils.setEnabledSubtypes(emptyList())
        val prefs = latinIME.prefs()
        prefs.edit().apply {
            if (originalSpaceBarText == null) remove(Settings.PREF_SPACE_BAR_TEXT)
            else putString(Settings.PREF_SPACE_BAR_TEXT, originalSpaceBarText)
        }.commit()
    }

    private fun subtype(tag: String): RichInputMethodSubtype {
        val locale = Locale.forLanguageTag(tag)
        val raw = SubtypeSettings.getResourceSubtypesForLocale(locale).firstOrNull()
            ?: SubtypeSettings.getAllAvailableSubtypes().firstOrNull { it.locale() == locale }
            ?: SubtypeSettings.getAllAvailableSubtypes().first { it.locale().language == locale.language }
        return RichInputMethodSubtype.get(raw)
    }

    @Test fun singleExplicitSameLanguageSubtypeHidesLanguageLabel() {
        val enGb = subtype("en-GB")
        LanguageOnSpacebarUtils.onSubtypeChanged(enGb, false, Locale.US)
        LanguageOnSpacebarUtils.setEnabledSubtypes(listOf(enGb.rawSubtype))
        assertEquals(
            LanguageOnSpacebarUtils.FORMAT_TYPE_NONE,
            LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(enGb)
        )
    }

    @Test fun singleSameLocaleSubtypeHidesLanguageLabel() {
        val enUs = subtype("en-US")
        LanguageOnSpacebarUtils.onSubtypeChanged(enUs, false, Locale.US)
        LanguageOnSpacebarUtils.setEnabledSubtypes(listOf(enUs.rawSubtype))
        assertEquals(
            LanguageOnSpacebarUtils.FORMAT_TYPE_NONE,
            LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(enUs)
        )
    }

    @Test fun singleDifferentLanguageSubtypeStillShowsLanguageLabel() {
        val enGb = subtype("en-GB")
        val ko = subtype("ko-KR")
        LanguageOnSpacebarUtils.onSubtypeChanged(ko, false, Locale.US)
        LanguageOnSpacebarUtils.setEnabledSubtypes(listOf(ko.rawSubtype))
        assertNotEquals(
            LanguageOnSpacebarUtils.FORMAT_TYPE_NONE,
            LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(ko)
        )
        // Multi-subtype behavior remains unchanged (the language label stays visible).
        LanguageOnSpacebarUtils.onSubtypeChanged(enGb, false, Locale.US)
        LanguageOnSpacebarUtils.setEnabledSubtypes(listOf(enGb.rawSubtype, subtype("en-US").rawSubtype))
        assertNotEquals(
            LanguageOnSpacebarUtils.FORMAT_TYPE_NONE,
            LanguageOnSpacebarUtils.getLanguageOnSpacebarFormatType(enGb)
        )
    }
}
