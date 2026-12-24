// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Application
import android.content.res.Configuration
import android.view.inputmethod.InputMethodSubtype
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [ShadowLocaleManagerCompat::class])
class LanguageLayoutSetupTest {
    private lateinit var context: Application
    private val prefs get() = context.prefs()

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(Locale.ENGLISH)
        prefs.edit().clear().commit()
        // Plain Application: initialize only the synchronous dependencies production startup needs.
        Settings.init(context)
        SubtypeSettings.init(context)
        assertTrue(prefs.all.isEmpty(), "fixture preferences must be empty, found keys: ${prefs.all.keys}")
    }

    @After fun tearDown() {
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(Locale.ENGLISH)
    }

    private fun configure(vararg locales: Locale, prefsSetup: () -> Unit = {}) {
        prefs.edit().clear().putString(Settings.PREF_ADDITIONAL_SUBTYPES, "").commit()
        prefsSetup()
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(*locales)
        SubtypeSettings.reloadSystemLocales(context)
        SubtypeSettings.reloadEnabledSubtypes(context)
    }

    private fun koreanSystemSubtype(): InputMethodSubtype =
        SubtypeSettings.getAllAvailableSubtypes().first {
            it.locale().language == "ko" && it.mainLayoutNameOrQwerty() == "korean"
                && !SubtypeSettings.isAdditionalSubtype(it)
        }

    private fun storedEnabled(): List<SettingsSubtype> =
        SubtypeSettings.createSettingsSubtypes(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, Defaults.PREF_ENABLED_SUBTYPES)!!)

    @Test fun editingImplicitActiveSubtypePromotesSystemLayoutsAndKeepsSelection() {
        configure(Locale.KOREA, Locale.UK, Locale.GERMANY)
        val active = SubtypeSettings.getEnabledSubtypes(true)
        assertEquals(setOf("ko", "en-GB", "de-DE"), active.map { it.locale().toLanguageTag() }.toSet())
        val korean = active.single { it.locale().language == "ko" }
        val from = korean.toSettingsSubtype()
        val to = from.with(ExtraValue.POPUP_ORDER, "layout:false|number:true")
        prefs.edit().putString(Settings.PREF_SAVED_APP_SUBTYPE_PREFIX + "com.example.app", from.toPref()).commit()

        SubtypeUtilsAdditional.changeAdditionalSubtype(from, to, context, promoteImplicit = true)

        val stored = storedEnabled()
        assertEquals(3, stored.size)
        assertEquals(1, stored.count { it.locale.language == "ko" })
        assertTrue(to in stored)
        assertEquals(setOf("en-GB", "de-DE"), stored.filter { it.locale.language != "ko" }.map { it.locale.toLanguageTag() }.toSet())
        assertFalse(stored.any { it.locale.language == "fr" })
        assertFalse(stored.any { it.mainLayoutName() == "korean_cheonjiin" })
        assertEquals(to, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
        assertEquals(to, SubtypeSettings.getEnabledSubtypes().single { it.locale().language == "ko" }.toSettingsSubtype())
        assertEquals(listOf(to), SubtypeSettings.getAdditionalSubtypes().map { it.toSettingsSubtype() })
        assertEquals(to.toPref(), prefs.getString(Settings.PREF_SAVED_APP_SUBTYPE_PREFIX + "com.example.app", null))
    }

    @Test fun editingImplicitNonSelectedLayoutKeepsCurrentSelectionAfterSorting() {
        configure(Locale.KOREA, Locale.UK, Locale.GERMANY)
        val active = SubtypeSettings.getEnabledSubtypes(true)
        val korean = active.single { it.locale().language == "ko" }.toSettingsSubtype()
        val english = active.single { it.locale().language == "en" }.toSettingsSubtype()
        val to = english.with(ExtraValue.POPUP_ORDER, "layout:false|number:true")

        SubtypeUtilsAdditional.changeAdditionalSubtype(english, to, context, promoteImplicit = true)

        val stored = storedEnabled()
        assertEquals(3, stored.size)
        assertTrue(to in stored)
        assertEquals(korean, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
        assertEquals(korean.toPref(), prefs.getString(Settings.PREF_SELECTED_SUBTYPE, null))
        // Alphabetical order puts de-DE first, so the selection must have been pinned to Korean.
        assertEquals("de-DE", stored.first().locale.toLanguageTag())
    }

    @Test fun editingInactiveLayoutDoesNotPromoteOrEnableAnything() {
        configure(Locale.KOREA, Locale.UK)
        val active = SubtypeSettings.getEnabledSubtypes(true).map { it.toSettingsSubtype() }.toSet()
        val inactive = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN)
            .first { it.mainLayoutNameOrQwerty() == "korean_cheonjiin" }.toSettingsSubtype()
        assertFalse(inactive in active)
        val to = inactive.with(ExtraValue.POPUP_ORDER, "layout:false|number:true")

        SubtypeUtilsAdditional.changeAdditionalSubtype(inactive, to, context, promoteImplicit = true)

        assertNull(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, null))
        assertTrue(SubtypeSettings.getEnabledSubtypes().isEmpty())
        assertEquals(active, SubtypeSettings.getEnabledSubtypes(true).map { it.toSettingsSubtype() }.toSet())
        assertFalse(SubtypeSettings.getEnabledSubtypes(true).any { it.toSettingsSubtype() == to })
        assertTrue(SubtypeSettings.getAdditionalSubtypes().any { it.toSettingsSubtype() == to })
    }

    @Test fun repeatedEditsAndResetDoNotDuplicateSubtypes() {
        configure(Locale.KOREA, Locale.UK)
        val korean = koreanSystemSubtype().toSettingsSubtype()
        val edit1 = korean.with(ExtraValue.POPUP_ORDER, "layout:false|number:true")
        val edit2 = edit1.with(ExtraValue.HINT_ORDER, "layout:false|number:true")

        SubtypeUtilsAdditional.changeAdditionalSubtype(korean, edit1, context, promoteImplicit = true)
        SubtypeUtilsAdditional.changeAdditionalSubtype(edit1, edit2, context, promoteImplicit = true)
        assertEquals(2, storedEnabled().size)
        assertEquals(listOf(edit2), SubtypeSettings.getAdditionalSubtypes().map { it.toSettingsSubtype() })
        assertEquals(edit2, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())

        SubtypeUtilsAdditional.changeAdditionalSubtype(edit2, korean, context, promoteImplicit = true)
        val stored = storedEnabled()
        assertEquals(2, stored.size)
        assertEquals(1, stored.count { it.locale.language == "ko" })
        assertEquals(korean, stored.single { it.locale.language == "ko" })
        assertTrue(SubtypeSettings.getAdditionalSubtypes().isEmpty())
        assertEquals(korean, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
    }

    @Test fun userActionOffersAndAddsEnglishWithGlobeKeepingKoreanSelected() {
        configure(Locale.KOREA)
        val korean = koreanSystemSubtype()
        val before = prefs.all.toMap()
        assertTrue(korean.toSettingsSubtype() in SubtypeSettings.getImplicitEnabledSubtypes().map { it.toSettingsSubtype() })
        assertTrue(SubtypeSettings.shouldOfferEnglishSetup(korean))
        assertEquals(before, prefs.all.toMap())

        assertTrue(SubtypeSettings.addEnglishWithLanguageSwitch(context))

        val stored = storedEnabled()
        assertEquals(2, stored.size)
        assertEquals("en-US", stored.first().locale.toLanguageTag())
        assertTrue(korean.toSettingsSubtype() in stored)
        val english = stored.single { it.locale.language == "en" }
        assertEquals("en-US", english.locale.toLanguageTag())
        assertEquals("qwerty", english.mainLayoutName() ?: "qwerty")
        assertEquals(korean.toSettingsSubtype(), SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
        assertEquals(korean.toSettingsSubtype().toPref(), prefs.getString(Settings.PREF_SELECTED_SUBTYPE, null))
        assertTrue(prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false))
        assertNull(prefs.getString(Settings.PREF_LANGUAGE_SWITCH_KEY, null))
        assertEquals(Defaults.PREF_LANGUAGE_SWITCH_KEY,
            prefs.getString(Settings.PREF_LANGUAGE_SWITCH_KEY, Defaults.PREF_LANGUAGE_SWITCH_KEY))

        assertTrue(SubtypeSettings.getImplicitEnabledSubtypes().isEmpty())
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(korean))
        assertFalse(SubtypeSettings.addEnglishWithLanguageSwitch(context))
        assertEquals(2, storedEnabled().size)
    }

    @Test fun userActionKeepsCustomKoreanOtherLanguagesSelectionAndSwitchMode() {
        val customKorean = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.KOREAN, "custom.hangul", false
        ).toSettingsSubtype()
        val french = SubtypeSettings.getResourceSubtypesForLocale(Locale.FRENCH).first().toSettingsSubtype()
        configure(Locale.KOREA, Locale.UK) {
            prefs.edit()
                .putString(Settings.PREF_ADDITIONAL_SUBTYPES, SubtypeSettings.createPrefSubtypes(listOf(customKorean)))
                .putString(Settings.PREF_ENABLED_SUBTYPES, SubtypeSettings.createPrefSubtypes(listOf(customKorean, french)))
                .putString(Settings.PREF_SELECTED_SUBTYPE, customKorean.toPref())
                .putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false)
                .putString(Settings.PREF_LANGUAGE_SWITCH_KEY, "input_method")
                .commit()
        }
        val koreanSystem = koreanSystemSubtype()
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(koreanSystem))
        assertTrue(SubtypeSettings.shouldOfferEnglishSetup(customKorean.toAdditionalSubtype()))

        assertTrue(SubtypeSettings.addEnglishWithLanguageSwitch(context))

        val stored = storedEnabled()
        assertEquals(3, stored.size)
        assertTrue(customKorean in stored)
        assertTrue(french in stored)
        val english = stored.single { it.locale.language == "en" }
        assertEquals("en-GB", english.locale.toLanguageTag())
        assertEquals("qwerty", english.mainLayoutName() ?: "qwerty")
        assertEquals(customKorean, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
        assertTrue(prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false))
        assertEquals("input_method", prefs.getString(Settings.PREF_LANGUAGE_SWITCH_KEY, null))
        assertTrue(SubtypeSettings.getAdditionalSubtypes().any { it.toSettingsSubtype() == customKorean })
    }

    @Test fun userActionOffersCheonjiinOrFirstActiveKoreanAndAddsEnglish() {
        val korean = koreanSystemSubtype()
        val cheonjiin = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN)
            .first { it.mainLayoutNameOrQwerty() == "korean_cheonjiin" }
        configure(Locale.KOREA) {
            prefs.edit()
                .putString(Settings.PREF_ENABLED_SUBTYPES,
                    SubtypeSettings.createPrefSubtypes(listOf(cheonjiin.toSettingsSubtype())))
                .putString(Settings.PREF_SELECTED_SUBTYPE, cheonjiin.toSettingsSubtype().toPref())
                .commit()
        }
        assertTrue(SubtypeSettings.shouldOfferEnglishSetup(cheonjiin))
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(korean))
        assertTrue(SubtypeSettings.addEnglishWithLanguageSwitch(context))
        val stored = storedEnabled()
        assertEquals(2, stored.size)
        assertTrue(cheonjiin.toSettingsSubtype() in stored)
        assertEquals("en-US", stored.single { it.locale.language == "en" }.locale.toLanguageTag())
        assertEquals(cheonjiin.toSettingsSubtype(), SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())

        configure(Locale.KOREA) {
            prefs.edit().putString(Settings.PREF_ENABLED_SUBTYPES,
                SubtypeSettings.createPrefSubtypes(listOf(korean.toSettingsSubtype(), cheonjiin.toSettingsSubtype())))
                .commit()
        }
        val activeKorean = SubtypeSettings.getEnabledSubtypes().filter { it.locale().language == "ko" }
        assertEquals(2, activeKorean.size)
        assertTrue(SubtypeSettings.shouldOfferEnglishSetup(activeKorean.first()))
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(activeKorean.last()))
    }

    @Test fun userActionIsOnlyOfferedForKoreanSystemLayoutInEligibleSetup() {
        configure(Locale.KOREA)
        val korean = koreanSystemSubtype()
        val cheonjiin = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN)
            .first { it.mainLayoutNameOrQwerty() == "korean_cheonjiin" }
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(cheonjiin))

        val customKorean = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.KOREAN, "custom.hangul", false
        )
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(customKorean))

        // English already implicitly enabled
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(Locale.KOREA, Locale.US)
        SubtypeSettings.reloadSystemLocales(context)
        SubtypeSettings.reloadEnabledSubtypes(context)
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(korean))

        // Korean is not the primary system language
        val french = SubtypeSettings.getResourceSubtypesForLocale(Locale.FRENCH).first()
        configure(Locale.US, Locale.KOREA) {
            prefs.edit()
                .putString(Settings.PREF_ENABLED_SUBTYPES, SubtypeSettings.createPrefSubtypes(listOf(korean.toSettingsSubtype())))
                .commit()
        }
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(korean))
        assertFalse(SubtypeSettings.addEnglishWithLanguageSwitch(context))

        // Korean keyboard is not effective
        configure(Locale.KOREA) {
            prefs.edit()
                .putString(Settings.PREF_ENABLED_SUBTYPES, SubtypeSettings.createPrefSubtypes(listOf(french.toSettingsSubtype())))
                .commit()
        }
        assertFalse(SubtypeSettings.shouldOfferEnglishSetup(korean))
        assertFalse(SubtypeSettings.addEnglishWithLanguageSwitch(context))
    }

    @Test fun localizedLayoutHintStringsAreAvailableInEnglishAndKorean() {
        assertEquals("In use · system language", context.getString(R.string.language_system_layout_in_use))
        assertEquals("Add English and a language switch key", context.getString(R.string.action_add_english_and_language_switch_key))
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.KOREAN) }
        val koreanContext = context.createConfigurationContext(config)
        assertEquals("사용 중 · 시스템 언어", koreanContext.getString(R.string.language_system_layout_in_use))
        assertEquals("영어와 언어 전환 키 추가", koreanContext.getString(R.string.action_add_english_and_language_switch_key))
    }

    @Test fun uiToggleMaterializesSystemLayoutsAndPreservesSelection() {
        configure(Locale.GERMANY, Locale.UK)
        val active = SubtypeSettings.getEnabledSubtypes(true)
        val selected = SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype()
        val english = active.single { it.locale().language == "en" }
        val french = SubtypeSettings.getResourceSubtypesForLocale(Locale.FRENCH).first()
        assertTrue(SubtypeSettings.getEnabledSubtypes().isEmpty())
        assertTrue(SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype() in active.map { it.toSettingsSubtype() })

        SubtypeSettings.setSubtypeEnabledFromUi(context, french, true)

        val stored = storedEnabled()
        assertEquals(3, stored.size)
        assertTrue(active.all { it.toSettingsSubtype() in stored })
        assertTrue(french.toSettingsSubtype() in stored)
        assertTrue(SubtypeSettings.getImplicitEnabledSubtypes().isEmpty())
        assertEquals(selected, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
        assertEquals(selected.toPref(), prefs.getString(Settings.PREF_SELECTED_SUBTYPE, null))

        SubtypeSettings.setSubtypeEnabledFromUi(context, english, false)
        val afterRemoval = storedEnabled()
        assertEquals(setOf(active.first { it.locale().language == "de" }.toSettingsSubtype(), french.toSettingsSubtype()),
            afterRemoval.toSet())
        assertEquals(selected, SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())
    }

    @Test fun uiToggleRemovingSelectedImplicitKeepsAnotherEffectiveLayout() {
        configure(Locale.KOREA, Locale.UK, Locale.GERMANY)
        val active = SubtypeSettings.getEnabledSubtypes(true)
        val korean = active.single { it.locale().language == "ko" }
        assertEquals(korean.toSettingsSubtype(), SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype())

        SubtypeSettings.setSubtypeEnabledFromUi(context, korean, false)

        val stored = storedEnabled()
        assertEquals(setOf("en-GB", "de-DE"), stored.map { it.locale.toLanguageTag() }.toSet())
        val selected = SubtypeSettings.getSelectedSubtype(prefs).toSettingsSubtype()
        assertTrue(selected in stored)
        assertEquals(selected.toPref(), prefs.getString(Settings.PREF_SELECTED_SUBTYPE, null))
    }

    @Test fun uiToggleCannotRemoveOnlyImplicitEffectiveLayout() {
        configure(Locale.KOREA)
        val korean = koreanSystemSubtype()
        val before = prefs.all.toMap()

        SubtypeSettings.setSubtypeEnabledFromUi(context, korean, false)

        assertEquals(before, prefs.all.toMap())
        assertTrue(SubtypeSettings.getEnabledSubtypes().isEmpty())
        assertEquals(listOf(korean.toSettingsSubtype()),
            SubtypeSettings.getImplicitEnabledSubtypes().map { it.toSettingsSubtype() })
    }

    @Test fun uiToggleKeepsExistingExplicitBehavior() {
        val korean = koreanSystemSubtype()
        configure(Locale.KOREA) {
            prefs.edit().putString(Settings.PREF_ENABLED_SUBTYPES,
                SubtypeSettings.createPrefSubtypes(listOf(korean.toSettingsSubtype()))).commit()
        }
        val french = SubtypeSettings.getResourceSubtypesForLocale(Locale.FRENCH).first()

        SubtypeSettings.setSubtypeEnabledFromUi(context, french, true)
        assertEquals(setOf(korean.toSettingsSubtype(), french.toSettingsSubtype()), storedEnabled().toSet())
        assertFalse(storedEnabled().any { it.locale.language == "en" })

        SubtypeSettings.setSubtypeEnabledFromUi(context, french, false)
        assertEquals(listOf(korean.toSettingsSubtype()), storedEnabled())
    }

    @Test fun repeatedInitDoesNotDuplicateResourceOrEnabledSubtypes() {
        val korean = koreanSystemSubtype()
        val english = SubtypeSettings.getResourceSubtypesForLocale(Locale.US).first()
        configure(Locale.KOREA, Locale.US) {
            prefs.edit()
                .putString(Settings.PREF_ADDITIONAL_SUBTYPES, "")
                .putString(Settings.PREF_ENABLED_SUBTYPES,
                    SubtypeSettings.createPrefSubtypes(listOf(korean.toSettingsSubtype(), english.toSettingsSubtype())))
                .commit()
        }
        val koreanLayoutsBefore = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN).size
        SubtypeSettings.init(context)
        val available = SubtypeSettings.getAllAvailableSubtypes().map { it.toSettingsSubtype() }
        val enabled = SubtypeSettings.getEnabledSubtypes().map { it.toSettingsSubtype() }
        val koreanLayouts = SubtypeSettings.getResourceSubtypesForLocale(Locale.KOREAN).size

        SubtypeSettings.init(context)

        assertEquals(koreanLayoutsBefore, koreanLayouts)
        assertEquals(available, SubtypeSettings.getAllAvailableSubtypes().map { it.toSettingsSubtype() })
        assertEquals(enabled, SubtypeSettings.getEnabledSubtypes().map { it.toSettingsSubtype() })
        assertEquals(2, enabled.size)
    }

    @Test fun noOpPromotionDoesNotWriteAndDefaultCallerDoesNotPromote() {
        configure(Locale.KOREA)
        val korean = koreanSystemSubtype().toSettingsSubtype()
        val before = prefs.all.toMap()
        SubtypeUtilsAdditional.changeAdditionalSubtype(korean, korean, context, promoteImplicit = true)
        assertEquals(before, prefs.all.toMap())

        val to = korean.with(ExtraValue.POPUP_ORDER, "layout:false|number:true")
        SubtypeUtilsAdditional.changeAdditionalSubtype(korean, to, context)
        assertNull(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, null))
        assertTrue(SubtypeSettings.getEnabledSubtypes().isEmpty())
        assertTrue(SubtypeSettings.getAdditionalSubtypes().any { it.toSettingsSubtype() == to })
        assertEquals(setOf(korean), SubtypeSettings.getEnabledSubtypes(true).map { it.toSettingsSubtype() }.toSet())
    }
}
