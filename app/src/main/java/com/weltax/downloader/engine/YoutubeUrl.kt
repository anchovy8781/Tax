package com.weltax.downloader.engine

import java.net.URLDecoder

/** 사용자에게 그대로 보여줘도 안전한 메시지를 담은 입력 오류. */
class InvalidUrlException(message: String) : Exception(message)

data class ParsedUrl(val videoId: String) {
    /** yt-dlp 에는 항상 이 재구성된 URL 만 넘긴다. */
    val canonical: String get() = "https://www.youtube.com/watch?v=$videoId"
    val thumbnail: String get() = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
}

/**
 * YouTube URL 검증과 정규화.
 *
 * 보안 원칙: 사용자가 준 문자열을 다운로더에 절대 그대로 넘기지 않는다.
 * 호스트 allowlist(정확히 일치) → 11자리 video id 추출 → 직접 재구성한 URL 만 사용한다.
 * 따라서 yt-dlp 가 지원하는 다른 사이트, file:// 같은 스킴, 내부망 주소는 구조적으로 도달할 수 없다.
 * `youtube.com@evil.com`(userinfo), `youtube.com.evil.com`(접미사) 같은 파서 차이 우회는
 * userinfo 거부와 정확한 호스트 일치로 막는다.
 */
object YoutubeUrl {
    const val MAX_URL_LENGTH = 2048
    const val MSG_GENERIC = "올바른 YouTube 영상 링크를 넣어 주세요. (예: https://youtu.be/...)"
    const val MSG_PLAYLIST = "재생목록 링크는 지원하지 않아요. 영상 하나의 링크를 넣어 주세요."

    private val allowedHosts = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        "youtu.be", "www.youtu.be",
    )
    private val shortHosts = setOf("youtu.be", "www.youtu.be")
    private val idPrefixPaths = setOf("shorts", "live", "embed", "v")
    private val videoIdRe = Regex("[A-Za-z0-9_-]{11}")
    private val urlRe = Regex("""^([A-Za-z][A-Za-z0-9+.\-]*)://([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#.*)?$""")
    private val urlInText = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val bareYoutubeInText = Regex(
        """(?:www\.|m\.|music\.)?(?:youtube\.com|youtu\.be)/[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingJunk = charArrayOf('.', ',', ';', ')', ']', '!', '"', '\'')

    /**
     * 공유 시트나 붙여넣기로 들어온 문장("제목 https://youtu.be/...")에서 링크 후보를 꺼낸다.
     * 링크가 없으면 null. 반환값은 아직 검증 전이므로 반드시 [parse] 를 거쳐야 한다.
     */
    fun extractFromSharedText(text: String): String? {
        val direct = urlInText.find(text)?.value
        val candidate = direct ?: bareYoutubeInText.find(text)?.value
        return candidate?.trimEnd(*trailingJunk)?.takeIf { it.isNotEmpty() }
    }

    fun parse(raw: String): ParsedUrl {
        var text = raw.trim()
        if (text.isEmpty() || text.length > MAX_URL_LENGTH) throw InvalidUrlException(MSG_GENERIC)
        // 내부 공백·제어문자는 파서마다 해석이 다르므로 일괄 거부한다.
        if (text.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            throw InvalidUrlException(MSG_GENERIC)
        }
        if (!text.contains("://")) text = "https://$text" // "youtu.be/xxxx" 처럼 스킴 없이 붙여넣은 경우

        val match = urlRe.matchEntire(text) ?: throw InvalidUrlException(MSG_GENERIC)
        val scheme = match.groupValues[1].lowercase()
        val authority = match.groupValues[2]
        val path = match.groupValues[3]
        val queryString = match.groupValues[4]

        if (scheme != "http" && scheme != "https") throw InvalidUrlException(MSG_GENERIC)
        if (authority.contains('@')) throw InvalidUrlException(MSG_GENERIC) // userinfo 거부
        if (authority.startsWith("[")) throw InvalidUrlException(MSG_GENERIC) // IPv6 리터럴 거부

        var hostPart = authority
        var port: Int? = null
        val colon = authority.lastIndexOf(':')
        if (colon >= 0) {
            hostPart = authority.substring(0, colon)
            val portText = authority.substring(colon + 1)
            if (portText.isNotEmpty()) {
                port = portText.toIntOrNull() ?: throw InvalidUrlException(MSG_GENERIC)
            }
        }
        if (port != null && port != 80 && port != 443) throw InvalidUrlException(MSG_GENERIC)

        val host = hostPart.trimEnd('.').lowercase()
        if (host !in allowedHosts) throw InvalidUrlException(MSG_GENERIC)

        val segments = path.split('/').filter { it.isNotEmpty() }
        val query = parseQuery(queryString)

        var videoId: String? = null
        if (host in shortHosts) {
            videoId = segments.firstOrNull()
        } else if (segments.firstOrNull() == "watch") {
            videoId = query["v"]
        } else if (segments.size >= 2 && segments[0] in idPrefixPaths) {
            videoId = segments[1]
        }

        if (videoId == null) {
            if (query.containsKey("list") || segments.firstOrNull() == "playlist") {
                throw InvalidUrlException(MSG_PLAYLIST)
            }
            throw InvalidUrlException(MSG_GENERIC)
        }
        if (!videoIdRe.matches(videoId)) throw InvalidUrlException(MSG_GENERIC)
        return ParsedUrl(videoId)
    }

    /** 같은 키가 여러 번 나오면 첫 값을 쓴다. 값이 빈 항목은 무시한다. */
    private fun parseQuery(queryString: String): Map<String, String> {
        if (queryString.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in queryString.split('&').take(50)) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = decode(if (eq >= 0) pair.substring(0, eq) else pair)
            val value = if (eq >= 0) decode(pair.substring(eq + 1)) else ""
            if (key.isNotEmpty() && value.isNotEmpty() && key !in result) result[key] = value
        }
        return result
    }

    private fun decode(s: String): String =
        try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: IllegalArgumentException) {
            s
        }
}
