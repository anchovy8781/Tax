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
    const val Mp4Note = "H.264 영상과 AAC 소리로 저장해서 어떤 기기에서도 재생돼요. 1080p까지 받을 수 있어요."
    const val Mp3Note = "소리만 MP3로 변환해요."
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
