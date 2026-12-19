package com.weltax.downloader.engine

enum class Phase { Preparing, Downloading, Converting, Saving }

data class Progress(
    /** 0..100. 전체 작업 기준이며 뒤로 가지 않는다. */
    val percent: Int,
    val phase: Phase,
    val etaSeconds: Long? = null,
)

/**
 * yt-dlp 가 내는 줄 단위 출력을 하나의 진행률로 합친다.
 *
 * - `[download] Destination:` 줄이 나올 때마다 새 스트림이 시작된 것이다. MP4 는 영상과 오디오를
 *   따로 받으므로 스트림 2개를 전제로 0~90% 를 나눠 쓴다. (단일 파일이면 중간에 멈춘 것처럼
 *   보이지 않도록 변환 단계로 넘어갈 때 90% 로 맞춘다.)
 * - `[Merger]`, `[ExtractAudio]` 같은 후처리 줄이 나오면 변환 단계다.
 * - 저장(복사) 단계는 호출하는 쪽이 별도로 표시한다.
 */
class ProgressTracker(private val format: OutputFormat) {
    private val expectedStreams = if (format == OutputFormat.MP4) 2 else 1
    private var streamIndex = 0
    private var converting = false
    private var lastPercent = 0

    fun onUpdate(progress: Float, etaSeconds: Long, line: String): Progress {
        val trimmed = line.trim()
        if (trimmed.startsWith("[download] Destination:")) {
            streamIndex += 1
        } else if (POSTPROCESS.containsMatchIn(trimmed)) {
            converting = true
        }

        if (converting) {
            lastPercent = maxOf(lastPercent, DOWNLOAD_SHARE)
            return Progress(lastPercent, Phase.Converting, null)
        }

        val within = if (progress in 0f..100f) progress else 0f
        val index = streamIndex.coerceIn(1, expectedStreams)
        val fraction = ((index - 1) + within / 100f) / expectedStreams
        // 부동소수점 오차로 63.0 이 62.99999 가 되어 내려가지 않도록 아주 작은 값을 더한다.
        val percent = (fraction * DOWNLOAD_SHARE + 0.001f).toInt().coerceIn(0, DOWNLOAD_SHARE)
        lastPercent = maxOf(lastPercent, percent)
        val phase = if (streamIndex == 0 && lastPercent == 0) Phase.Preparing else Phase.Downloading
        val eta = if (etaSeconds >= 0 && phase == Phase.Downloading) etaSeconds else null
        return Progress(lastPercent, phase, eta)
    }

    companion object {
        /** 다운로드가 차지하는 비율. 나머지는 변환·저장. */
        const val DOWNLOAD_SHARE = 90

        private val POSTPROCESS = Regex(
            """^\[(Merger|ExtractAudio|VideoRemuxer|VideoConvertor|Metadata|FixupM4a|FixupM3u8|""" +
                """FixupTimestamp|FixupStretched|FixupDuration|EmbedThumbnail)]""",
        )
    }
}
