package helium314.keyboard

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import org.junit.Assume.assumeTrue
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.utils.extractCatalogLocaleString
import helium314.keyboard.latin.utils.getKnownDictionariesForLocale
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class XLinkTest { // Without the X, SubtypeTests fail with ClassCastException. WTF?
    @Test fun knownDictionaries() {
        requireNetworkChecks()
        val context = ApplicationProvider.getApplicationContext<App>()
        val urls = mutableSetOf<String>()
        context.assets.open("dictionaries_in_dict_repo.txt").reader().readLines().forEach { line ->
            if (line.isBlank()) return@forEach
            getKnownDictionariesForLocale(extractCatalogLocaleString(line).constructLocale(), context).forEach {
                urls.add(it.second)
            }
        }
        urls.forEach { checkLink(it) }
        checkLink(Links.DICTIONARY_URL)
        checkLink(Links.DICTIONARY_EMOJI_BROWSE_URL)
    }

    @Test fun readmeLinks() {
        requireNetworkChecks()
        val file = File("../README.md")
        val linkRegex = "(?:https?:\\/\\/.)?(?:www\\.)?[-a-zA-Z0-9@%._\\+~#=]{2,256}\\.[a-z]{2,6}\\b(?:[-a-zA-Z0-9@:%_\\+.~#?&\\/\\/=]*)".toRegex()
        val links = linkRegex.findAll(file.readText())
        links.forEach {
            if (it.value.startsWith("http") && (it.value.contains("keliboard", true) || it.value.contains("gplaider", true)))
                checkLink(it.value.trim('.'))
        }
    }

    @Test fun layoutsLinks() {
        requireNetworkChecks()
        val file = File("../layouts.md")
        val linkRegex = "(?:https?:\\/\\/.)?(?:www\\.)?[-a-zA-Z0-9@%._\\+~#=]{2,256}\\.[a-z]{2,6}\\b(?:[-a-zA-Z0-9@:%_\\+.~#?&\\/\\/=]*)".toRegex()
        val links = linkRegex.findAll(file.readText())
        links.forEach {
            if (it.value.startsWith("http") && (it.value.contains("keliboard", true) || it.value.contains("gplaider", true)))
                checkLink(it.value)
        }
    }

    @Test fun layoutsLinksInternal() {
        val file = File("../layouts.md")
        val internalLinkRegex = "app/src/\\b(?:[-a-zA-Z0-9@:%_\\+.~#?&\\/\\/=]*)".toRegex()
        val links = internalLinkRegex.findAll(file.readText())
        links.forEach {
            val path = it.value.substringBefore('#')
            check(File("..", path).exists()) { "Missing layout reference: $path" }
        }
    }

    @Test fun otherLinks() {
        requireNetworkChecks()
        listOf(
            Links.LICENSE,
            Links.LAYOUT_WIKI_URL,
            Links.WIKI_URL,
            Links.CUSTOM_LAYOUTS,
            Links.CUSTOM_COLORS,
            Links.COMMUNITY_LINKS,
        ).forEach {
            checkLink(it)
        }
    }

    private fun requireNetworkChecks() {
        assumeTrue("Opt in with KELIBOARD_LIVE_LINKS=1", System.getenv("KELIBOARD_LIVE_LINKS") == "1")
    }

    private fun checkLink(link: String) {
        val connection = URL(link).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            val wiki = link.contains("wiki/")
            connection.requestMethod = if (wiki) "GET" else "HEAD"
            assertEquals(200, connection.responseCode, link)
            if (wiki) {
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                check("Create new page" !in text) { "Missing wiki page: $link" }
            }
        } finally {
            connection.disconnect()
        }
    }
}
