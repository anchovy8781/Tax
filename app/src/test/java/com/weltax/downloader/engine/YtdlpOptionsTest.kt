package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class YtdlpOptionsTest {
    private val parsed = ParsedUrl("dQw4w9WgXcQ")

    private fun List<Arg>.has(flag: String, value: String? = null) = any { it.flag == flag && it.value == value }
    private fun List<Arg>.valueOf(flag: String) = first { it.flag == flag }.value

    @Test
    fun mp3Arguments() {
        val args = YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP3, 256), "/data/jobs/j1", null)
        assertTrue(args.has("-x"))
        assertTrue(args.has("--audio-format", "mp3"))
        assertEquals("256K", args.valueOf("--audio-quality"))
        assertEquals("ba/b", args.valueOf("-f"))
        assertEquals("/data/jobs/j1/%(id)s.%(ext)s", args.valueOf("-o"))
        assertTrue(args.has("--no-playlist"))
        assertFalse(args.any { it.flag == "--merge-output-format" })
    }

    @Test
    fun mp4Arguments() {
        val args = YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP4, 720), "/d", null)
        assertEquals("bv*+ba/b", args.valueOf("-f"))
        assertEquals("res:720,vcodec:h264,acodec:m4a", args.valueOf("-S"))
        assertEquals("mp4", args.valueOf("--merge-output-format"))
        assertEquals("mp4", args.valueOf("--remux-video"))
        assertFalse(args.any { it.flag == "-x" })
    }

    @Test
    fun jsRuntimeIsPassedOnlyWhenKnown() {
        val without = YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP3, 192), "/d", null)
        assertFalse(without.any { it.flag == "--js-runtimes" })
        val with = YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP3, 192), "/d", "/lib/libqjs.so")
        assertEquals("quickjs:/lib/libqjs.so", with.valueOf("--js-runtimes"))
        assertEquals("quickjs:/lib/libqjs.so", YtdlpOptions.info(parsed, "/lib/libqjs.so").valueOf("--js-runtimes"))
    }

    @Test
    fun infoArgumentsOnlyDumpJson() {
        val args = YtdlpOptions.info(parsed, null)
        assertTrue(args.has("--dump-single-json"))
        assertTrue(args.has("--skip-download"))
        assertTrue(args.has("--no-playlist"))
        assertFalse(args.any { it.flag == "-o" })
    }

    @Test
    fun invalidQualityNeverReachesTheCommandLine() {
        for (bad in listOf(0, 1, 100, 999, 4320)) {
            try {
                YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP4, bad), "/d", null)
                fail("허용되지 않는 화질이 통과했다: $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun noArgumentValueCarriesTheUserUrl() {
        // yt-dlp 에 넘기는 URL 은 request 생성자에서 재구성된 canonical 뿐이다. 옵션 값에는 URL 이 없다.
        val args = YtdlpOptions.download(DownloadSpec(parsed, OutputFormat.MP4, 480), "/d", null) +
            YtdlpOptions.info(parsed, null)
        assertTrue(args.none { it.value?.contains("youtu") == true })
    }
}
