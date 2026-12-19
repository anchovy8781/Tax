package com.weltax.downloader.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.weltax.downloader.engine.Phase
import com.weltax.downloader.state.DownloadCenter
import com.weltax.downloader.state.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 변환을 포그라운드 서비스에서 실행해 앱이 백그라운드로 가거나 화면이 꺼져도 이어지게 한다.
 * 실제 작업은 [DownloadCenter.runPending] 이 하고, 이 서비스는 알림과 수명만 맡는다.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            DownloadCenter.cancelDownload()
            if (job?.isActive != true) stopSelf(startId)
            return START_NOT_STICKY
        }

        Notifications.ensureChannels(this)
        startForeground(
            Notifications.ID_PROGRESS,
            Notifications.progress(this, "Weltax", "준비하는 중", 0, indeterminate = true, cancelable = true),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        if (job?.isActive == true) return START_NOT_STICKY

        job = scope.launch {
            val watcher = launch {
                var lastPercent = -1
                var lastPhase: Phase? = null
                var lastCancelling = false
                DownloadCenter.screen.collect { screen ->
                    if (screen !is Screen.Working) return@collect
                    val p = screen.progress
                    if (p.percent != lastPercent || p.phase != lastPhase || screen.cancelling != lastCancelling) {
                        lastPercent = p.percent
                        lastPhase = p.phase
                        lastCancelling = screen.cancelling
                        showProgress(screen)
                    }
                }
            }
            try {
                withContext(Dispatchers.Default) { DownloadCenter.runPending() }
            } finally {
                watcher.cancel()
            }
            finish()
        }
        return START_NOT_STICKY
    }

    private fun showProgress(screen: Screen.Working) {
        val p = screen.progress
        val text = when {
            screen.cancelling -> "취소하는 중"
            p.phase == Phase.Converting -> "변환하는 중"
            p.phase == Phase.Saving -> "저장하는 중"
            p.phase == Phase.Preparing -> "준비하는 중"
            else -> "내려받는 중 ${p.percent}%"
        }
        val indeterminate = p.phase == Phase.Preparing || p.phase == Phase.Converting
        val notification = Notifications.progress(
            this, screen.info.title, text, p.percent, indeterminate, cancelable = !screen.cancelling,
        )
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_PROGRESS, notification)
    }

    private fun finish() {
        val nm = getSystemService(NotificationManager::class.java)
        when (val screen = DownloadCenter.screen.value) {
            is Screen.Done -> nm.notify(
                Notifications.ID_RESULT,
                Notifications.result(this, "저장했어요", screen.saved.displayName, screen.saved),
            )

            is Screen.Failed -> nm.notify(
                Notifications.ID_RESULT,
                Notifications.result(this, "저장하지 못했어요", screen.error.message, null),
            )

            else -> Unit
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CANCEL = "com.weltax.downloader.action.CANCEL"
        private const val TAG = "WeltaxService"

        /** 서비스를 시작한다. 시스템이 거부하면 false 를 돌려주고, 호출한 쪽이 대체 경로로 실행한다. */
        fun start(ctx: Context): Boolean =
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
                true
            } catch (t: Throwable) {
                Log.w(TAG, "포그라운드 서비스를 시작하지 못함", t)
                false
            }
    }
}
