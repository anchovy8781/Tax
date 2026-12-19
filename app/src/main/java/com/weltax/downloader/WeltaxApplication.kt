package com.weltax.downloader

import android.app.Application
import com.weltax.downloader.engine.Engine
import com.weltax.downloader.service.Notifications
import com.weltax.downloader.state.DownloadCenter

class WeltaxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DownloadCenter.init(this)
        Notifications.ensureChannels(this)
        // 엔진(Python/yt-dlp/ffmpeg) 준비는 오래 걸릴 수 있어 백그라운드에서 시작한다.
        Engine.start(this)
    }
}
