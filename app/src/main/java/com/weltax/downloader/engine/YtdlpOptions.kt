package com.weltax.downloader.engine

/** yt-dlp 명령행 옵션 하나. value 가 null 이면 값 없는 플래그다. */
data class Arg(val flag: String, val value: String? = null)

data class DownloadSpec(
    val parsed: ParsedUrl,
    val format: OutputFormat,
    /** MP3 면 kbps, 영상이면 최대 세로(짧은 변) 해상도. 그 밖의 형식은 0. */
    val quality: Int,
)

/**
 * 셸을 거치지 않고 인자 목록으로만 yt-dlp 를 부른다. 사용자 입력이 값에 들어가는 곳은
 * 허용 목록으로 검증된 숫자(quality)와 앱이 만든 경로뿐이다.
 */
object YtdlpOptions {
    const val OUTPUT_TEMPLATE_NAME = "%(id)s.%(ext)s"

    private fun common(): List<Arg> = listOf(
        Arg("--no-playlist"),
        Arg("--socket-timeout", "30"),
        Arg("--retries", "5"),
        Arg("--extractor-retries", "3"),
    )

    private fun jsRuntime(path: String?): List<Arg> =
        if (path == null) emptyList() else listOf(Arg("--js-runtimes", "quickjs:$path"))

    /** 영상 정보만 JSON 으로 받는다. */
    fun info(parsed: ParsedUrl, jsRuntimePath: String?): List<Arg> =
        common() + jsRuntime(jsRuntimePath) + listOf(
            Arg("--dump-single-json"),
            Arg("--skip-download"),
            Arg("--no-warnings"),
        )

    fun download(spec: DownloadSpec, outputDir: String, jsRuntimePath: String?): List<Arg> {
        validateQuality(spec.format, spec.quality)
        val out = Arg("-o", "$outputDir/$OUTPUT_TEMPLATE_NAME")
        val args = ArrayList<Arg>()
        args += common()
        args += jsRuntime(jsRuntimePath)

        if (spec.format.kind == Kind.Subtitles) {
            // 영상은 받지 않고 한국어·영어 자막만 SRT 로 받는다. 파일 이름은 <id>.<언어>.srt 가 된다.
            args += listOf(
                Arg("--no-mtime"),
                Arg("--skip-download"),
                Arg("--write-subs"),
                Arg("--write-auto-subs"),
                Arg("--sub-langs", "ko,en"),
                Arg("--sub-format", "srt/vtt/best"),
                Arg("--convert-subs", "srt"),
                out,
            )
            return args
        }

        args += listOf(
            Arg("--newline"),
            Arg("--progress"),
            Arg("--no-mtime"),
            Arg("--concurrent-fragments", "4"),
            Arg("--embed-metadata"),
            out,
        )
        when (spec.format) {
            OutputFormat.MP3 -> args += listOf(
                Arg("-f", "ba/b"),
                Arg("-x"),
                Arg("--audio-format", "mp3"),
                Arg("--audio-quality", "${spec.quality}K"),
            )

            // M4A/OPUS 는 YouTube 가 주는 AAC/Opus 를 우선 골라 다시 인코딩하지 않고 담는다(품질 손실 없음).
            OutputFormat.M4A -> args += listOf(
                Arg("-f", "ba[ext=m4a]/ba/b"),
                Arg("-x"),
                Arg("--audio-format", "m4a"),
            )

            OutputFormat.OPUS -> args += listOf(
                Arg("-f", "ba[acodec=opus]/ba/b"),
                Arg("-x"),
                Arg("--audio-format", "opus"),
            )

            OutputFormat.WAV -> args += listOf(Arg("-f", "ba/b"), Arg("-x"), Arg("--audio-format", "wav"))
            OutputFormat.FLAC -> args += listOf(Arg("-f", "ba/b"), Arg("-x"), Arg("--audio-format", "flac"))

            OutputFormat.MP4 -> args += listOf(
                // 해상도 상한 안에서 H.264+AAC 를 우선해 폰/TV 어디서나 재생되게 한다.
                Arg("-f", "bv*+ba/b"),
                Arg("-S", "res:${spec.quality},vcodec:h264,acodec:m4a"),
                Arg("--merge-output-format", "mp4"),
                Arg("--remux-video", "mp4"),
            )

            // WEBM 은 VP9+Opus 처럼 webm 에 그대로 담기는 조합만 고른다. 없으면 오류로 알린다(엉뚱한 코덱으로 합치지 않는다).
            OutputFormat.WEBM -> args += listOf(
                Arg("-f", "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]"),
                Arg("-S", "res:${spec.quality}"),
                Arg("--merge-output-format", "webm"),
            )

            OutputFormat.MKV -> args += listOf(
                Arg("-f", "bv*+ba/b"),
                Arg("-S", "res:${spec.quality}"),
                Arg("--merge-output-format", "mkv"),
                Arg("--remux-video", "mkv"),
            )

            OutputFormat.SRT, OutputFormat.ZIP -> throw IllegalArgumentException("이 형식은 영상 다운로드 대상이 아니에요: ${spec.format.label}")
        }
        return args
    }
}
