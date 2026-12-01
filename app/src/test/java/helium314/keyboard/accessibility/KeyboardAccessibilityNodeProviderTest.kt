// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import android.graphics.Rect
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardView
import helium314.keyboard.latin.LatinIME
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class KeyboardAccessibilityNodeProviderTest {
    @Test fun sparseKeyBoundsKeepTheAccessibleTouchCenterInsideTheVisibleKey() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val key = Mockito.mock(Key::class.java)
        Mockito.`when`(key.code).thenReturn('a'.code)
        Mockito.`when`(key.label).thenReturn("a")
        Mockito.`when`(key.x).thenReturn(400)
        Mockito.`when`(key.y).thenReturn(20)
        Mockito.`when`(key.width).thenReturn(100)
        Mockito.`when`(key.height).thenReturn(80)
        Mockito.`when`(key.hitBox).thenReturn(Rect(0, 20, 500, 100))
        val keyboard = Mockito.mock(Keyboard::class.java)
        Mockito.`when`(keyboard.sortedKeys).thenReturn(listOf(key))
        val view = Mockito.mock(KeyboardView::class.java)
        Mockito.`when`(view.context).thenReturn(ime)
        Mockito.`when`(view.keyboard).thenReturn(keyboard)
        Mockito.doAnswer {
            val location = it.getArgument<IntArray>(0)
            location[0] = 50; location[1] = 100
            null
        }.`when`(view).getLocationOnScreen(Mockito.any(IntArray::class.java))
        @Suppress("UNCHECKED_CAST")
        val delegate = Mockito.mock(KeyboardAccessibilityDelegate::class.java) as KeyboardAccessibilityDelegate<KeyboardView>
        val node = KeyboardAccessibilityNodeProvider(view, delegate).createAccessibilityNodeInfo(0)!!
        val parent = Rect(); node.getBoundsInParent(parent)
        val screen = Rect(); node.getBoundsInScreen(screen)
        assertEquals(Rect(400, 20, 500, 100), parent)
        assertEquals(Rect(450, 120, 550, 200), screen)
    }
}
