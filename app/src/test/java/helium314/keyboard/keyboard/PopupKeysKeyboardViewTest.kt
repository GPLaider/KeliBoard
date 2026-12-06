package helium314.keyboard.keyboard

import android.content.Context
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PopupKeysKeyboardViewTest {
    @Config(shadows = [ShadowProximityInfo::class])
    @Test fun popupAnchorUsesWidthOfWideKeys() {
        val params = PopupKeysKeyboard.PopupKeysKeyboardParams()
        params.mId = KeyboardLayoutSet.getFakeKeyboardId(KeyboardElement.ALPHABET)
        params.mAbsolutePopupKeyWidth = 32
        params.GRID_WIDTH = 1
        params.GRID_HEIGHT = 1
        params.setParameters(4, 2, 60, 50, 100, 300, true, false, 8)
        assertEquals(params.getDefaultKeyCoordX() + 30, PopupKeysKeyboard(params).defaultCoordX)
    }

    @Test fun multiRowPopupExtendsHitBoxesAtTheActualOuterEdges() {
        val params = PopupKeysKeyboard.PopupKeysKeyboardParams()
        params.mTopPadding = 3
        params.mBottomPadding = 6
        params.setParameters(4, 2, 40, 50, 100, 200, true, false, 0)
        val bottom = Mockito.mock(Key::class.java)
        val top = Mockito.mock(Key::class.java)
        params.markAsEdgeKey(bottom, 0)
        params.markAsEdgeKey(top, 1)
        Mockito.verify(bottom).markAsBottomEdge(params)
        Mockito.verify(bottom, Mockito.never()).markAsTopEdge(params)
        Mockito.verify(top).markAsTopEdge(params)
        Mockito.verify(top, Mockito.never()).markAsBottomEdge(params)
    }

    @Test fun lockPopupsDispatchFullKeyLifecycle() {
        Robolectric.setupService(LatinIME::class.java)
        val listener = Mockito.mock(KeyboardActionListener::class.java)
        val view = TestPopupKeysKeyboardView(RuntimeEnvironment.getApplication())

        for (code in listOf(KeyCode.CAPS_LOCK, KeyCode.CTRL_LOCK)) {
            val key = Mockito.mock(Key::class.java)
            Mockito.`when`(key.code).thenReturn(code)

            view.dispatch(key, listener)

            Mockito.inOrder(listener).apply {
                verify(listener).onPressKey(code, 0, 1, HapticEvent.NO_HAPTICS)
                verify(listener).onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                verify(listener).onReleaseKey(code, false)
            }
            Mockito.clearInvocations(listener)
        }
    }

    private class TestPopupKeysKeyboardView(context: Context) : PopupKeysKeyboardView(context, null) {
        private val testKeyboard = Mockito.mock(Keyboard::class.java)

        override fun getKeyboard() = testKeyboard

        fun dispatch(key: Key, listener: KeyboardActionListener) {
            mListener = listener
            onKeyInput(key, 0, 0)
        }
    }
}
