// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.latin.*
import java.io.ByteArrayInputStream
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

    @Test fun whisperLanguageMapsLocalesAndAutoDetect() {
        assertEquals("ko", whisperLanguage("ko"))
        assertEquals("ko", whisperLanguage("ko_KR"))
        assertEquals("en", whisperLanguage("en-US"))
        assertEquals("zh", whisperLanguage("zh_CN"))
        assertEquals("auto", whisperLanguage(""))
        assertEquals("auto", whisperLanguage("   "))
        assertEquals("auto", whisperLanguage("ko", autoDetect = true))
        assertEquals("auto", whisperLanguage("en-GB", autoDetect = true))
    }

    @Test fun catalogUsesPinnedMitWhisperModels() {
        assertEquals(4, packs.size)
        assertEquals(4, packs.map { it.id }.distinct().size)
        for (pack in packs) {
            assertEquals(Engine.WHISPER, pack.engine)
            assertEquals("MIT", pack.license)
            assertTrue(pack.url.startsWith("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"))
            assertTrue(pack.url.endsWith("/${pack.id}.bin"))
            assertTrue(pack.sha.matches(Regex("[a-f0-9]{64}")))
            assertTrue(pack.bytes > 0)
        }
    }

    @Test fun digestAndSizeChecksRejectAlteredFiles() = runBlocking {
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

    @Test fun whisperHeaderValidationChecksGgmlMagic() {
        val magic = byteArrayOf(0x6c, 0x6d, 0x67, 0x67)
        assertTrue(VoiceModels.isValidWhisperHeader(magic))
        assertTrue(VoiceModels.isValidWhisperHeader(magic + ByteArray(64)))
        assertTrue(VoiceModels.isValidWhisperHeader(magic + ByteArray(64), 64))
        assertFalse(VoiceModels.isValidWhisperHeader(byteArrayOf(0x6c, 0x6d, 0x67)))
        assertFalse(VoiceModels.isValidWhisperHeader(ByteArray(0)))
        assertFalse(VoiceModels.isValidWhisperHeader(byteArrayOf(0x50, 0x4b, 0x03, 0x04)))
        assertFalse(VoiceModels.isValidWhisperHeader(byteArrayOf(0x01, 0x02, 0x03, 0x04)))
        assertFalse(VoiceModels.isValidWhisperHeader(magic, 3))
    }

    @Test fun customModelImportAcceptsValidGgmlAndRejectsInvalid() = runBlocking {
        val dir = File.createTempFile("voice-custom", ".dir").apply { delete(); mkdirs() }
        try {
            val magic = byteArrayOf(0x6c, 0x6d, 0x67, 0x67)
            val payload = magic + ByteArray(1024)
            val file = VoiceModels.installCustomFromStream(
                ByteArrayInputStream(payload), dir, "../../evil/model.bin", minBytes = 4L
            ) {}
            assertEquals("custom-model.bin", file.name)
            assertEquals(dir.canonicalFile, file.parentFile?.canonicalFile)
            assertTrue(file.isFile)
            assertEquals(payload.size.toLong(), file.length())

            val second = VoiceModels.installCustomFromStream(
                ByteArrayInputStream(payload), dir, "model.bin", minBytes = 4L
            ) {}
            assertEquals("custom-model-2.bin", second.name)

            assertFailsWith<IOException> {
                VoiceModels.installCustomFromStream(
                    ByteArrayInputStream(byteArrayOf(0x50, 0x4b, 0x03, 0x04) + ByteArray(1024)),
                    dir, "zip.bin", minBytes = 4L
                ) {}
            }
            assertFalse(File(dir, "custom-zip.bin").exists())

            assertFailsWith<IOException> {
                VoiceModels.installCustomFromStream(
                    ByteArrayInputStream(magic), dir, "tiny.bin", minBytes = 1024L
                ) {}
            }
            assertFalse(File(dir, "custom-tiny.bin").exists())

            assertFalse(dir.listFiles()!!.any { it.name.startsWith(".staging") })
        } finally {
            dir.deleteRecursively()
        }
    }
}
