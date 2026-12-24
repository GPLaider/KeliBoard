// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.latin.*
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class VoicePackTest {
    @Test fun koreanSpeechUsesRegionalPack() {
        assertEquals("ko-KR", speechTag("ko"))
        assertEquals("ko-KR", speechTag("ko_KR"))
        assertEquals("ko-KR", speechTag(speechTag("ko")))
        assertEquals("ko-KP", speechTag("ko-KP"))
        assertEquals("en-GB", speechTag("en-GB"))
    }

    @Test fun catalogUsesPinnedUpstreamArchives() {
        assertEquals(8, packs.map { it.id }.distinct().size)
        for (pack in packs) {
            assertTrue(pack.url.startsWith("https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"))
            assertTrue(pack.sha.matches(Regex("[a-f0-9]{64}")))
            assertTrue(pack.files.isNotEmpty())
            assertFalse(pack.files.any { it.startsWith("/") || it.contains("..") })
        }
    }

    @Test fun digestAndSizeChecksRejectAlteredArchives() = runBlocking {
        val data = "sample".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val pack = packs.first().copy(bytes = data.size.toLong(), sha = sha)
        val target = File.createTempFile("model", ".test")
        try {
            VoiceModels.verify(data.inputStream(), target, pack) {}
            for (bad in listOf("short", "long-file", "tamper"))
                assertFailsWith<IOException> { VoiceModels.verify(bad.byteInputStream(), target, pack) {} }
        } finally { target.delete() }
    }
}
