package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MediaInfoTest {
    private val parsed = ParsedUrl("dQw4w9WgXcQ")

    private fun info(maxResolution: Int?) = MediaInfo(
        videoId = parsed.videoId,
        title = "t",
        uploader = null,
        durationSeconds = 10,
        thumbnailUrl = parsed.thumbnail,
        maxResolution = maxResolution,
    )

    private fun assertFails(kind: ErrorKind, json: String) {
        try {
            MediaInfoParser.parse(json, parsed)
            fail("실패해야 하는 입력이 통과했다")
        } catch (e: WeltaxException) {
            assertEquals(kind, e.kind)
        }
    }

    @Test
    fun parsesTypicalVideo() {
        val json = """
            {"id":"dQw4w9WgXcQ","title":"Never Gonna Give You Up","uploader":"Rick","duration":213.0,
             "is_live":false,"live_status":"not_live",
             "formats":[
               {"vcodec":"none","acodec":"opus","height":null,"width":null},
               {"vcodec":"avc1.4d401e","height":360,"width":640},
               {"vcodec":"avc1.64001f","height":720,"width":1280},
               {"vcodec":"vp09.00.40.08","height":1080,"width":1920}
             ]}
        """.trimIndent()
        val result = MediaInfoParser.parse(json, parsed)
        assertEquals("Never Gonna Give You Up", result.title)
        assertEquals("Rick", result.uploader)
        assertEquals(213L, result.durationSeconds)
        assertEquals(1080, result.maxResolution)
        assertEquals(parsed.thumbnail, result.thumbnailUrl)
        assertEquals(listOf(1080, 720, 480, 360, 240), result.mp4Tiers())
    }

    @Test
    fun usesShorterSideForVerticalVideo() {
        val json = """{"id":"dQw4w9WgXcQ","title":"s","formats":[{"vcodec":"avc1","height":1920,"width":1080}]}"""
        assertEquals(1080, MediaInfoParser.parse(json, parsed).maxResolution)
    }

    @Test
    fun handlesJsonNullsWithoutTurningThemIntoText() {
        val json = """{"id":"dQw4w9WgXcQ","title":null,"uploader":null,"channel":null,"duration":null,"formats":null}"""
        val result = MediaInfoParser.parse(json, parsed)
        assertEquals("제목 없음", result.title)
        assertNull(result.uploader)
        assertNull(result.durationSeconds)
        assertNull(result.maxResolution)
        assertFalse(result.canMp4)
    }

    @Test
    fun fallsBackToChannelWhenUploaderMissing() {
        val json = """{"id":"dQw4w9WgXcQ","title":"x","channel":"Some Channel"}"""
        assertEquals("Some Channel", MediaInfoParser.parse(json, parsed).uploader)
    }

    @Test
    fun removesBidiControlsFromDisplayedTitle() {
        val json = "{\"id\":\"dQw4w9WgXcQ\",\"title\":\"a\\u202Eb\"}"
        assertEquals("ab", MediaInfoParser.parse(json, parsed).title)
    }

    @Test
    fun rejectsLiveAndUpcoming() {
        assertFails(ErrorKind.Live, """{"id":"dQw4w9WgXcQ","title":"x","is_live":true}""")
        assertFails(ErrorKind.Live, """{"id":"dQw4w9WgXcQ","title":"x","live_status":"is_upcoming"}""")
        assertFails(ErrorKind.Live, """{"id":"dQw4w9WgXcQ","title":"x","live_status":"post_live"}""")
    }

    @Test
    fun rejectsTooLongVideos() {
        assertFails(ErrorKind.TooLong, """{"id":"dQw4w9WgXcQ","title":"x","duration":${MAX_DURATION_SECONDS + 1}}""")
        // 한도 정확히는 허용
        MediaInfoParser.parse("""{"id":"dQw4w9WgXcQ","title":"x","duration":$MAX_DURATION_SECONDS}""", parsed)
    }

    @Test
    fun rejectsBrokenOrEmptyDocuments() {
        assertFails(ErrorKind.Unavailable, "")
        assertFails(ErrorKind.Unavailable, "not json")
        assertFails(ErrorKind.Unavailable, "{}")
        assertFails(ErrorKind.Unavailable, """{"id":"","title":"x"}""")
    }

    @Test
    fun mp4TiersFollowSourceResolution() {
        assertEquals(listOf(1080, 720, 480, 360, 240), info(1080).mp4Tiers())
        assertEquals(listOf(1080, 720, 480, 360, 240), info(2160).mp4Tiers())
        assertEquals(listOf(720, 480, 360, 240), info(720).mp4Tiers())
        assertEquals(listOf(480, 360, 240), info(640).mp4Tiers())
        assertEquals(listOf(240), info(144).mp4Tiers())
        assertTrue(info(null).mp4Tiers().isEmpty())
    }

    @Test
    fun defaultQualities() {
        assertEquals(DEFAULT_MP3_BITRATE, info(720).defaultQuality(OutputFormat.MP3))
        assertEquals(720, info(720).defaultQuality(OutputFormat.MP4))
        assertEquals(1080, info(1080).defaultQuality(OutputFormat.MP4))
    }

    @Test
    fun validateQualityAcceptsOnlyAllowedValues() {
        validateQuality(OutputFormat.MP3, 320)
        validateQuality(OutputFormat.MP4, 480)
        for ((format, value) in listOf(
            OutputFormat.MP3 to 100, OutputFormat.MP3 to 720, OutputFormat.MP4 to 320,
            OutputFormat.MP4 to 0, OutputFormat.MP4 to -1, OutputFormat.MP4 to 4320,
        )) {
            try {
                validateQuality(format, value)
                fail("허용되지 않는 값이 통과했다: $format $value")
            } catch (_: IllegalArgumentException) {
            }
        }
    }
}
