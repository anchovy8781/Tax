package com.weltax.downloader.engine

/** yt-dlp 명령행 옵션 하나. value 가 null 이면 값 없는 플래그다. */
data class Arg(val flag: String, val value: String? = null)

data class DownloadSpec(
    val parsed: ParsedUrl,
    val format: OutputFormat,
    /** MP3 면 kbps, MP4 면 최대 세로(짧은 변) 해상도. */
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
        val args = ArrayList<Arg>()
        args += common()
        args += jsRuntime(jsRuntimePath)
        args += listOf(
            Arg("--newline"),
            Arg("--progress"),
            Arg("--no-mtime"),
            Arg("--concurrent-fragments", "4"),
            Arg("--embed-metadata"),
            Arg("-o", "$outputDir/$OUTPUT_TEMPLATE_NAME"),
        )
        when (spec.format) {
            OutputFormat.MP3 -> args += listOf(
                Arg("-f", "ba/b"),
                Arg("-x"),
                Arg("--audio-format", "mp3"),
                Arg("--audio-quality", "${spec.quality}K"),
            )

            OutputFormat.MP4 -> args += listOf(
                // 해상도 상한 안에서 H.264+AAC 를 우선해 폰/TV 어디서나 재생되게 한다.
                Arg("-f", "bv*+ba/b"),
                Arg("-S", "res:${spec.quality},vcodec:h264,acodec:m4a"),
                Arg("--merge-output-format", "mp4"),
                Arg("--remux-video", "mp4"),
            )
        }
        return args
    }
}
