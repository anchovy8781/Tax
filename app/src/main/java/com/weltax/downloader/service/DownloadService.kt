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
import com.weltax.downloader.state.ItemState
import com.weltax.downloader.state.QueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 변환을 포그라운드 서비스에서 실행해 앱이 백그라운드로 가거나 화면이 꺼져도 이어지게 한다.
 * 실제 작업은 [DownloadCenter.runQueue] 이 하고, 이 서비스는 알림과 수명만 맡는다.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            DownloadCenter.cancelAll()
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
                var last: Triple<String, Int, Boolean>? = null
                DownloadCenter.queue.collect { items ->
                    val running = items.firstOrNull { it.state == ItemState.Running } ?: return@collect
                    val key = Triple(running.id + items.count { it.state == ItemState.Queued }, running.progress.percent, running.cancelling)
                    if (key != last) {
                        last = key
                        showProgress(items, running)
                    }
                }
            }
            try {
                // 실행 중에 담긴 항목이 마지막 확인과 서비스 종료 사이에 끼어도 놓치지 않도록 다시 확인한다.
                do {
                    withContext(Dispatchers.Default) { DownloadCenter.runQueue() }
                } while (DownloadCenter.hasQueued())
            } finally {
                watcher.cancel()
            }
            finish()
        }
        return START_NOT_STICKY
    }

    private fun showProgress(items: List<QueueItem>, running: QueueItem) {
        val p = running.progress
        val total = items.count { it.state != ItemState.Canceled }
        val position = items.count { it.state == ItemState.Done || it.state == ItemState.Failed } + 1
        val prefix = if (total > 1) "$position/$total · " else ""
        val text = prefix + when {
            running.cancelling -> "취소하는 중"
            p.phase == Phase.Converting -> "변환하는 중"
            p.phase == Phase.Saving -> "저장하는 중"
            p.phase == Phase.Preparing -> "준비하는 중"
            else -> "내려받는 중 ${p.percent}%"
        }
        val indeterminate = p.phase == Phase.Preparing || p.phase == Phase.Converting
        val notification = Notifications.progress(
            this, running.info.title, text, p.percent, indeterminate, cancelable = !running.cancelling,
        )
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_PROGRESS, notification)
    }

    private fun finish() {
        val nm = getSystemService(NotificationManager::class.java)
        val items = DownloadCenter.queue.value
        val done = items.filter { it.state == ItemState.Done }
        val failed = items.count { it.state == ItemState.Failed }
        if (done.isNotEmpty() || failed > 0) {
            val only = done.singleOrNull()?.saved?.singleOrNull()
            val notification = when {
                failed == 0 && only != null -> Notifications.result(this, "저장했어요", only.displayName, only)
                failed == 0 -> Notifications.result(this, "저장했어요", "${done.size}개를 저장했어요", null)
                done.isEmpty() -> Notifications.result(this, "저장하지 못했어요", "앱에서 이유를 확인해 주세요", null)
                else -> Notifications.result(this, "일부만 저장했어요", "${done.size}개 저장, ${failed}개 실패", null)
            }
            nm.notify(Notifications.ID_RESULT, notification)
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
