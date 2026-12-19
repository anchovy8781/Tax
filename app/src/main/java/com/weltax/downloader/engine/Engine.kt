package com.weltax.downloader.engine

import android.app.Application
import android.content.Context
import android.util.Log
import com.weltax.downloader.data.Prefs
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

sealed interface EngineState {
    data object Idle : EngineState
    data class Preparing(val message: String) : EngineState
    data class Ready(val ytdlpVersion: String?) : EngineState
    data class Failed(val message: String) : EngineState
}

sealed interface UpdateOutcome {
    data class Updated(val version: String?) : UpdateOutcome
    data class AlreadyLatest(val version: String?) : UpdateOutcome
    data class Failed(val message: String) : UpdateOutcome
}

/**
 * youtubedl-android(Python 3.11 + yt-dlp + ffmpeg + QuickJS) 를 감싸는 얇은 층.
 * 외부 프로세스는 항상 인자 목록으로만 실행하고(셸 없음), URL 은 [ParsedUrl.canonical] 만 쓴다.
 */
object Engine {
    private const val TAG = "WeltaxEngine"

    /** 마지막 yt-dlp 업데이트로부터 이 시간이 지나면 시작할 때 조용히 갱신한다. */
    private const val STALE_AFTER_MS = 12L * 60 * 60 * 1000
    private const val INFO_TIMEOUT_MS = 90_000L
    const val JOB_TIMEOUT_MS = 3L * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private val updateLock = Mutex()

    /** 사용자가 취소한 processId. 취소로 인한 예외와 진짜 오류를 구분하는 데 쓴다. */
    private val canceled: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun start(app: Application) {
        if (!started.compareAndSet(false, true)) return
        scope.launch { boot(app) }
    }

    fun retry(app: Application) {
        started.set(false)
        start(app)
    }

    private suspend fun boot(app: Application) {
        _state.value = EngineState.Preparing("엔진을 준비하는 중이에요. 처음 한 번만 오래 걸려요.")
        try {
            YoutubeDL.getInstance().init(app)
            FFmpeg.getInstance().init(app)
        } catch (t: Throwable) {
            Log.e(TAG, "엔진 초기화 실패", t)
            _state.value = EngineState.Failed("엔진을 시작하지 못했어요. 저장 공간을 확인하고 다시 시도해 주세요.")
            return
        }

        val prefs = Prefs(app)
        val last = prefs.lastYtdlpUpdateMillis
        val neverUpdated = last == 0L
        // 앱에 들어 있는 yt-dlp 는 빌드 시점 버전이라 YouTube 변경을 따라가지 못한다. 처음 한 번은 반드시 갱신한다.
        if (neverUpdated) {
            _state.value = EngineState.Preparing("최신 yt-dlp를 받는 중이에요.")
            updateYtdlp(app)
        }
        _state.value = EngineState.Ready(versionName(app))
        if (!neverUpdated && System.currentTimeMillis() - last > STALE_AFTER_MS) {
            updateYtdlp(app)
        }
    }

    suspend fun awaitReady() {
        val settled = state.first { it is EngineState.Ready || it is EngineState.Failed }
        if (settled is EngineState.Failed) throw YtdlpErrors.engine(settled.message)
    }

    fun versionName(app: Context): String? =
        try {
            YoutubeDL.getInstance().versionName(app)
        } catch (t: Throwable) {
            Log.w(TAG, "yt-dlp 버전을 읽지 못함", t)
            null
        }

