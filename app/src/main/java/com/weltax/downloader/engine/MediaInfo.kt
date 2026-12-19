package com.weltax.downloader.engine

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class Kind { Audio, Video, Subtitles, Archive }

enum class OutputFormat(val ext: String, val mime: String, val label: String, val kind: Kind) {
    MP3("mp3", "audio/mpeg", "MP3", Kind.Audio),
    M4A("m4a", "audio/mp4", "M4A", Kind.Audio),
    OPUS("opus", "audio/ogg", "OPUS", Kind.Audio),
    WAV("wav", "audio/x-wav", "WAV", Kind.Audio),
    FLAC("flac", "audio/flac", "FLAC", Kind.Audio),
    MP4("mp4", "video/mp4", "MP4", Kind.Video),
    WEBM("webm", "video/webm", "WEBM", Kind.Video),
    MKV("mkv", "video/x-matroska", "MKV", Kind.Video),
    SRT("srt", "application/x-subrip", "SRT", Kind.Subtitles),

    /** 대기열 결과를 묶은 파일. 사용자가 고르는 형식이 아니라 [MediaInfo.availableFormats] 에는 없다. */
    ZIP("zip", "application/zip", "ZIP", Kind.Archive),
    ;

    /** 품질(kbps 또는 해상도)을 고를 수 있는가. 나머지는 원본 그대로이거나 무손실이라 값이 없다(0). */
    val hasQuality: Boolean get() = this == MP3 || kind == Kind.Video
}

/** 선택 가능한 값. 서버 판과 같은 집합이다. */
val MP3_BITRATES: List<Int> = listOf(64, 96, 128, 192, 256, 320)
val MP4_TIERS: List<Int> = listOf(1080, 720, 480, 360, 240)

const val DEFAULT_MP3_BITRATE = 192
const val COMPACT_MP3_BITRATE = 96
const val COMPACT_VIDEO_TIER = 360
const val MAX_DURATION_SECONDS = 4 * 3600L

data class MediaInfo(
    val videoId: String,
    val title: String,
    val uploader: String?,
    val durationSeconds: Long?,
    val thumbnailUrl: String,
    /** 영상 포맷 중 가장 높은 해상도(짧은 변 기준). 영상 스트림이 없으면 null. */
    val maxResolution: Int?,
    /** 한국어 또는 영어 자막(직접 올린 것 또는 자동 생성)이 있는가. */
    val hasSubtitles: Boolean = false,
) {
    /**
     * 고를 수 있는 영상 화질. 폰에서 호환이 좋은 해상도로 1080p 까지만 다룬다.
     * 원본보다 한참 높은 값은 보여주지 않는다. 영상 스트림이 없으면 빈 목록(영상 불가).
     */
    fun videoTiers(): List<Int> {
        val max = maxResolution ?: return emptyList()
        val tiers = MP4_TIERS.filter { it <= max * 1.1 }
        return tiers.ifEmpty { listOf(MP4_TIERS.last()) }
    }

    val canVideo: Boolean get() = videoTiers().isNotEmpty()

    /** 이 영상에서 실제로 고를 수 있는 형식. */
    fun availableFormats(): List<OutputFormat> = OutputFormat.entries.filter {
        when (it.kind) {
            Kind.Audio -> true
            Kind.Video -> canVideo
            Kind.Subtitles -> hasSubtitles
            Kind.Archive -> false
        }
    }

    fun qualityOptions(format: OutputFormat): List<Int> = when {
        format == OutputFormat.MP3 -> MP3_BITRATES
        format.kind == Kind.Video -> videoTiers()
        else -> emptyList()
    }

    fun defaultQuality(format: OutputFormat): Int = when {
        format == OutputFormat.MP3 -> DEFAULT_MP3_BITRATE
        format.kind == Kind.Video -> videoTiers().firstOrNull() ?: MP4_TIERS.last()
        else -> 0
    }

    /** "용량 줄이기" 를 켰을 때의 값. 품질을 고를 수 없는 형식은 그대로 0. */
    fun compactQuality(format: OutputFormat): Int = when {
        format == OutputFormat.MP3 -> COMPACT_MP3_BITRATE
        format.kind == Kind.Video -> {
            val tiers = videoTiers()
            if (COMPACT_VIDEO_TIER in tiers) COMPACT_VIDEO_TIER else tiers.lastOrNull() ?: MP4_TIERS.last()
        }

        else -> 0
    }
}

