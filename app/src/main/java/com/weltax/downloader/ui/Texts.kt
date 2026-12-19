package com.weltax.downloader.ui

import com.weltax.downloader.engine.Phase

/** 화면에 보이는 문구는 한곳에 모은다. 같은 동작은 화면 어디서나 같은 이름으로 부른다. */
object Texts {
    const val Tagline = "유튜브 링크를 붙여넣으면 MP3나 MP4로 저장해요."
    const val LinkLabel = "YouTube 링크"
    const val LinkHint = "https://youtu.be/…"
    const val Paste = "붙여넣기"
    const val PasteEmpty = "클립보드에 붙여넣을 내용이 없어요."
    const val Check = "링크 확인"
    const val Fetching = "영상 정보를 가져오는 중이에요"
    const val Cancel = "취소"
    const val Cancelling = "취소하는 중이에요"
    const val OtherLink = "다른 링크"
    const val NewLink = "새 링크"
    const val Format = "형식"
    const val Mp3Quality = "음질 (kbps)"
    const val Mp4Quality = "화질"
    const val FormatAudio = "소리"
    const val FormatVideo = "영상"
    const val FormatSubs = "자막"
    const val Compact = "용량 줄이기"
    const val CompactNote = "음질과 화질을 낮춰 파일을 작게 만들어요."
    const val AddToQueue = "대기열에 담기"
    const val Queue = "대기열"
    const val QueuedLabel = "대기 중"
    const val Canceled = "취소했어요"
    const val AddAgain = "다시 담기"
    const val ZipAll = "ZIP으로 묶기"
    const val Zipping = "ZIP 만드는 중이에요"
    const val ZipDone = "ZIP으로 묶었어요"
    const val ClearFinished = "끝난 항목 지우기"
    const val CancelAll = "모두 취소"
    const val Remove = "지우기"
    const val ZipHint = "저장한 파일을 ZIP 하나로 묶어 다운로드 폴더에 둬요. 원본은 그대로 남아요."

    fun formatNote(format: com.weltax.downloader.engine.OutputFormat): String = when (format) {
        com.weltax.downloader.engine.OutputFormat.MP3 -> "소리만 MP3로 변환해요."
        com.weltax.downloader.engine.OutputFormat.M4A -> "유튜브의 AAC 소리를 다시 인코딩하지 않고 담아요. 음질 손실이 없어요."
        com.weltax.downloader.engine.OutputFormat.OPUS -> "유튜브의 Opus 소리를 다시 인코딩하지 않고 담아요. 같은 음질에서 가장 작아요."
        com.weltax.downloader.engine.OutputFormat.WAV -> "압축하지 않은 소리예요. 파일이 아주 커요."
        com.weltax.downloader.engine.OutputFormat.FLAC -> "손실 없이 압축한 소리예요. WAV보다 작아요. 원본이 이미 압축된 소리라 음질이 좋아지지는 않아요."
        com.weltax.downloader.engine.OutputFormat.MP4 -> "H.264 영상과 AAC 소리로 저장해서 어떤 기기에서도 재생돼요."
        com.weltax.downloader.engine.OutputFormat.WEBM -> "VP9 영상과 Opus 소리로 저장해요. 일부 기기에서는 재생되지 않을 수 있어요."
        com.weltax.downloader.engine.OutputFormat.MKV -> "어떤 코덱이든 그대로 담아요. 최고 화질에 맞아요."
        com.weltax.downloader.engine.OutputFormat.SRT -> "한국어와 영어 자막을 SRT 파일로 저장해요. 영상은 받지 않아요."
        com.weltax.downloader.engine.OutputFormat.ZIP -> ""
    }

    fun qualityLabel(format: com.weltax.downloader.engine.OutputFormat, quality: Int): String = when {
        format == com.weltax.downloader.engine.OutputFormat.MP3 -> "MP3 ${quality}kbps"
        format.kind == com.weltax.downloader.engine.Kind.Video -> "${format.label} ${quality}p"
        else -> format.label
    }
    const val Open = "열기"
    const val Share = "공유"
    const val Retry = "다시 시도"
    const val UpdateAndRetry = "yt-dlp 업데이트 후 다시 시도"
    const val Updating = "yt-dlp를 업데이트하는 중이에요"
    const val UpdateAction = "업데이트"
    const val Saved = "저장했어요"
    const val RecentTitle = "최근에 저장한 파일"
    const val RemoveFromList = "목록에서 지우기"
    const val BackgroundHint = "다른 앱을 써도 계속돼요. 알림에서 진행 상황을 볼 수 있어요."
    const val LegalCheck = "내가 올렸거나 저작권자가 허락한 영상만 저장해요."
    const val LegalNotice =
        "저작권이 있는 콘텐츠를 권리자의 허락 없이 저장하거나 배포하면 법에 어긋날 수 있어요. " +
            "YouTube 이용약관도 허가 없는 다운로드를 금지해요. 개인적으로 쓰거나 권리가 있는 영상에만 사용해 주세요."
    const val FileGone = "파일이 지워졌어요. 목록에서 뺐어요."
    const val FailedAnalyze = "영상을 확인하지 못했어요"
    const val FailedDownload = "저장하지 못했어요"
    const val ReselectFormat = "형식 다시 고르기"
    const val UpToDate = "이미 최신 버전이에요."
    const val UpdateDone = "업데이트했어요."
    const val EngineLabel = "yt-dlp"
    const val NotificationHint = "알림을 허용하면 진행 상황을 알림에서도 볼 수 있어요."

    fun start(format: String) = "${format}로 저장"

    fun phase(phase: Phase) = when (phase) {
        Phase.Preparing -> "준비하는 중"
        Phase.Downloading -> "내려받는 중"
        Phase.Converting -> "변환하는 중"
        Phase.Saving -> "저장하는 중"
    }

    fun eta(seconds: Long?): String? {
        if (seconds == null || seconds < 0) return null
        return when {
            seconds < 5 -> "곧 끝나요"
            seconds < 60 -> "약 ${seconds}초 남음"
            seconds < 3600 -> "약 ${(seconds + 30) / 60}분 남음"
            else -> "약 ${seconds / 3600}시간 ${(seconds % 3600) / 60}분 남음"
        }
    }

    fun duration(seconds: Long?): String? {
        if (seconds == null || seconds <= 0) return null
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1fGB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1L shl 20 -> "%.1fMB".format(bytes / (1024.0 * 1024))
        bytes >= 1L shl 10 -> "%dKB".format(bytes / 1024)
        else -> "${bytes}B"
    }
}
