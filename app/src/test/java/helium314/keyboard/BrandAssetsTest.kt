// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class BrandAssetsTest {
    @Test fun launcherAndStoreUseReadmeArtwork() {
        val logo = "art/logo/keliboard-logo-512.png"
        assertTrue(File("../README.md").readText().contains("src=\"$logo\""))
        val expected = File("../$logo").readBytes()
        assertContentEquals(expected, File("src/main/res/drawable-nodpi/keliboard_logo.png").readBytes())
        assertContentEquals(expected, File("../fastlane/metadata/android/en-US/images/icon.png").readBytes())
    }
}
