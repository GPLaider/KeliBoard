// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import helium314.keyboard.settings.dictionaryPickerIntent
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.settings.screens.getUserAndInternalDictionaries
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class DictionaryUtilsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun dictionaryPickerAcceptsDownloadsWithUnknownMimeTypes() {
        val intent = dictionaryPickerIntent()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE))
        assertEquals("*/*", intent.type)
        val initial = intent.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI, android.net.Uri::class.java)
        assertEquals("primary:Download", DocumentsContract.getDocumentId(requireNotNull(initial)))
    }

    @Test fun catalogRoutesLegacyAndCldrEntriesIndependently() {
        val upstream = "https://codeberg.org/Helium314/aosp-dictionaries/raw/branch/main/dictionaries/"
        val mirror = "https://raw.githubusercontent.com/GPLaider/keliboard-dictionaries/main/"
        val entries = context.assets.open("dictionaries_in_dict_repo.txt").bufferedReader().use { it.readLines() }
        val urls = entries.map(::dictionaryDownloadUrl).toSet()
        assertEquals(entries.size, urls.size)
        assertTrue("${upstream}main_pt_br.dict" in urls)
        assertTrue("${upstream}main_sk.dict" in urls)
        assertTrue("${mirror}dictionaries/main_sk__experimental.dict" in urls)
        assertTrue("${mirror}emoji_cldr_signal_dictionaries/emoji_en.dict" in urls)
        assertEquals("pt_br", extractCatalogLocaleString("upstream,main_pt_br"))
    }

    @Test fun uninstalledCatalogLanguagesAreNotOfferedForMultilingualTyping() {
        val locales = getDictionaryLocales(context)
        assertFalse("af".constructLocale() in locales)
        assertFalse("cy".constructLocale() in locales)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/1705
    @Test fun downloadOnlyMainDictionaryCanBeFoundWithoutInstallingIt() {
        val locale = "af".constructLocale()
        val known = getKnownDictionariesForLocale(locale, context)
        assertTrue(known.any { it.second.endsWith("/dictionaries/main_af__experimental.dict") })
        assertTrue(known.none { "/dictionaries_experimental/" in it.second })
        assertTrue(locale in getDictionaryLocales(context, includeDownloadable = true))
        val (files, hasInternal) = getUserAndInternalDictionaries(context, locale)
        assertTrue(files.isEmpty())
        assertFalse(hasInternal)
    }

    @Test fun catalogParsesNormalExperimentalLegacyAndCldrLinksWithoutLegacyExperimentalPath() {
        val enUs = getKnownDictionariesForLocale("en_US".constructLocale(), context)
        assertTrue(enUs.any { it.second.endsWith("/dictionaries/main_en_us.dict") })
        val tr = getKnownDictionariesForLocale("tr".constructLocale(), context)
        assertTrue(tr.any { it.first.contains("(legacy)") && it.second.endsWith("/dictionaries/main_tr__legacy.dict") })
        val allEntries = context.assets.open("dictionaries_in_dict_repo.txt").bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(allEntries.isNotEmpty())
        allEntries.forEach { entry ->
            val loc = extractCatalogLocaleString(entry).constructLocale()
            val dicts = getKnownDictionariesForLocale(loc, context)
            assertTrue(dicts.isNotEmpty(), "expected known dicts for catalog entry $entry")
            assertTrue(dicts.none { "/dictionaries_experimental/" in it.second })
        }
    }

    @Test fun downloadOnlyEmojiDictionaryCanBeFoundWithoutInstallingIt() {
        val locale = "cy".constructLocale()
        assertTrue(getKnownDictionariesForLocale(locale, context).any { it.second.endsWith("/emoji_cy.dict") })
        assertTrue(locale in getDictionaryLocales(context, includeDownloadable = true))
        val (files, hasInternal) = getUserAndInternalDictionaries(context, locale)
        assertTrue(files.isEmpty())
        assertFalse(hasInternal)
    }

    @Test fun dictionaryListKeepsEveryBundledLocale() {
        val locales = getDictionaryLocales(context)
        val bundled = DictionaryInfoUtils.getAssetsDictionaryList(context)!!.map {
            DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(it)
        }
        assertTrue(bundled.isNotEmpty())
        assertTrue(locales.containsAll(bundled))
    }

    @Test fun dictionaryListIncludesCatalogLocaleVariantsWithoutUnrelatedLanguages() {
        val locales = getDictionaryLocales(context, includeDownloadable = true)
        assertTrue("en_US".constructLocale() in locales)
        assertTrue("en_GB".constructLocale() in locales)
        assertFalse("zz".constructLocale() in locales)
    }
}
