package helium314.keyboard.keyboard.emoji

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme.Companion.STYLE_MATERIAL
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.AllColors
import helium314.keyboard.latin.common.ColorType
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowLooper
import java.util.EnumMap
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class EmojiSearchActivityTest {
    @Test fun searchTextDoesNotLeakIntoNextSearch() {
        Robolectric.setupService(LatinIME::class.java)
        val searchText = EmojiSearchActivity::class.java.getDeclaredField("searchText").apply { isAccessible = true }
        val first = Robolectric.buildActivity(EmojiSearchActivity::class.java).get()
        val second = Robolectric.buildActivity(EmojiSearchActivity::class.java).get()

        try {
            searchText.set(first, "stale query")
            assertEquals("", searchText.get(second))
        } finally {
            searchText.set(first, "")
        }
    }

    @Test fun stopBroadcastsResultInsteadOfStartingImeService() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.onCreateInputView()
        val app = ApplicationProvider.getApplicationContext<Application>()

        val controller = Robolectric.buildActivity(EmojiSearchActivity::class.java)
        val activity = controller.get()
        val params = KeyboardParams()
        val emojiKey = Key.KeyParams("😀", "😀".codePointAt(0), null, null, 0, params).apply {
            mAbsoluteWidth = 50f
            mAbsoluteHeight = 50f
        }.createKey()
        val multiEmojiKey = Key.KeyParams("👍🏽", KeyCode.MULTIPLE_CODE_POINTS, null, null, 0, params).apply {
            mAbsoluteWidth = 50f
            mAbsoluteHeight = 50f
        }.createKey()

        val pressedKeyField = EmojiSearchActivity::class.java.getDeclaredField("pressedKey").apply { isAccessible = true }
        val imeClosedField = EmojiSearchActivity::class.java.getDeclaredField("imeClosed").apply { isAccessible = true }
        val onStop = EmojiSearchActivity::class.java.getDeclaredMethod("onStop").apply { isAccessible = true }
        val shadowApp = Shadows.shadowOf(app)

        for ((key, expected) in listOf(emojiKey to "😀", multiEmojiKey to "👍🏽")) {
            shadowApp.clearStartedServices()
            shadowApp.broadcastIntents.clear()
            pressedKeyField.set(activity, key)
            // Even if a transient relayout set imeClosed, an explicit emoji pick must not hide the IME.
            imeClosedField.setBoolean(activity, true)

            onStop.invoke(activity)
            assertNull(shadowApp.nextStartedService, "EmojiSearchActivity.onStop must not call startService on LatinIME")
            val broadcast = shadowApp.broadcastIntents.lastOrNull { it.action == EmojiSearchActivity.EMOJI_SEARCH_DONE_ACTION }
            assertEquals(app.packageName, broadcast?.`package`, "Expected app-internal EMOJI_SEARCH_DONE broadcast")
            assertEquals(expected, broadcast?.getStringExtra(EmojiSearchActivity.EMOJI_KEY))
            assertFalse(broadcast?.getBooleanExtra(EmojiSearchActivity.IME_CLOSED_KEY, true) ?: true)
        }
    }

    @Test fun closerHandlerCanBeCancelledAndIgnoresSelectedEmoji() {
        Robolectric.setupService(LatinIME::class.java)
        val activity = Robolectric.buildActivity(EmojiSearchActivity::class.java).get()
        val mainHandler = EmojiSearchActivity::class.java.getDeclaredField("mainHandler").apply {
            isAccessible = true
        }.get(activity) as Handler
        val closer = EmojiSearchActivity::class.java.getDeclaredField("closer").apply {
            isAccessible = true
        }.get(activity) as Runnable
        val imeVisibleField = EmojiSearchActivity::class.java.getDeclaredField("imeVisible").apply { isAccessible = true }
        val imeClosedField = EmojiSearchActivity::class.java.getDeclaredField("imeClosed").apply { isAccessible = true }
        val pressedKeyField = EmojiSearchActivity::class.java.getDeclaredField("pressedKey").apply { isAccessible = true }

        // Schedule and cancel via the same Handler instance: closer must not fire.
        imeVisibleField.setBoolean(activity, false)
        mainHandler.postDelayed(closer, 200)
        mainHandler.removeCallbacks(closer)
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        assertFalse(imeClosedField.getBoolean(activity))

        // If an emoji is already selected, running closer must not mark imeClosed.
        val key = Key.KeyParams("😀", "😀".codePointAt(0), null, null, 0, KeyboardParams()).apply {
            mAbsoluteWidth = 50f
            mAbsoluteHeight = 50f
        }.createKey()
        pressedKeyField.set(activity, key)
        closer.run()
        assertFalse(imeClosedField.getBoolean(activity))
    }

    @Test fun initDoesNotStampCustomBackgroundBitmapOntoEmojiSearchStrip() {
        Robolectric.setupService(LatinIME::class.java)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val customColors = AllColors(
            EnumMap<ColorType, Int>(ColorType::class.java).apply { put(ColorType.MAIN_BACKGROUND, Color.DKGRAY) },
            STYLE_MATERIAL, false, BitmapDrawable(app.resources, bitmap)
        )
        val activity = Robolectric.buildActivity(EmojiSearchActivity::class.java).get()
        val settingsValues = helium314.keyboard.latin.settings.Settings.getValues()
        val mColorsField = settingsValues.javaClass.getDeclaredField("mColors").apply { isAccessible = true }
        val previousColors = mColorsField.get(settingsValues)
        mColorsField.set(settingsValues, customColors)
        try {
            val init = EmojiSearchActivity::class.java.getDeclaredMethod("init").apply { isAccessible = true }
            init.invoke(activity)
            val view = EmojiSearchActivity::class.java.getDeclaredField("emojiPageKeyboardView").apply {
                isAccessible = true
            }.get(activity) as EmojiPageKeyboardView
            assertFalse(view.background is BitmapDrawable,
                "2-row emoji search results strip must not stretch the full-keyboard custom background bitmap")
            val solidBg = assertIs<ColorDrawable>(view.background)
            assertEquals(Color.DKGRAY, solidBg.color)
        } finally {
            mColorsField.set(settingsValues, previousColors)
        }
    }

    @Test fun emojiPalettesReloadsRecentEmojisAddedExternally() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.onCreateInputView()
        RecentEmojis.set(listOf("🔥"))
        try {
            val switcher = KeyboardSwitcher.getInstance()
            switcher.setEmojiKeyboard()
            val palettes = switcher.emojiPalettesView
            val categoryField = palettes.javaClass.getDeclaredField("mEmojiCategory").apply { isAccessible = true }
            val category = categoryField.get(palettes) as EmojiCategory
            assertEquals(listOf("🔥"), category.getKeyboard(EmojiCategory.Category.RECENTS, 0).sortedKeys.map { it.label })

            RecentEmojis.add("😀")
            switcher.setEmojiKeyboard()
            assertEquals(listOf("😀", "🔥"), category.getKeyboard(EmojiCategory.Category.RECENTS, 0).sortedKeys.map { it.label })
        } finally {
            RecentEmojis.set(emptyList())
        }
    }
}
