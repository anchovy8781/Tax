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

    private fun dl(format: OutputFormat, q: Int = 0) =
        YtdlpOptions.download(DownloadSpec(parsed, format, q), "/d", null)

    @Test
    fun audioFormatsExtractWithoutQualityExceptMp3() {
        for ((format, ext) in listOf(
            OutputFormat.M4A to "m4a", OutputFormat.OPUS to "opus",
            OutputFormat.WAV to "wav", OutputFormat.FLAC to "flac",
        )) {
            val args = dl(format)
            assertTrue(args.has("-x"))
            assertTrue(args.has("--audio-format", ext))
            assertFalse("$ext 는 음질 옵션이 없다", args.any { it.flag == "--audio-quality" })
        }
        assertEquals("ba[ext=m4a]/ba/b", dl(OutputFormat.M4A).valueOf("-f"))
        assertEquals("ba[acodec=opus]/ba/b", dl(OutputFormat.OPUS).valueOf("-f"))
    }

    @Test
    fun webmAndMkvArguments() {
        val webm = dl(OutputFormat.WEBM, 720)
        assertEquals("webm", webm.valueOf("--merge-output-format"))
        assertEquals("res:720", webm.valueOf("-S"))
        // webm 에 담을 수 없는 코덱으로 합치지 않도록 대체 형식이 없다.
        assertEquals("bv*[ext=webm]+ba[ext=webm]/b[ext=webm]", webm.valueOf("-f"))
        val mkv = dl(OutputFormat.MKV, 1080)
        assertEquals("mkv", mkv.valueOf("--merge-output-format"))
        assertEquals("mkv", mkv.valueOf("--remux-video"))
    }

    @Test
    fun subtitleArguments() {
        val args = dl(OutputFormat.SRT)
        assertTrue(args.has("--skip-download"))
        assertTrue(args.has("--write-subs"))
        assertTrue(args.has("--write-auto-subs"))
        assertEquals("ko,en", args.valueOf("--sub-langs"))
        assertEquals("srt", args.valueOf("--convert-subs"))
        assertFalse(args.any { it.flag == "-x" || it.flag == "-f" })
    }

    @Test
    fun archiveIsNotADownloadTargetAndQualityMustBeZeroForOthers() {
        try {
            dl(OutputFormat.ZIP)
            fail("ZIP 은 내려받기 대상이 아니다")
        } catch (_: IllegalArgumentException) {
        }
        for (format in listOf(OutputFormat.M4A, OutputFormat.FLAC, OutputFormat.SRT)) {
            try {
                dl(format, 192)
                fail("$format 는 품질 값을 받지 않는다")
            } catch (_: IllegalArgumentException) {
            }
        }
    }
}
