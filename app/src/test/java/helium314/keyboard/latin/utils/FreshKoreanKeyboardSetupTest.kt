// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Application
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [ShadowLocaleManagerCompat::class])
class FreshKoreanKeyboardSetupTest {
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

    private fun initializeWith(vararg locales: Locale, prefsSetup: () -> Unit = {}) {
        prefs.edit().clear().commit()
        prefsSetup()
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(*locales)
        SubtypeSettings.init(context)
    }

    @Test fun freshKoreanInstallEnablesStandardKoreanAndEnglishAndSelectsKorean() {
        initializeWith(Locale.KOREA)

        val enabled = SubtypeSettings.getEnabledSubtypes()
        val korean = enabled.single { it.locale().language == "ko" }
        assertEquals("korean", korean.mainLayoutNameOrQwerty())
        val english = enabled.single { it.locale().language == "en" }
        assertEquals("en-US", english.locale().toLanguageTag())
        assertEquals("qwerty", english.mainLayoutNameOrQwerty())

        val selected = SubtypeSettings.getSelectedSubtype(prefs)
        assertEquals("ko", selected.locale().language)
        assertEquals("korean", selected.mainLayoutNameOrQwerty())
        assertTrue(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, "")!!.startsWith("en-US"))
        assertTrue(prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false))
        assertEquals(Defaults.PREF_LANGUAGE_SWITCH_KEY, prefs.getString(Settings.PREF_LANGUAGE_SWITCH_KEY, null))
    }

    @Test fun existingEnglishLocaleIsRespectedAndOtherMatchedLanguagesAreKept() {
        initializeWith(Locale.forLanguageTag("ko-KR"), Locale.UK, Locale.GERMANY)

        val enabled = SubtypeSettings.getEnabledSubtypes()
        assertEquals(3, enabled.size)
        assertEquals("korean", enabled.single { it.locale().language == "ko" }.mainLayoutNameOrQwerty())
        assertEquals("en-GB", enabled.single { it.locale().language == "en" }.locale().toLanguageTag())
        assertEquals(setOf("ko", "en-GB", "de-DE"), enabled.map { it.locale().toLanguageTag() }.toSet())
        assertFalse(enabled.any { it.locale().toLanguageTag() == "en-US" })
        assertEquals("ko", SubtypeSettings.getSelectedSubtype(prefs).locale().language)
    }

    @Test fun duplicateSystemLocalesAndSubtypesAreWrittenOnce() {
        initializeWith(Locale.KOREA, Locale.KOREAN, Locale.KOREA, Locale.forLanguageTag("en-US"), Locale.US)

        val stored = SubtypeSettings.createSettingsSubtypes(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, "")!!)
        assertEquals(2, stored.size)
        assertEquals(setOf("ko", "en-US"), stored.map { it.locale.toLanguageTag() }.toSet())
        assertEquals(2, SubtypeSettings.getEnabledSubtypes().size)
    }

    @Test fun nonKoreanOrNonFirstKoreanLocaleDoesNotApplyInitialSetup() {
        for (locales in listOf(
            arrayOf(Locale.US),
            arrayOf(Locale.UK),
            arrayOf(Locale.GERMANY),
            arrayOf(Locale.US, Locale.KOREA),
        )) {
            prefs.edit().clear().commit()
            ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(*locales)
            SubtypeSettings.init(context)
            assertTrue(prefs.all.isEmpty(),
                "unexpected setup for ${locales.joinToString()}; keys: ${prefs.all.keys.sorted()}")
        }
    }

    @Test fun returningUserPreferencesAndBackupRestoresAreNeverChanged() {
        val guards = listOf(
            "existing v4.0.7 implicit fallback" to { prefs.edit().putInt(Settings.PREF_VERSION_CODE, BuildConfig.VERSION_CODE).commit() },
            "explicitly empty enabled list" to { prefs.edit().putString(Settings.PREF_ENABLED_SUBTYPES, "").commit() },
            "explicit selected subtype" to { prefs.edit().putString(Settings.PREF_SELECTED_SUBTYPE, "en-GB").commit() },
            "custom subtype" to { prefs.edit().putString(Settings.PREF_ADDITIONAL_SUBTYPES, "").commit() },
            "legacy enabled key" to { prefs.edit().putString("enabled_input_styles", "en_US:qwerty").commit() },
            "legacy selected key" to { prefs.edit().putString("selected_input_style", "en_US:qwerty").commit() },
            "disabled globe visibility" to { prefs.edit().putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false).commit() },
            "disabled globe behavior" to { prefs.edit().putString(Settings.PREF_LANGUAGE_SWITCH_KEY, "off").commit() },
            "emoji cache only" to { prefs.edit().putInt(Settings.PREF_EMOJI_MAX_SDK, 30).commit() },
            "backup restore" to {
                prefs.edit()
                    .putInt(Settings.PREF_VERSION_CODE, BuildConfig.VERSION_CODE)
                    .putString(Settings.PREF_ENABLED_SUBTYPES, "fr;en-GB")
                    .putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, false)
                    .commit()
            },
        )
        for ((name, configure) in guards) {
            prefs.edit().clear().commit()
            configure()
            val before = prefs.all.toMap()
            ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(Locale.KOREA)
            SubtypeSettings.reloadSystemLocales(context)
            SubtypeSettings.initFreshKoreanSetup(context)
            val after = prefs.all.toMap()
            val changedKeys = (before.keys + after.keys).filter { before[it] != after[it] }.sorted()
            assertEquals(before, after,
                "$name: changed preference keys $changedKeys (before keys ${before.keys.sorted()}, after keys ${after.keys.sorted()})")
        }
    }

    @Test fun removalAndRestartsDoNotResetUserChoices() {
        initializeWith(Locale.KOREA)

        val korean = SubtypeSettings.getEnabledSubtypes().single { it.locale().language == "ko" }
        assertTrue(SubtypeSettings.removeEnabledSubtype(context, korean))
        val koreanPref = korean.toSettingsSubtype().toPref()
        assertFalse(prefs.getString(Settings.PREF_ENABLED_SUBTYPES, "")!!.contains(koreanPref))

        val afterRemoval = prefs.all.toMap()
        SubtypeSettings.reloadSystemLocales(context)
        SubtypeSettings.initFreshKoreanSetup(context)
        assertEquals(afterRemoval, prefs.all.toMap(),
            "restart changed preference keys ${(afterRemoval.keys + prefs.all.keys).filter { afterRemoval[it] != prefs.all[it] }.sorted()}")

        // A later system locale change must not reapply the initial defaults.
        ShadowLocaleManagerCompat.systemLocales = LocaleListCompat.create(Locale.US)
        SubtypeSettings.reloadSystemLocales(context)
        SubtypeSettings.initFreshKoreanSetup(context)
        assertEquals(afterRemoval, prefs.all.toMap(),
            "locale change changed preference keys ${(afterRemoval.keys + prefs.all.keys).filter { afterRemoval[it] != prefs.all[it] }.sorted()}")

        // Removing the last remaining subtype also must not bring defaults back.
        val removeAll = prefs.edit()
        removeAll.putString(Settings.PREF_ENABLED_SUBTYPES, "")
        removeAll.remove(Settings.PREF_SELECTED_SUBTYPE)
        removeAll.commit()
        val afterClear = prefs.all.toMap()
        SubtypeSettings.initFreshKoreanSetup(context)
        assertEquals(afterClear, prefs.all.toMap(),
            "cleared enabled list changed preference keys ${(afterClear.keys + prefs.all.keys).filter { afterClear[it] != prefs.all[it] }.sorted()}")
    }
}
