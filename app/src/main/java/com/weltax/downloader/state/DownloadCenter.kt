package com.weltax.downloader.state

import android.app.Application
import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.weltax.downloader.data.HistoryStore
import com.weltax.downloader.data.Jobs
import com.weltax.downloader.data.MediaStoreSaver
import com.weltax.downloader.data.SavedFile
import com.weltax.downloader.engine.DownloadSpec
import com.weltax.downloader.engine.Engine
import com.weltax.downloader.engine.ErrorKind
import com.weltax.downloader.engine.Filenames
import com.weltax.downloader.engine.InvalidUrlException
import com.weltax.downloader.engine.MediaInfo
import com.weltax.downloader.engine.OutputFormat
import com.weltax.downloader.engine.ParsedUrl
import com.weltax.downloader.engine.Phase
import com.weltax.downloader.engine.Progress
import com.weltax.downloader.engine.WeltaxException
import com.weltax.downloader.engine.YoutubeUrl
import com.weltax.downloader.engine.YtdlpErrors
import com.weltax.downloader.service.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** 실패한 단계를 다시 실행하기 위한 정보. */
sealed interface Retry {
    data class Analyze(val parsed: ParsedUrl) : Retry
    data class Download(val info: MediaInfo, val format: OutputFormat, val quality: Int) : Retry
}

sealed interface Screen {
    data object Idle : Screen
    data class Fetching(val videoId: String) : Screen
    data class Ready(val info: MediaInfo) : Screen
    data class Working(
        val info: MediaInfo,
        val format: OutputFormat,
        val quality: Int,
        val progress: Progress,
        val cancelling: Boolean = false,
    ) : Screen

    data class Done(val info: MediaInfo, val saved: SavedFile) : Screen
    data class Failed(val error: WeltaxException, val retry: Retry?, val info: MediaInfo?) : Screen
    data object Updating : Screen
}

/**
 * 앱 전체에서 하나뿐인 작업 상태. 화면(Compose)과 포그라운드 서비스가 같은 상태를 본다.
 * 한 번에 하나의 변환만 한다.
 */
object DownloadCenter {
    private const val TAG = "WeltaxCenter"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val initialized = AtomicBoolean(false)
    private lateinit var app: Application

    private val _screen = MutableStateFlow<Screen>(Screen.Idle)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _inputError = MutableStateFlow<String?>(null)
    val inputError: StateFlow<String?> = _inputError.asStateFlow()

    private val _history = MutableStateFlow<List<SavedFile>>(emptyList())
    val history: StateFlow<List<SavedFile>> = _history.asStateFlow()

    private var fetchJob: Job? = null

    @Volatile
    private var fetchProcessId: String? = null

    @Volatile
    private var activeJobId: String? = null

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var pending: PendingJob? = null

    private data class PendingJob(val jobId: String, val info: MediaInfo, val spec: DownloadSpec)

    fun init(application: Application) {
        if (!initialized.compareAndSet(false, true)) return
        app = application
        Jobs.cleanAll(app)
        _history.value = HistoryStore.load(app)
    }

    // ------------------------------------------------------------------ 링크 확인

    /** 붙여넣은 문장이나 공유로 받은 텍스트에서 링크를 찾아 영상 정보를 가져온다. */
    fun analyze(rawText: String) {
        val current = _screen.value
        if (current is Screen.Working || current is Screen.Fetching || current is Screen.Updating) return

        val candidate = YoutubeUrl.extractFromSharedText(rawText) ?: rawText
        val parsed = try {
            YoutubeUrl.parse(candidate)
        } catch (e: InvalidUrlException) {
            _inputError.value = e.message
            if (current !is Screen.Idle) _screen.value = Screen.Idle
            return
        }
        _inputError.value = null
        runFetch(parsed)
    }

