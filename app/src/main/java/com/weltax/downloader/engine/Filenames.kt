package com.weltax.downloader.engine

import java.text.Normalizer

/**
 * 저장 파일명 정리. 영상 제목은 신뢰할 수 없는 입력이다.
 * 경로 구분자, 제어문자, 확장자 위장에 쓰이는 양방향(BiDi) 서식문자(U+202E 등),
 * 윈도우 예약어를 없애고, 파일시스템 한도(이름 255바이트)에 맞게 자른다.
 * 디스크의 임시 파일은 항상 `<video_id>.<ext>` 이고, 이 이름은 최종 저장 때만 쓴다.
 */
object Filenames {
    const val DEFAULT_STEM = "weltax"
    const val MAX_STEM_CHARS = 100

    /** 확장자와 중복 번호 접미사 여유를 두고 UTF-8 바이트로도 제한한다. */
    const val MAX_STEM_BYTES = 180

    private val forbiddenChars = Regex("""[\\/:*?"<>|]""")
    private val whitespaceRuns = Regex("""\s+""")
    private val strippedTypes: Set<Int> = setOf(
        Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE,
        Character.UNASSIGNED, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
    ).map { it.toInt() }.toSet()
    private val windowsReserved: Set<String> =
        setOf("con", "prn", "aux", "nul") +
            (1..9).map { "com$it" } +
            (1..9).map { "lpt$it" }
    private val allowedExtensions = setOf("mp3", "mp4")

    /** 화면에 보여줄 문자열에서 제어/서식 문자만 제거한다. (경로 문자는 그대로 둔다) */
    fun stripUnsafe(text: String?): String {
        val normalized = Normalizer.normalize(text ?: "", Normalizer.Form.NFC)
        val out = StringBuilder(normalized.length)
        var i = 0
        while (i < normalized.length) {
            val cp = normalized.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp) !in strippedTypes) out.appendCodePoint(cp)
        }
        return out.toString()
    }

    /** 제목을 안전한 파일명 본문(확장자 제외)으로 바꾼다. */
    fun sanitizeStem(title: String?, fallback: String = DEFAULT_STEM): String {
        var text = stripUnsafe(title)
        text = forbiddenChars.replace(text, " ")
        text = whitespaceRuns.replace(text, " ").trim { it == ' ' || it == '.' }
        text = truncate(text)
        if (text.isEmpty() || text.substringBefore('.').lowercase() in windowsReserved) return fallback
        return text
    }

    fun build(title: String?, ext: String, fallback: String = DEFAULT_STEM): String {
        val clean = ext.lowercase().trimStart('.')
        require(clean in allowedExtensions) { "허용되지 않는 확장자: $ext" }
        return "${sanitizeStem(title, fallback)}.$clean"
    }

    /** 코드포인트 수와 UTF-8 바이트 수 한도를 모두 만족하도록 뒤에서부터 자른다. */
    private fun truncate(text: String): String {
        var result = text
        if (result.codePointCount(0, result.length) > MAX_STEM_CHARS) {
            result = result.substring(0, result.offsetByCodePoints(0, MAX_STEM_CHARS))
        }
        while (result.isNotEmpty() && result.toByteArray(Charsets.UTF_8).size > MAX_STEM_BYTES) {
            result = result.substring(0, result.offsetByCodePoints(result.length, -1))
        }
        return result.trim { it == ' ' || it == '.' }
    }
}
