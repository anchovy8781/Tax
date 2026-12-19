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
import com.weltax.downloader.engine.Kind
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

/** 링크를 확인하는 단계의 화면. 변환은 [QueueItem] 으로 따로 흐른다. */
sealed interface Screen {
    data object Idle : Screen
    data class Fetching(val videoId: String) : Screen
    data class Ready(val info: MediaInfo) : Screen
    data class Failed(val error: WeltaxException, val parsed: ParsedUrl) : Screen
    data object Updating : Screen
}

enum class ItemState { Queued, Running, Done, Failed, Canceled }

/** 대기열의 한 줄. 같은 영상도 형식을 달리해 여러 번 담을 수 있다. */
data class QueueItem(
    val id: String,
    val info: MediaInfo,
    val format: OutputFormat,
    /** MP3 면 kbps, 영상이면 해상도, 그 밖에는 0. */
    val quality: Int,
    val state: ItemState = ItemState.Queued,
    val progress: Progress = Progress(0, Phase.Preparing),
    val saved: List<SavedFile> = emptyList(),
    val error: WeltaxException? = null,
    val cancelling: Boolean = false,
)

/**
 * 앱 전체에서 하나뿐인 작업 상태. 화면(Compose)과 포그라운드 서비스가 같은 상태를 본다.
 * 대기열은 한 번에 하나씩 차례로 처리한다(휴대폰에서 동시 변환은 느려지고 발열만 커진다).
 */
object DownloadCenter {
    private const val TAG = "WeltaxCenter"
    private const val MAX_QUEUE = 50

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val initialized = AtomicBoolean(false)
    private val workerRunning = AtomicBoolean(false)
    private lateinit var app: Application

    private val _screen = MutableStateFlow<Screen>(Screen.Idle)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _inputError = MutableStateFlow<String?>(null)
    val inputError: StateFlow<String?> = _inputError.asStateFlow()

    private val _history = MutableStateFlow<List<SavedFile>>(emptyList())
    val history: StateFlow<List<SavedFile>> = _history.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueItem>>(emptyList())
    val queue: StateFlow<List<QueueItem>> = _queue.asStateFlow()

    private val _zipping = MutableStateFlow(false)
    val zipping: StateFlow<Boolean> = _zipping.asStateFlow()

    private val _zipResult = MutableStateFlow<SavedFile?>(null)
    val zipResult: StateFlow<SavedFile?> = _zipResult.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** 대기열 쪽에서 사용자에게 알릴 한 줄(ZIP 실패 등). */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var fetchJob: Job? = null