    private fun runFetch(parsed: ParsedUrl) {
        val processId = "info-" + Jobs.newId()
        fetchProcessId = processId
        _screen.value = Screen.Fetching(parsed.videoId)
        fetchJob = scope.launch {
            try {
                Engine.awaitReady()
                val info = Engine.fetchInfo(app, parsed, processId)
                _screen.value = Screen.Ready(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WeltaxException) {
                _screen.value = if (e.kind == ErrorKind.Canceled) Screen.Idle else Screen.Failed(e, Retry.Analyze(parsed), null)
            } catch (t: Throwable) {
                Log.e(TAG, "영상 정보 처리 실패", t)
                _screen.value = Screen.Failed(unknownError(t), Retry.Analyze(parsed), null)
            } finally {
                fetchProcessId = null
            }
        }
    }

    fun cancelFetch() {
        fetchProcessId?.let { Engine.cancel(it) }
        fetchJob?.cancel()
        if (_screen.value is Screen.Fetching) _screen.value = Screen.Idle
    }

    // ------------------------------------------------------------------ 변환

    fun startDownload(info: MediaInfo, format: OutputFormat, quality: Int) {
        if (_screen.value is Screen.Working) return
        val spec = DownloadSpec(ParsedUrl(info.videoId), format, quality)
        pending = PendingJob(Jobs.newId(), info, spec)
        cancelRequested = false
        _screen.value = Screen.Working(info, format, quality, Progress(0, Phase.Preparing))

        // 앱이 백그라운드로 가도 이어지도록 포그라운드 서비스에서 실행한다. 시작하지 못하면 앱 프로세스에서 직접 실행한다.
        if (!DownloadService.start(app)) {
            scope.launch { runPending() }
        }
    }

    /** 서비스(또는 대체 경로)가 호출한다. 끝나면 [screen] 이 Done/Failed/Ready 로 바뀐다. */
    suspend fun runPending() {
        val job = pending ?: return
        pending = null
        activeJobId = job.jobId
        val jobDir = Jobs.dir(app, job.jobId)
        var wakeLock: PowerManager.WakeLock? = null
        try {
            wakeLock = acquireWakeLock()
            Engine.awaitReady()
            Jobs.requireFreeSpace(app)
            jobDir.mkdirs()

            val file = Engine.download(app, job.spec, job.jobId, jobDir) { progress -> publish(progress) }
            if (cancelRequested) throw YtdlpErrors.canceled()

            publish(Progress(95, Phase.Saving))
            val name = Filenames.build(job.info.title, job.spec.format.ext)
            val saved = withContext(Dispatchers.IO) { MediaStoreSaver.save(app, file, name, job.spec.format) }
            _history.value = HistoryStore.add(app, saved)
            _screen.value = Screen.Done(job.info, saved)
        } catch (e: CancellationException) {
            _screen.value = Screen.Ready(job.info)
            throw e
        } catch (e: WeltaxException) {
            _screen.value =
                if (e.kind == ErrorKind.Canceled) {
                    Screen.Ready(job.info)
                } else {
                    Screen.Failed(e, Retry.Download(job.info, job.spec.format, job.spec.quality), job.info)
                }
        } catch (t: Throwable) {
            Log.e(TAG, "작업 실패", t)
            _screen.value = Screen.Failed(
                unknownError(t),
                Retry.Download(job.info, job.spec.format, job.spec.quality),
                job.info,
            )
        } finally {
            activeJobId = null
            cancelRequested = false
            wakeLock?.let { if (it.isHeld) it.release() }
            withContext(NonCancellable) { Jobs.remove(jobDir) }
        }
    }

    private fun publish(progress: Progress) {
        _screen.update { current -> if (current is Screen.Working) current.copy(progress = progress) else current }
    }

    fun cancelDownload() {
        val id = activeJobId
        if (id == null) {
            // 서비스가 작업을 가져가기 전에 취소한 경우
            val waiting = pending
            if (waiting != null) {
                pending = null
                _screen.value = Screen.Ready(waiting.info)
            }
            return
        }
        cancelRequested = true
        _screen.update { current -> if (current is Screen.Working) current.copy(cancelling = true) else current }
        Engine.cancel(id)
    }

    // ------------------------------------------------------------------ 복구

    fun retry() {
        val failed = _screen.value as? Screen.Failed ?: return
        when (val r = failed.retry) {
            is Retry.Analyze -> runFetch(r.parsed)
            is Retry.Download -> startDownload(r.info, r.format, r.quality)
            null -> reset()
        }
    }

    /** yt-dlp 를 최신으로 올린 뒤 실패했던 단계를 다시 실행한다. */
    fun updateThenRetry() {
        val failed = _screen.value as? Screen.Failed ?: return
        val retry = failed.retry
        _screen.value = Screen.Updating
        scope.launch {
            Engine.updateYtdlp(app)
            when (retry) {
                is Retry.Analyze -> runFetch(retry.parsed)
                is Retry.Download -> startDownload(retry.info, retry.format, retry.quality)
                null -> _screen.value = Screen.Idle
            }
        }
    }

    fun reset() {
        if (_screen.value is Screen.Working || _screen.value is Screen.Updating) return
        _inputError.value = null
        _screen.value = Screen.Idle
    }

    fun clearInputError() {
        _inputError.value = null
    }

    fun backToReady() {
        val info = when (val s = _screen.value) {
            is Screen.Done -> s.info
            is Screen.Failed -> s.info
            else -> null
        }
        _screen.value = if (info != null) Screen.Ready(info) else Screen.Idle
    }

    // ------------------------------------------------------------------ 기록

    fun removeFromHistory(uri: String) {
        _history.value = HistoryStore.remove(app, uri)
    }

    private fun unknownError(t: Throwable) = WeltaxException(
        ErrorKind.Unknown,
        "처리하지 못했어요. yt-dlp를 업데이트한 뒤 다시 시도해 보세요.",
        t,
    )

    private fun acquireWakeLock(): PowerManager.WakeLock? =
        try {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Weltax:job").apply {
                setReferenceCounted(false)
                acquire(Engine.JOB_TIMEOUT_MS)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "WakeLock 을 잡지 못함", t)
            null
        }
}
