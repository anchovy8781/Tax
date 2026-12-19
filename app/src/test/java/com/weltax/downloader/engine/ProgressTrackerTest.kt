package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTrackerTest {
    private val dest = "[download] Destination: /x/dQw4w9WgXcQ.f251.webm"

    @Test
    fun mp3UsesNinetyPercentForTheDownload() {
        val t = ProgressTracker(OutputFormat.MP3)
        val start = t.onUpdate(0f, -1, "[youtube] dQw4w9WgXcQ: Downloading webpage")
        assertEquals(0, start.percent)
        assertEquals(Phase.Preparing, start.phase)

        assertEquals(0, t.onUpdate(0f, -1, dest).percent)
        val half = t.onUpdate(50f, 12, "[download]  50.0% of 3.00MiB at 1MiB/s ETA 00:12")
        assertEquals(45, half.percent)
        assertEquals(Phase.Downloading, half.phase)
        assertEquals(12L, half.etaSeconds)
        assertEquals(90, t.onUpdate(100f, 0, "[download] 100% of 3.00MiB").percent)

        val converting = t.onUpdate(100f, 0, "[ExtractAudio] Destination: /x/dQw4w9WgXcQ.mp3")
        assertEquals(Phase.Converting, converting.phase)
        assertEquals(90, converting.percent)
        assertNull(converting.etaSeconds)
    }

    @Test
    fun mp4SplitsTheDownloadAcrossVideoAndAudioStreams() {
        val t = ProgressTracker(OutputFormat.MP4)
        t.onUpdate(0f, -1, "[download] Destination: /x/v.f136.mp4")
        assertEquals(22, t.onUpdate(50f, 30, "[download]  50.0%").percent)
        assertEquals(45, t.onUpdate(100f, 0, "[download] 100%").percent)

        // 두 번째 스트림이 시작되면 yt-dlp 의 퍼센트는 0 으로 돌아가지만 전체 진행률은 뒤로 가지 않는다.
        assertEquals(45, t.onUpdate(0f, -1, "[download] Destination: /x/a.f140.m4a").percent)
        assertEquals(67, t.onUpdate(50f, 5, "[download]  50.0%").percent)
        assertEquals(90, t.onUpdate(100f, 0, "[download] 100%").percent)

        val merging = t.onUpdate(100f, 0, "[Merger] Merging formats into \"/x/dQw4w9WgXcQ.mp4\"")
        assertEquals(Phase.Converting, merging.phase)
        assertEquals(90, merging.percent)
    }

    @Test
    fun progressNeverGoesBackwards() {
        val t = ProgressTracker(OutputFormat.MP3)
        t.onUpdate(0f, -1, dest)
        assertEquals(63, t.onUpdate(70f, 3, "[download]  70.0%").percent)
        assertEquals(63, t.onUpdate(10f, 3, "[download]  10.0%").percent)
        assertEquals(63, t.onUpdate(-1f, -1, "garbage").percent)
    }

    @Test
    fun staysInConvertingOnceConversionStarted() {
        val t = ProgressTracker(OutputFormat.MP4)
        t.onUpdate(100f, 0, "[VideoRemuxer] Remuxing video from webm to mp4")
        val later = t.onUpdate(30f, 9, "[download] 30%")
        assertEquals(Phase.Converting, later.phase)
        assertEquals(90, later.percent)
    }

    @Test
    fun singleStreamMp4DoesNotStallAtHalf() {
        val t = ProgressTracker(OutputFormat.MP4)
        t.onUpdate(0f, -1, dest)
        assertEquals(45, t.onUpdate(100f, 0, "[download] 100%").percent)
        // 합칠 스트림이 없는 포맷이어도 후처리 단계에 들어가면 90% 로 맞춰진다.
        assertEquals(90, t.onUpdate(100f, 0, "[Metadata] Adding metadata to \"/x/a.mp4\"").percent)
    }

    @Test
    fun etaIsHiddenWhenUnknown() {
        val t = ProgressTracker(OutputFormat.MP3)
        t.onUpdate(0f, -1, dest)
        assertNull(t.onUpdate(5f, -1, "[download] 5%").etaSeconds)
        assertTrue(t.onUpdate(6f, 40, "[download] 6%").etaSeconds == 40L)
    }
}
