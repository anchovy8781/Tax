package com.weltax.downloader.engine

/** 오류의 종류. 화면이 어떤 복구 동작을 보여줄지 결정한다. */
enum class ErrorKind {
    /** 영상이 없음/비공개/연령 제한/지역 제한 등. 다시 시도해도 소용없다. */
    Unavailable,

    /** 라이브 방송, 프리미어 예정. */
    Live,

    TooLong,
    FormatUnavailable,

    /** YouTube 가 자동화 접근으로 판단해 막은 경우. */
    Blocked,

    /** 인터넷 연결 문제. */
    Network,

    /** YouTube 쪽 변경에 yt-dlp 가 맞지 않는 것으로 보이는 경우. 업데이트가 해법이다. */
    Outdated,

    Storage,
    Timeout,
    Canceled,

    /** 엔진 초기화 실패. */
    Engine,

    Unknown,
}

/**
 * 사용자에게 그대로 보여줘도 안전한 한국어 메시지만 담는다.
 * yt-dlp 원문, 경로 같은 내부 문자열은 절대 message 에 넣지 않는다(로그에만 남긴다).
 */
class WeltaxException(
    val kind: ErrorKind,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** yt-dlp 를 최신으로 올린 뒤 다시 시도할 가치가 있는가. */
    val updateMayHelp: Boolean
        get() = kind == ErrorKind.Outdated || kind == ErrorKind.Blocked || kind == ErrorKind.Unknown
}

/** yt-dlp 가 내놓은 오류 문자열을 사용자용 메시지로 매핑한다. 원문은 호출하는 쪽이 로그로 남긴다. */
object YtdlpErrors {
    fun translate(rawText: String, cause: Throwable? = null): WeltaxException {
        val text = rawText.lowercase()
        fun has(vararg needles: String) = needles.any { it in text }

        return when {
            has("not a bot", "confirm you’re not", "confirm you're not", "sign in to confirm") ->
                if (has("your age", "age-restricted", "age restricted")) {
                    WeltaxException(ErrorKind.Unavailable, "연령 제한 영상은 로그인 없이 받을 수 없어요.", cause)
                } else {
                    WeltaxException(
                        ErrorKind.Blocked,
                        "YouTube가 이 연결의 요청을 자동화된 접근으로 판단해 막았어요. " +
                            "Wi-Fi와 모바일 데이터를 바꿔 보거나 잠시 뒤에 다시 시도해 주세요.",
                        cause,
                    )
                }

            has("private video") ->
                WeltaxException(ErrorKind.Unavailable, "비공개 영상이에요.", cause)

            has("members-only", "members only", "join this channel") ->
                WeltaxException(ErrorKind.Unavailable, "채널 멤버 전용 영상이에요.", cause)

            has("age-restricted", "confirm your age", "age restricted") ->
                WeltaxException(ErrorKind.Unavailable, "연령 제한 영상은 로그인 없이 받을 수 없어요.", cause)

            has(
                "not available in your country", "blocked it in your country",
                "made this video available in your country", "geo-restrict", "geo restrict",
            ) -> WeltaxException(ErrorKind.Unavailable, "이 지역에서는 볼 수 없는 영상이에요.", cause)

            has("live event", "is live", "premieres in", "will begin in") ->
                WeltaxException(ErrorKind.Live, "라이브 방송과 프리미어 예정 영상은 받을 수 없어요.", cause)

            has("video unavailable", "has been removed", "no longer available", "does not exist", "copyright") ->
                WeltaxException(ErrorKind.Unavailable, "삭제되었거나 이용할 수 없는 영상이에요.", cause)

            has("requested format is not available") ->
                WeltaxException(
                    ErrorKind.FormatUnavailable,
                    "고른 화질이나 형식을 쓸 수 없어요. 다른 화질을 골라 보세요.",
                    cause,
                )

            has("http error 429", "too many requests") ->
                WeltaxException(
                    ErrorKind.Blocked,
                    "YouTube가 요청을 잠시 제한했어요. 조금 뒤에 다시 시도해 주세요.",
                    cause,
                )

            has("no supported javascript runtime", "n challenge solving failed", "signature solving failed",
                "unable to extract", "nsig extraction failed", "http error 403", "unable to download video data") ->
                WeltaxException(
                    ErrorKind.Outdated,
                    "YouTube가 바뀌어서 yt-dlp를 업데이트해야 할 수 있어요. 업데이트한 뒤 다시 시도해 주세요.",
                    cause,
                )

            has("no space left", "enospc") ->
                WeltaxException(ErrorKind.Storage, "저장 공간이 부족해요. 공간을 확보한 뒤 다시 시도해 주세요.", cause)

            has("unable to resolve", "name or service not known", "network is unreachable",
                "temporary failure", "timed out", "timeout", "connection", "ssl:") ->
                WeltaxException(ErrorKind.Network, "인터넷 연결을 확인한 뒤 다시 시도해 주세요.", cause)

            else ->
                WeltaxException(ErrorKind.Unknown, "처리하지 못했어요. yt-dlp를 업데이트한 뒤 다시 시도해 보세요.", cause)
        }
    }

    fun canceled() = WeltaxException(ErrorKind.Canceled, "취소했어요.")
    fun timeout() = WeltaxException(ErrorKind.Timeout, "시간이 너무 오래 걸려 중단했어요. 다시 시도해 주세요.")
    fun storage(message: String, cause: Throwable? = null) = WeltaxException(ErrorKind.Storage, message, cause)
    fun engine(message: String, cause: Throwable? = null) = WeltaxException(ErrorKind.Engine, message, cause)
}
