package com.weltax.downloader.ui

import android.Manifest
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weltax.downloader.data.Opener
import com.weltax.downloader.data.Prefs
import com.weltax.downloader.data.SavedFile
import com.weltax.downloader.engine.Engine
import com.weltax.downloader.engine.EngineState
import com.weltax.downloader.engine.MP3_BITRATES
import com.weltax.downloader.engine.MediaInfo
import com.weltax.downloader.engine.OutputFormat
import com.weltax.downloader.engine.Phase
import com.weltax.downloader.engine.Progress
import com.weltax.downloader.engine.UpdateOutcome
import com.weltax.downloader.engine.WeltaxException
import com.weltax.downloader.engine.YoutubeUrl
import com.weltax.downloader.state.DownloadCenter
import com.weltax.downloader.state.Retry
import com.weltax.downloader.state.Screen
import kotlinx.coroutines.launch

@Composable
fun WeltaxApp(sharedText: String?, onSharedConsumed: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val prefs = remember { Prefs(context) }

    val screen by DownloadCenter.screen.collectAsStateWithLifecycle()
    val inputError by DownloadCenter.inputError.collectAsStateWithLifecycle()
    val history by DownloadCenter.history.collectAsStateWithLifecycle()
    val engine by Engine.state.collectAsStateWithLifecycle()

    var input by rememberSaveable { mutableStateOf("") }

    // 다른 앱에서 "공유 > Weltax" 로 받은 링크는 바로 확인한다.
    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            input = YoutubeUrl.extractFromSharedText(sharedText) ?: sharedText.trim()
            DownloadCenter.analyze(sharedText)
            onSharedConsumed()
        }
    }

    // Android 13+ 에서는 첫 변환 전에 알림 권한을 한 번 묻는다. 거절해도 변환은 그대로 진행된다.
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val action = afterPermission
        afterPermission = null
        action?.invoke()
    }
    val startWithPermission: (() -> Unit) -> Unit = { action ->
        val needsAsk = Build.VERSION.SDK_INT >= 33 &&
            !prefs.notificationPermissionAsked &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsAsk) {
            prefs.notificationPermissionAsked = true
            afterPermission = action
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Wx.Ultramarine),
    ) {
        when (val s = screen) {
            is Screen.Idle -> IdleScreen(
                input = input,
                onInput = {
                    input = it
                    DownloadCenter.clearInputError()
                },
                inputError = inputError,
                history = history,
                engine = engine,
                app = app,
                onCheck = { DownloadCenter.analyze(input) },
            )

            is Screen.Fetching -> {
                BackHandler { DownloadCenter.cancelFetch() }
                FetchingScreen(s.videoId, engine)
            }

            is Screen.Ready -> {
                BackHandler {
                    input = ""
                    DownloadCenter.reset()
                }
                ReadyScreen(
                    info = s.info,
                    prefs = prefs,
                    onStart = { format, quality ->
                        startWithPermission { DownloadCenter.startDownload(s.info, format, quality) }
                    },
                    onOther = {
                        input = ""
                        DownloadCenter.reset()
                    },
                )
            }

            is Screen.Working -> WorkingScreen(s)

            is Screen.Done -> {
                BackHandler {
                    input = ""
                    DownloadCenter.reset()
                }
                DoneScreen(
                    saved = s.saved,
                    onNew = {
                        input = ""
                        DownloadCenter.reset()
                    },
                )
            }

            is Screen.Failed -> {
                BackHandler {
                    input = ""
                    DownloadCenter.reset()
                }
                FailedScreen(
                    failed = s,
                    onOther = {
                        input = ""
                        DownloadCenter.reset()
                    },
                )
            }

            is Screen.Updating -> UpdatingScreen()
        }
    }
}

/** 모든 화면의 공통 틀. 안전 영역을 비우고, 넓은 화면에서는 읽기 좋은 폭으로 가운데에 모은다. */
@Composable
private fun Frame(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            content = content,
        )
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Txt(text, WxType.Headline, modifier.semantics { heading() })
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Wx.Hairline),
    )
}

// ---------------------------------------------------------------------- 처음 화면

