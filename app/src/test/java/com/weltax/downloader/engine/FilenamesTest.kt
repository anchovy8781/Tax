package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.text.Normalizer

class FilenamesTest {
    @Test
    fun replacesPathAndReservedCharacters() {
        assertEquals("a b c d e f g h i j", Filenames.sanitizeStem("a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("etc passwd", Filenames.sanitizeStem("../../etc/passwd"))
        assertFalse(Filenames.sanitizeStem("../../etc/passwd").contains('/'))
    }

    @Test
    fun stripsControlAndBidiCharacters() {
        // U+202E(오른쪽-왼쪽 덮어쓰기)는 "song3pm.exe" 처럼 확장자를 위장하는 데 쓰인다.
        assertEquals("songgnp.exe", Filenames.sanitizeStem("song\u202Egnp.exe"))
        assertEquals("abc", Filenames.sanitizeStem("a\u0000b\nc"))
        assertEquals("ab", Filenames.sanitizeStem("a\u200Fb"))
    }

    @Test
    fun trimsDotsAndSpaces() {
        assertEquals("name", Filenames.sanitizeStem("  name...  "))
        assertEquals("a b", Filenames.sanitizeStem("a    b"))
        assertEquals("hidden", Filenames.sanitizeStem("...hidden"))
    }

    @Test
    fun fallsBackForEmptyOrReservedNames() {
        assertEquals("weltax", Filenames.sanitizeStem(null))
        assertEquals("weltax", Filenames.sanitizeStem(""))
        assertEquals("weltax", Filenames.sanitizeStem("???"))
        assertEquals("weltax", Filenames.sanitizeStem("CON"))
        assertEquals("weltax", Filenames.sanitizeStem("nul.txt"))
        assertEquals("weltax", Filenames.sanitizeStem("COM1"))
        assertEquals("console", Filenames.sanitizeStem("console"))
        assertEquals("custom", Filenames.sanitizeStem("", fallback = "custom"))
    }

    @Test
    fun limitsLengthByCharactersAndBytes() {
        assertEquals(Filenames.MAX_STEM_CHARS, Filenames.sanitizeStem("a".repeat(500)).length)

        val korean = Filenames.sanitizeStem("가".repeat(100))
        assertTrue(korean.isNotEmpty())
        assertTrue(korean.toByteArray(Charsets.UTF_8).size <= Filenames.MAX_STEM_BYTES)
        assertTrue(korean.all { it == '가' })

        val emoji = Filenames.sanitizeStem("\uD83D\uDE00".repeat(100))
        assertTrue(emoji.toByteArray(Charsets.UTF_8).size <= Filenames.MAX_STEM_BYTES)
        // 서로게이트 쌍이 중간에서 잘리지 않아야 한다.
        assertTrue(emoji.codePoints().toArray().all { it == 0x1F600 })
    }

    @Test
    fun normalizesToNfc() {
        val decomposed = Normalizer.normalize("é", Normalizer.Form.NFD)
        assertEquals("é", Filenames.sanitizeStem(decomposed))
    }

    @Test
    fun buildsFileNameWithAllowedExtensionsOnly() {
        assertEquals("노래.mp3", Filenames.build("노래", "MP3"))
        assertEquals("노래.mp4", Filenames.build("노래", ".mp4"))
        try {
            Filenames.build("x", "exe")
            fail("허용되지 않는 확장자가 통과했다")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun stripUnsafeKeepsPathCharactersForDisplay() {
        assertEquals("a/b", Filenames.stripUnsafe("a/b\u202E"))
    }
}
