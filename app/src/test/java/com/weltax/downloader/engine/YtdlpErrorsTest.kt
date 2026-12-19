package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtdlpErrorsTest {
    private fun kind(raw: String) = YtdlpErrors.translate(raw).kind

    @Test
    fun mapsKnownYtdlpErrors() {
        assertEquals(
            ErrorKind.Blocked,
            kind("ERROR: [youtube] abc: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies"),
        )
        assertEquals(ErrorKind.Unavailable, kind("ERROR: [youtube] abc: Sign in to confirm your age"))
        assertEquals(ErrorKind.Unavailable, kind("ERROR: [youtube] abc: Private video. Sign in if you've been granted access"))
        assertEquals(ErrorKind.Unavailable, kind("ERROR: [youtube] abc: Video unavailable"))
        assertEquals(ErrorKind.Unavailable, kind("This video is not available in your country"))
        assertEquals(ErrorKind.Unavailable, kind("Join this channel to get access to members-only content"))
        assertEquals(ErrorKind.Live, kind("ERROR: This live event will begin in 3 hours"))
        assertEquals(ErrorKind.FormatUnavailable, kind("ERROR: Requested format is not available"))
        assertEquals(ErrorKind.Blocked, kind("ERROR: unable to download video data: HTTP Error 429: Too Many Requests"))
    }

    @Test
    fun suggestsUpdateForExtractorBreakage() {
        assertEquals(ErrorKind.Outdated, kind("WARNING: [youtube] No supported JavaScript runtime could be found"))
        assertEquals(ErrorKind.Outdated, kind("ERROR: [youtube] abc: n challenge solving failed"))
        assertEquals(ErrorKind.Outdated, kind("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertTrue(YtdlpErrors.translate("n challenge solving failed").updateMayHelp)
    }

    @Test
    fun mapsEnvironmentErrors() {
        assertEquals(ErrorKind.Network, kind("<urlopen error [Errno -2] Name or service not known>"))
        assertEquals(ErrorKind.Network, kind("ERROR: Unable to download webpage: The read operation timed out"))
        assertEquals(ErrorKind.Storage, kind("OSError: [Errno 28] No space left on device"))
    }

    @Test
    fun unknownErrorsOfferUpdateButHideRawText() {
        val raw = "Traceback (most recent call last): File \"/data/user/0/com.weltax.downloader/x.py\" boom"
        val translated = YtdlpErrors.translate(raw)
        assertEquals(ErrorKind.Unknown, translated.kind)
        assertTrue(translated.updateMayHelp)
        assertFalse(translated.message.contains("Traceback"))
        assertFalse(translated.message.contains("/data/user"))
    }

    @Test
    fun nonRecoverableKindsDoNotOfferUpdate() {
        assertFalse(YtdlpErrors.translate("Private video").updateMayHelp)
        assertFalse(YtdlpErrors.translate("No space left on device").updateMayHelp)
        assertFalse(YtdlpErrors.canceled().updateMayHelp)
    }
}