@Composable
private fun IdleScreen(
    input: String,
    onInput: (String) -> Unit,
    inputError: String?,
    history: List<SavedFile>,
    engine: EngineState,
    app: Application,
    onCheck: () -> Unit,
) {
    val context = LocalContext.current
    Frame {
        Wordmark(Modifier.padding(top = 24.dp))
        Spacer(Modifier.height(12.dp))
        Txt(Texts.Tagline, WxType.Body, Modifier.widthIn(max = 320.dp))
        Spacer(Modifier.height(40.dp))

        LinkField(
            value = input,
            onValueChange = onInput,
            onGo = { if (input.isNotBlank()) onCheck() },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextAction(
                Texts.Paste,
                onClick = {
                    val clip = readClipboard(context)
                    if (clip == null) {
                        Toast.makeText(context, Texts.PasteEmpty, Toast.LENGTH_SHORT).show()
                    } else {
                        onInput(YoutubeUrl.extractFromSharedText(clip) ?: clip)
                    }
                },
            )
        }
        if (inputError != null) {
            Txt(
                inputError,
                WxType.Label.copy(color = Wx.Error),
                Modifier
                    .padding(bottom = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(Texts.Check, onClick = onCheck, enabled = input.isNotBlank())

        EngineBanner(engine, app)

        if (history.isNotEmpty()) {
            Spacer(Modifier.height(40.dp))
            Txt(Texts.RecentTitle, WxType.Title.copy(fontSize = 18.sp), Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Divider()
            for (file in history) {
                HistoryRow(file)
                Divider()
            }
        }

        Spacer(Modifier.height(32.dp))
        EngineFooter(engine, app)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EngineBanner(engine: EngineState, app: Application) {
    when (engine) {
        is EngineState.Preparing -> {
            Spacer(Modifier.height(24.dp))
            Txt(engine.message, WxType.Small)
            Spacer(Modifier.height(8.dp))
            BarMeter("engine", 0f, MeterMode.Sweep, engine.message, height = 24.dp)
        }

        is EngineState.Failed -> {
            Spacer(Modifier.height(24.dp))
            Txt(
                engine.message,
                WxType.Label.copy(color = Wx.Error),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextAction(Texts.Retry, onClick = { Engine.retry(app) })
        }

        else -> Unit
    }
}

@Composable
private fun EngineFooter(engine: EngineState, app: Application) {
    val ready = engine as? EngineState.Ready ?: return
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(
            listOfNotNull(Texts.EngineLabel, ready.ytdlpVersion).joinToString(" "),
            WxType.Small,
        )
        Spacer(Modifier.width(12.dp))
        TextAction(
            if (busy) Texts.Updating else Texts.UpdateAction,
            enabled = !busy,
            onClick = {
                busy = true
                message = null
                scope.launch {
                    message = when (val outcome = Engine.updateYtdlp(app)) {
                        is UpdateOutcome.Updated -> Texts.UpdateDone
                        is UpdateOutcome.AlreadyLatest -> Texts.UpToDate
                        is UpdateOutcome.Failed -> outcome.message
                    }
                    busy = false
                }
            },
        )
    }
    if (message != null) {
        Txt(message ?: "", WxType.Small, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun HistoryRow(file: SavedFile) {
    val context = LocalContext.current
    Column(Modifier.padding(vertical = 12.dp)) {
        Txt(file.displayName, WxType.Label, maxLines = 2)
        Txt("${file.folder} · ${Texts.size(file.sizeBytes)}", WxType.Small)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextAction(
                Texts.Open,
                onClick = {
                    if (Opener.exists(context, file)) {
                        Opener.open(context, file)
                    } else {
                        Toast.makeText(context, Texts.FileGone, Toast.LENGTH_SHORT).show()
                        DownloadCenter.removeFromHistory(file.uri)
                    }
                },
            )
            Spacer(Modifier.width(16.dp))
            TextAction(
                Texts.Share,
                onClick = {
                    if (Opener.exists(context, file)) {
                        Opener.share(context, file)
                    } else {
                        Toast.makeText(context, Texts.FileGone, Toast.LENGTH_SHORT).show()
                        DownloadCenter.removeFromHistory(file.uri)
                    }
                },
            )
            Spacer(Modifier.width(16.dp))
            TextAction(Texts.RemoveFromList, onClick = { DownloadCenter.removeFromHistory(file.uri) })
        }
    }
}

private fun readClipboard(context: Context): String? {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

// ---------------------------------------------------------------------- 영상 정보 가져오는 중

@Composable
private fun FetchingScreen(videoId: String, engine: EngineState) {
    val message = (engine as? EngineState.Preparing)?.message ?: Texts.Fetching
    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(64.dp))
        Txt(
            message,
            WxType.Title,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(24.dp))
        BarMeter(videoId, 0f, MeterMode.Sweep, message)
        Spacer(Modifier.height(24.dp))
        TextAction(Texts.Cancel, onClick = { DownloadCenter.cancelFetch() })
    }
}

// ---------------------------------------------------------------------- 형식 고르기

@Composable
private fun ReadyScreen(
    info: MediaInfo,
    prefs: Prefs,
    onStart: (OutputFormat, Int) -> Unit,
    onOther: () -> Unit,
) {
    var format by remember(info.videoId) { mutableStateOf(OutputFormat.MP3) }
    var quality by remember(info.videoId, format) { mutableIntStateOf(info.defaultQuality(format)) }
    var legalOk by remember { mutableStateOf(prefs.legalAccepted) }

    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(24.dp))
        Thumbnail(info.thumbnailUrl)
        Spacer(Modifier.height(16.dp))
        Txt(info.title, WxType.Title, Modifier.semantics { heading() }, maxLines = 3)
        val meta = listOfNotNull(info.uploader?.takeIf { it.isNotBlank() }, Texts.duration(info.durationSeconds))
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Txt(meta.joinToString(" · "), WxType.Small)
        }

        Spacer(Modifier.height(28.dp))
        Txt(Texts.Format, WxType.Label)
        Spacer(Modifier.height(8.dp))
        ChoiceRow(
            options = OutputFormat.entries.filter { it == OutputFormat.MP3 || info.canMp4 },
            selected = format,
            label = { it.label },
            onSelect = { format = it },
        )

        Spacer(Modifier.height(20.dp))
        Txt(if (format == OutputFormat.MP3) Texts.Mp3Quality else Texts.Mp4Quality, WxType.Label)
        Spacer(Modifier.height(8.dp))
        if (format == OutputFormat.MP3) {
            ChoiceRow(
                options = MP3_BITRATES,
                selected = quality,
                label = { it.toString() },
                onSelect = { quality = it },
            )
        } else {
            ChoiceRow(
                options = info.mp4Tiers(),
                selected = quality,
                label = { "${it}p" },
                onSelect = { quality = it },
            )
        }
        Spacer(Modifier.height(12.dp))
        Txt(if (format == OutputFormat.MP3) Texts.Mp3Note else Texts.Mp4Note, WxType.Small)

        Spacer(Modifier.height(28.dp))
        if (!prefs.legalAccepted) {
            CheckRow(legalOk, { legalOk = it }, Texts.LegalCheck)
            Spacer(Modifier.height(4.dp))
            Txt(Texts.LegalNotice, WxType.Small)
            Spacer(Modifier.height(16.dp))
        }
        PrimaryButton(
            Texts.start(format.label),
            enabled = legalOk,
            onClick = {
                prefs.legalAccepted = true
                onStart(format, quality)
            },
        )
        Spacer(Modifier.height(8.dp))
        TextAction(Texts.OtherLink, onClick = onOther)
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------------- 진행 중

@Composable
private fun WorkingScreen(s: Screen.Working) {
    val p: Progress = s.progress
    val mode = when (p.phase) {
        Phase.Preparing -> MeterMode.Sweep
        Phase.Converting -> MeterMode.Pulse
        else -> MeterMode.Determinate
    }
    val status = if (s.cancelling) Texts.Cancelling else Texts.phase(p.phase)
    val eta = if (p.phase == Phase.Downloading && !s.cancelling) Texts.eta(p.etaSeconds) else null

    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(40.dp))
        Txt(s.info.title, WxType.Title, maxLines = 2)
        Spacer(Modifier.height(24.dp))
        Txt("${p.percent}%", WxType.Percent)
        Spacer(Modifier.height(16.dp))
        BarMeter(s.info.videoId, p.percent / 100f, mode, "진행률 ${p.percent}%")
        Spacer(Modifier.height(16.dp))
        Txt(
            listOfNotNull(status, eta).joinToString(" · "),
            WxType.Label,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(8.dp))
        Txt(Texts.BackgroundHint, WxType.Small)
        Spacer(Modifier.height(24.dp))
        TextAction(
            Texts.Cancel,
            enabled = !s.cancelling,
            onClick = { DownloadCenter.cancelDownload() },
        )
    }
}

// ---------------------------------------------------------------------- 완료

@Composable
private fun DoneScreen(saved: SavedFile, onNew: () -> Unit) {
    val context = LocalContext.current
    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(48.dp))
        Heading(Texts.Saved, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(16.dp))
        Txt(saved.displayName, WxType.Title, maxLines = 3)
        Spacer(Modifier.height(4.dp))
        Txt("${saved.folder} · ${Texts.size(saved.sizeBytes)}", WxType.Small)
        Spacer(Modifier.height(32.dp))
        PrimaryButton(Texts.Open, onClick = { Opener.open(context, saved) })
        Spacer(Modifier.height(12.dp))
        OutlineButton(Texts.Share, onClick = { Opener.share(context, saved) })
        Spacer(Modifier.height(12.dp))
        TextAction(Texts.NewLink, onClick = onNew)
    }
}

// ---------------------------------------------------------------------- 실패

@Composable
private fun FailedScreen(failed: Screen.Failed, onOther: () -> Unit) {
    val error: WeltaxException = failed.error
    val title = if (failed.retry is Retry.Analyze) Texts.FailedAnalyze else Texts.FailedDownload
    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(48.dp))
        Heading(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(16.dp))
        Txt(error.message, WxType.Body.copy(color = Wx.Error))
        Spacer(Modifier.height(32.dp))
        if (error.updateMayHelp) {
            PrimaryButton(Texts.UpdateAndRetry, onClick = { DownloadCenter.updateThenRetry() })
            Spacer(Modifier.height(12.dp))
            OutlineButton(Texts.Retry, onClick = { DownloadCenter.retry() })
        } else {
            PrimaryButton(Texts.Retry, onClick = { DownloadCenter.retry() })
        }
        Spacer(Modifier.height(12.dp))
        if (failed.info != null) {
            TextAction(Texts.ReselectFormat, onClick = { DownloadCenter.backToReady() })
        }
        TextAction(Texts.OtherLink, onClick = onOther)
    }
}

// ---------------------------------------------------------------------- yt-dlp 업데이트 중

@Composable
private fun UpdatingScreen() {
    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(64.dp))
        Txt(Texts.Updating, WxType.Title, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(24.dp))
        BarMeter("ytdlp", 0f, MeterMode.Sweep, Texts.Updating)
    }
}