    /** yt-dlp 를 최신 안정판으로 올린다. 실패해도 기존 버전으로 계속 쓸 수 있다. */
    suspend fun updateYtdlp(app: Application): UpdateOutcome = updateLock.withLock {
        withContext(Dispatchers.IO) {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(app)
                Prefs(app).lastYtdlpUpdateMillis = System.currentTimeMillis()
                val version = versionName(app)
                if (_state.value is EngineState.Ready) _state.value = EngineState.Ready(version)
                if (status?.toString() == "DONE") UpdateOutcome.Updated(version) else UpdateOutcome.AlreadyLatest(version)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "yt-dlp 업데이트 실패", t)
                UpdateOutcome.Failed("업데이트하지 못했어요. 인터넷 연결을 확인해 주세요.")
            }
        }
    }

    /** 영상 정보를 JSON 으로 받아 해석한다. 오래 걸리면 중단한다. */
    suspend fun fetchInfo(app: Application, parsed: ParsedUrl, processId: String): MediaInfo =
        withContext(Dispatchers.IO) {
            val request = YoutubeDLRequest(parsed.canonical)
            YtdlpOptions.info(parsed, jsRuntimePath(app)).forEach { it.applyTo(request) }

            val timedOut = AtomicBoolean(false)
            val watchdog = launch {
                delay(INFO_TIMEOUT_MS)
                timedOut.set(true)
                destroy(processId)
            }
            try {
                val response = YoutubeDL.getInstance().execute(request, processId)
                MediaInfoParser.parse(response.out, parsed)
            } catch (e: WeltaxException) {
                throw e
            } catch (e: CancellationException) {
                destroy(processId)
                throw e
            } catch (t: Throwable) {
                if (timedOut.get()) throw YtdlpErrors.timeout()
                if (canceled.contains(processId)) throw YtdlpErrors.canceled()
                Log.e(TAG, "영상 정보 실패: ${t.message}", t)
                throw YtdlpErrors.translate(t.message.orEmpty(), t)
            } finally {
                watchdog.cancel()
                canceled.remove(processId)
            }
        }

    /**
     * 내려받고 변환해서 [jobDir] 안의 결과 파일을 돌려준다. 진행 상황은 [onProgress] 로 알린다.
     * 취소는 [cancel] 로 한다.
     */
    suspend fun download(
        app: Application,
        spec: DownloadSpec,
        jobId: String,
        jobDir: File,
        onProgress: (Progress) -> Unit,
    ): List<File> = withContext(Dispatchers.IO) {
        val request = YoutubeDLRequest(spec.parsed.canonical)
        YtdlpOptions.download(spec, jobDir.absolutePath, jsRuntimePath(app)).forEach { it.applyTo(request) }

        val tracker = ProgressTracker(spec.format)
        val timedOut = AtomicBoolean(false)
        val watchdog = launch {
            delay(JOB_TIMEOUT_MS)
            timedOut.set(true)
            destroy(jobId)
        }
        try {
            YoutubeDL.getInstance().execute(request, jobId) { progress, etaSeconds, line ->
                onProgress(tracker.onUpdate(progress, etaSeconds, line))
            }
        } catch (e: CancellationException) {
            destroy(jobId)
            throw e
        } catch (t: Throwable) {
            if (timedOut.get()) throw YtdlpErrors.timeout()
            if (canceled.contains(jobId)) throw YtdlpErrors.canceled()
            Log.e(TAG, "다운로드 실패: ${t.message}", t)
            throw YtdlpErrors.translate(t.message.orEmpty(), t)
        } finally {
            watchdog.cancel()
            canceled.remove(jobId)
        }

        locateOutputs(jobDir, spec.format)
    }

    /** 실행 중인 작업(또는 정보 조회)을 중단한다. */
    fun cancel(processId: String) {
        canceled.add(processId)
        destroy(processId)
    }

    private fun destroy(processId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (t: Throwable) {
            Log.w(TAG, "프로세스 중단 실패", t)
        }
    }

    private fun Arg.applyTo(request: YoutubeDLRequest) {
        if (value == null) request.addOption(flag) else request.addOption(flag, value)
    }

    /**
     * 번들된 QuickJS 실행 파일을 찾는다. YouTube 의 서명/n 챌린지는 JS 런타임이 있어야 풀린다.
     * 라이브러리가 이미 지정해 주더라도 같은 경로를 한 번 더 주는 것은 무해하다.
     */
    private fun jsRuntimePath(app: Context): String? {
        val dir = File(app.applicationInfo.nativeLibraryDir)
        val candidate = dir.listFiles().orEmpty().firstOrNull {
            it.isFile && it.name.lowercase().startsWith("libqjs") && it.canExecute()
        }
        if (candidate == null) Log.i(TAG, "QuickJS 실행 파일을 찾지 못함: 라이브러리 기본 설정에 맡김")
        return candidate?.absolutePath
    }

    /** 자막은 언어별로 여러 파일일 수 있고, 나머지 형식은 가장 큰 파일 하나다. */
    private fun locateOutputs(dir: File, format: OutputFormat): List<File> {
        val root = dir.canonicalFile
        val matches = dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension.equals(format.ext, ignoreCase = true) && it.length() > 0L }
            // yt-dlp 가 작업 폴더 밖에 쓴 파일을 집어 들지 않도록 위치를 확인한다.
            .filter { it.canonicalFile.parentFile == root }
        if (format.kind == Kind.Subtitles) {
            if (matches.isEmpty()) {
                throw WeltaxException(ErrorKind.Unavailable, "이 영상에는 한국어·영어 자막이 없어요.")
            }
            return matches.sortedBy { it.name }
        }
        val file = matches.maxByOrNull { it.length() }
            ?: throw WeltaxException(ErrorKind.Unknown, "결과 파일을 찾지 못했어요. 다시 시도해 주세요.")
        return listOf(file)
    }
}