    @Volatile
    private var fetchProcessId: String? = null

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
        if (current is Screen.Fetching || current is Screen.Updating) return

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
                _screen.value = if (e.kind == ErrorKind.Canceled) Screen.Idle else Screen.Failed(e, parsed)
            } catch (t: Throwable) {
                Log.e(TAG, "영상 정보 처리 실패", t)
                _screen.value = Screen.Failed(unknownError(t), parsed)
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

    fun retry() {
        val failed = _screen.value as? Screen.Failed ?: return
        runFetch(failed.parsed)
    }

    /** yt-dlp 를 최신으로 올린 뒤 링크 확인을 다시 한다. */
    fun updateThenRetry() {
        val failed = _screen.value as? Screen.Failed ?: return
        _screen.value = Screen.Updating
        scope.launch {
            Engine.updateYtdlp(app)
            runFetch(failed.parsed)
        }
    }

    fun reset() {
        if (_screen.value is Screen.Updating) return
        _inputError.value = null
        _screen.value = Screen.Idle
    }

    fun clearInputError() {
        _inputError.value = null
    }

    // ------------------------------------------------------------------ 대기열

    /** 대기열에 담고 처리를 시작한다. 담을 수 없으면 false(가득 참). */
    fun enqueue(info: MediaInfo, format: OutputFormat, quality: Int): Boolean {
        if (format.kind == Kind.Archive) return false
        if (_queue.value.size >= MAX_QUEUE) {
            _notice.value = "대기열이 가득 찼어요. 끝난 항목을 지운 뒤 담아 주세요."
            return false
        }
        val item = QueueItem(Jobs.newId(), info, format, quality)
        _queue.update { it + item }
        _zipResult.value = null
        _notice.value = null
        _screen.value = Screen.Idle
        _inputError.value = null
        startWorker()
        return true
    }

    fun hasQueued(): Boolean = _queue.value.any { it.state == ItemState.Queued }

    private fun startWorker() {
        if (workerRunning.get()) return
        // 앱이 백그라운드로 가도 이어지도록 포그라운드 서비스에서 실행한다. 시작하지 못하면 앱 프로세스에서 직접 실행한다.
        if (!DownloadService.start(app)) scope.launch { runQueue() }
    }

    /** 서비스(또는 대체 경로)가 호출한다. 대기 중인 항목이 없어질 때까지 차례로 처리한다. */
    suspend fun runQueue() {
        if (!workerRunning.compareAndSet(false, true)) return
        try {
            while (true) {
                val next = _queue.value.firstOrNull { it.state == ItemState.Queued } ?: break
                runItem(next)
            }
        } finally {
            workerRunning.set(false)
        }
    }

    private fun updateItem(id: String, change: (QueueItem) -> QueueItem) {
        _queue.update { list -> list.map { if (it.id == id) change(it) else it } }
    }

    private suspend fun runItem(item: QueueItem) {
        val id = item.id
        updateItem(id) { it.copy(state = ItemState.Running, progress = Progress(0, Phase.Preparing), error = null, cancelling = false) }
        val jobDir = Jobs.dir(app, id)
        var wakeLock: PowerManager.WakeLock? = null
        try {
            wakeLock = acquireWakeLock()
            Engine.awaitReady()
            Jobs.requireFreeSpace(app)
            jobDir.mkdirs()

            val spec = DownloadSpec(ParsedUrl(item.info.videoId), item.format, item.quality)
            val files = Engine.download(app, spec, id, jobDir) { progress -> publish(id, progress) }
            if (isCancelling(id)) throw YtdlpErrors.canceled()

            publish(id, Progress(95, Phase.Saving))
            val saved = withContext(Dispatchers.IO) {
                files.map { file ->
                    val name = if (item.format.kind == Kind.Subtitles) {
                        // 파일 이름은 <id>.<언어>.srt 이므로 언어 부분을 제목 뒤에 붙인다.
                        val lang = file.nameWithoutExtension.substringAfter('.', "")
                        Filenames.build(if (lang.isEmpty()) item.info.title else "${item.info.title} ($lang)", item.format.ext)
                    } else {
                        Filenames.build(item.info.title, item.format.ext)
                    }
                    MediaStoreSaver.save(app, file, name, item.format)
                }
            }
            var history = _history.value
            for (file in saved) history = HistoryStore.add(app, file)
            _history.value = history
            updateItem(id) { it.copy(state = ItemState.Done, progress = Progress(100, Phase.Saving), saved = saved) }
        } catch (e: CancellationException) {
            updateItem(id) { it.copy(state = ItemState.Canceled, cancelling = false) }
            throw e
        } catch (e: WeltaxException) {
            if (e.kind == ErrorKind.Canceled) {
                updateItem(id) { it.copy(state = ItemState.Canceled, cancelling = false) }
            } else {
                updateItem(id) { it.copy(state = ItemState.Failed, error = e, cancelling = false) }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "작업 실패", t)
            updateItem(id) { it.copy(state = ItemState.Failed, error = unknownError(t), cancelling = false) }
        } finally {
            wakeLock?.let { if (it.isHeld) it.release() }
            withContext(NonCancellable) { Jobs.remove(jobDir) }
        }
    }

    private fun isCancelling(id: String) = _queue.value.firstOrNull { it.id == id }?.cancelling == true

    private fun publish(id: String, progress: Progress) {
        updateItem(id) { if (it.state == ItemState.Running) it.copy(progress = progress) else it }
    }

    /** 대기 중이면 바로 빼고, 실행 중이면 yt-dlp 프로세스를 멈춘다. */
    fun cancelItem(id: String) {
        val item = _queue.value.firstOrNull { it.id == id } ?: return
        when (item.state) {
            ItemState.Queued -> updateItem(id) { it.copy(state = ItemState.Canceled) }
            ItemState.Running -> {
                updateItem(id) { it.copy(cancelling = true) }
                Engine.cancel(id)
            }

            else -> Unit
        }
    }

    fun cancelAll() {
        _queue.value.filter { it.state == ItemState.Queued || it.state == ItemState.Running }.forEach { cancelItem(it.id) }
    }

    /** 실패하거나 취소한 항목을 다시 대기열 맨 뒤에서 처리한다. */
    fun retryItem(id: String, updateFirst: Boolean = false) {
        val item = _queue.value.firstOrNull { it.id == id } ?: return
        if (item.state != ItemState.Failed && item.state != ItemState.Canceled) return
        // 대기 중으로 바꾸는 즉시 다른 항목이 먼저 돌지 않도록, 업데이트가 필요하면 그동안 실행 중으로 표시한다.
        if (!updateFirst) {
            updateItem(id) { it.copy(state = ItemState.Queued, error = null, progress = Progress(0, Phase.Preparing)) }
            startWorker()
            return
        }
        updateItem(id) { it.copy(state = ItemState.Running, error = null, progress = Progress(0, Phase.Preparing)) }
        scope.launch {
            Engine.updateYtdlp(app)
            updateItem(id) { it.copy(state = ItemState.Queued) }
            startWorker()
        }
    }

    fun removeItem(id: String) {
        _queue.update { list -> list.filterNot { it.id == id && it.state != ItemState.Running } }
    }

    fun clearFinished() {
        _queue.update { list -> list.filter { it.state == ItemState.Queued || it.state == ItemState.Running } }
        _zipResult.value = null
        _notice.value = null
    }

    // ------------------------------------------------------------------ ZIP

    /** 이번 대기열에서 끝난 파일(ZIP 제외). */
    fun zippableFiles(): List<SavedFile> =
        _queue.value.filter { it.state == ItemState.Done }.flatMap { it.saved }.filter { it.format.kind != Kind.Archive }

    fun zipDone() {
        if (_zipping.value) return
        val files = zippableFiles()
        if (files.size < 2) return
        _zipping.value = true
        _notice.value = null
        scope.launch {
            try {
                val zip = withContext(Dispatchers.IO) { MediaStoreSaver.zip(app, files) }
                _history.value = HistoryStore.add(app, zip)
                _zipResult.value = zip
            } catch (e: CancellationException) {
                throw e
            } catch (e: WeltaxException) {
                _notice.value = e.message
            } catch (t: Throwable) {
                Log.e(TAG, "ZIP 실패", t)
                _notice.value = "ZIP 파일을 만들지 못했어요."
            } finally {
                _zipping.value = false
            }
        }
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
