package com.weltax.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class YoutubeUrlTest {
    private val id = "dQw4w9WgXcQ"

    private fun assertId(input: String) = assertEquals(input, id, YoutubeUrl.parse(input).videoId)

    private fun assertInvalid(input: String, message: String = YoutubeUrl.MSG_GENERIC) {
        try {
            YoutubeUrl.parse(input)
            fail("거부되어야 하는 입력이 통과했다: $input")
        } catch (e: InvalidUrlException) {
            assertEquals(input, message, e.message)
        }
    }

    @Test
    fun acceptsCommonForms() {
        assertId("https://www.youtube.com/watch?v=$id")
        assertId("https://youtube.com/watch?v=$id&list=PLabc&t=10s")
        assertId("https://m.youtube.com/watch?v=$id")
        assertId("https://music.youtube.com/watch?v=$id")
        assertId("https://youtu.be/$id")
        assertId("https://youtu.be/$id?si=abcDEF123")
        assertId("https://www.youtube.com/shorts/$id")
        assertId("https://www.youtube.com/live/$id")
        assertId("https://www.youtube.com/embed/$id")
        assertId("https://www.youtube.com/v/$id")
        assertId("http://www.youtube.com/watch?v=$id")
        assertId("https://www.youtube.com:443/watch?v=$id")
        assertId("youtu.be/$id")
        assertId("  https://youtu.be/$id  ")
        assertId("https://WWW.YouTube.COM/watch?v=$id")
        assertId("https://www.youtube.com./watch?v=$id")
        assertId("https://www.youtube.com/watch?v=$id#t=30")
    }

    @Test
    fun rebuildsCanonicalUrlFromIdOnly() {
        val parsed = YoutubeUrl.parse("https://youtu.be/$id?si=tracking&feature=share")
        assertEquals("https://www.youtube.com/watch?v=$id", parsed.canonical)
        assertEquals("https://i.ytimg.com/vi/$id/hqdefault.jpg", parsed.thumbnail)
    }

    @Test
    fun rejectsOtherHostsAndParserTricks() {
        assertInvalid("https://evil.com/watch?v=$id")
        assertInvalid("https://youtube.com.evil.com/watch?v=$id")
        assertInvalid("https://notyoutube.com/watch?v=$id")
        assertInvalid("https://www.youtube.com@evil.com/watch?v=$id")
        assertInvalid("https://user:pw@www.youtube.com/watch?v=$id")
        assertInvalid("https://www.youtube.com:8080/watch?v=$id")
        assertInvalid("https://www.youtube.com:abc/watch?v=$id")
        assertInvalid("https://[::1]/watch?v=$id")
        assertInvalid("https://127.0.0.1/watch?v=$id")
        assertInvalid("https://vimeo.com/12345678")
    }

    @Test
    fun rejectsOtherSchemes() {
        assertInvalid("file:///etc/passwd")
        assertInvalid("javascript:alert(1)")
        assertInvalid("ftp://youtu.be/$id")
        assertInvalid("content://media/external/video/1")
    }

    @Test
    fun rejectsMalformedIdsAndInput() {
        assertInvalid("https://www.youtube.com/watch?v=short")
        assertInvalid("https://www.youtube.com/watch?v=${id}X")
        assertInvalid("https://www.youtube.com/watch?v=dQw4w9WgXc%")
        assertInvalid("https://www.youtube.com/watch")
        assertInvalid("https://www.youtube.com/")
        assertInvalid("https://www.youtube.com/@somechannel")
        assertInvalid("https://www.youtube.com/watch?v=$id and more")
        assertInvalid("https://www.youtube.com/watch?v=$id\nhttps://evil.com/")
        assertInvalid("https://www.youtube.com/wat\tch?v=$id")
        assertInvalid("")
        assertInvalid("   ")
        assertInvalid("https://www.youtube.com/watch?v=" + "a".repeat(YoutubeUrl.MAX_URL_LENGTH))
    }

    @Test
    fun playlistOnlyLinksGetSpecificMessage() {
        assertInvalid("https://www.youtube.com/playlist?list=PLabcdefghijk", YoutubeUrl.MSG_PLAYLIST)
        assertInvalid("https://www.youtube.com/watch?list=PLabcdefghijk", YoutubeUrl.MSG_PLAYLIST)
    }

    @Test
    fun extractsLinkFromSharedText() {
        assertEquals(
            "https://youtu.be/$id?si=abc",
            YoutubeUrl.extractFromSharedText("재밌는 영상이에요\nhttps://youtu.be/$id?si=abc"),
        )
        assertEquals(
            "https://youtu.be/$id",
            YoutubeUrl.extractFromSharedText("보세요 (https://youtu.be/$id)."),
        )
        assertEquals("youtu.be/$id", YoutubeUrl.extractFromSharedText("youtu.be/$id"))
        assertEquals(
            "www.youtube.com/watch?v=$id",
            YoutubeUrl.extractFromSharedText("www.youtube.com/watch?v=$id 보기"),
        )
        assertNull(YoutubeUrl.extractFromSharedText("링크가 없는 문장입니다"))
        assertNull(YoutubeUrl.extractFromSharedText(""))
    }

    @Test
    fun extractedTextStillGoesThroughValidation() {
        // 추출은 후보만 꺼낼 뿐이고, 허용 목록 검증은 parse 가 책임진다.
        val candidate = YoutubeUrl.extractFromSharedText("열어보세요 https://evil.com/watch?v=$id")
        assertEquals("https://evil.com/watch?v=$id", candidate)
        assertInvalid(candidate!!)
    }
}