/** 옵션 값 검증. 허용 목록에 없는 값은 yt-dlp 인자에 절대 들어가지 않는다. */
fun validateQuality(format: OutputFormat, quality: Int) {
    val ok = when {
        format == OutputFormat.MP3 -> quality in MP3_BITRATES
        format.kind == Kind.Video -> quality in MP4_TIERS
        else -> quality == 0
    }
    require(ok) { "허용되지 않는 품질 값: $quality (${format.label})" }
}

object MediaInfoParser {
    /** `yt-dlp --dump-single-json` 의 출력을 읽는다. 문제가 있으면 [WeltaxException]. */
    fun parse(json: String, parsed: ParsedUrl): MediaInfo {
        val root = try {
            JSONObject(json.trim())
        } catch (e: JSONException) {
            throw WeltaxException(ErrorKind.Unavailable, "영상 정보를 읽지 못했어요. 잠시 뒤에 다시 시도해 주세요.", e)
        }

        val id = str(root, "id")
        if (id.isNullOrEmpty()) {
            throw WeltaxException(ErrorKind.Unavailable, "영상을 불러올 수 없어요. 삭제되었거나 비공개일 수 있어요.")
        }

        val liveStatus = str(root, "live_status")
        if (root.optBoolean("is_live", false) || liveStatus in setOf("is_live", "is_upcoming", "post_live")) {
            throw WeltaxException(ErrorKind.Live, "라이브 방송과 프리미어 예정 영상은 받을 수 없어요.")
        }

        val duration = number(root, "duration")?.toLong()
        if (duration != null && duration > MAX_DURATION_SECONDS) {
            throw WeltaxException(
                ErrorKind.TooLong,
                "영상이 너무 길어요. 최대 ${MAX_DURATION_SECONDS / 3600}시간까지 받을 수 있어요.",
            )
        }

        val title = Filenames.stripUnsafe(str(root, "title")).trim().take(300).ifEmpty { "제목 없음" }
        val uploader = Filenames.stripUnsafe(str(root, "uploader") ?: str(root, "channel"))
            .trim().take(120).ifEmpty { null }

        return MediaInfo(
            videoId = parsed.videoId,
            title = title,
            uploader = uploader,
            durationSeconds = duration,
            thumbnailUrl = parsed.thumbnail,
            maxResolution = maxResolution(root.optJSONArray("formats")),
            hasSubtitles = hasSubtitles(root),
        )
    }

    private val SUB_LANGS = listOf("ko", "en")

    /** 직접 올린 자막 또는 자동 자막에 한국어·영어(변형 포함)가 있는가. 번역 자막 수십 개는 세지 않는다. */
    private fun hasSubtitles(root: JSONObject): Boolean =
        listOf("subtitles", "automatic_captions").any { key ->
            val obj = root.optJSONObject(key) ?: return@any false
            obj.keys().asSequence().any { lang ->
                SUB_LANGS.any { lang == it || lang.startsWith("$it-") } &&
                    (obj.optJSONArray(lang)?.length() ?: 0) > 0
            }
        }

    private fun maxResolution(formats: JSONArray?): Int? {
        if (formats == null) return null
        var best = 0
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val vcodec = str(f, "vcodec")
            if (vcodec == null || vcodec == "none") continue
            val dims = listOfNotNull(number(f, "height")?.toInt(), number(f, "width")?.toInt()).filter { it > 0 }
            if (dims.isNotEmpty()) best = maxOf(best, dims.min())
        }
        return best.takeIf { it > 0 }
    }

    /** org.json 의 optString 은 JSON null 을 문자열 "null" 로 돌려주므로 직접 타입을 확인한다. */
    private fun str(obj: JSONObject, key: String): String? = (obj.opt(key) as? String)

    private fun number(obj: JSONObject, key: String): Double? = (obj.opt(key) as? Number)?.toDouble()
}
