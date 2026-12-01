// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class KeyCodeDescriptionMapperTest {
    @Test fun clipboardPopupHasAMeaningfulSpokenName() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(context.getString(R.string.spoken_description_mode_clipboard),
            KeyCodeDescriptionMapper.instance.getDescriptionForCodePoint(context, KeyCode.CLIPBOARD))
    }
}
