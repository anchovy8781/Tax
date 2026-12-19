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
import com.weltax.downloader.engine.Kind
import com.weltax.downloader.engine.MediaInfo
import com.weltax.downloader.engine.OutputFormat
import com.weltax.downloader.engine.Phase
import com.weltax.downloader.engine.UpdateOutcome
import com.weltax.downloader.engine.WeltaxException
import com.weltax.downloader.engine.YoutubeUrl
import com.weltax.downloader.state.DownloadCenter
import com.weltax.downloader.state.ItemState
import com.weltax.downloader.state.QueueItem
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
    val queue by DownloadCenter.queue.collectAsStateWithLifecycle()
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
                queue = queue,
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
                    onAdd = { format, quality ->
                        startWithPermission {
                            if (DownloadCenter.enqueue(s.info, format, quality)) input = ""
                        }
                    },
                    onOther = {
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
    queue: List<QueueItem>,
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

        if (queue.isNotEmpty()) {
            Spacer(Modifier.height(40.dp))
            QueueSection(queue, app)
        }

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
    onAdd: (OutputFormat, Int) -> Unit,
    onOther: () -> Unit,
) {
    val available = info.availableFormats()
    var format by remember(info.videoId) { mutableStateOf(OutputFormat.MP3) }
    var quality by remember(info.videoId, format) { mutableIntStateOf(info.defaultQuality(format)) }
    var compact by remember(info.videoId, format) { mutableStateOf(false) }
    var legalOk by remember { mutableStateOf(prefs.legalAccepted) }

    val options = info.qualityOptions(format)
    val effective = if (compact) info.compactQuality(format) else quality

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
        FormatGroup(Texts.FormatAudio, available.filter { it.kind == Kind.Audio }, format) { format = it }
        val video = available.filter { it.kind == Kind.Video }
        if (video.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            FormatGroup(Texts.FormatVideo, video, format) { format = it }
        }
        val subs = available.filter { it.kind == Kind.Subtitles }
        if (subs.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            FormatGroup(Texts.FormatSubs, subs, format) { format = it }
        }

        if (options.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Txt(if (format == OutputFormat.MP3) Texts.Mp3Quality else Texts.Mp4Quality, WxType.Label)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(
                options = options,
                selected = effective,
                label = { if (format == OutputFormat.MP3) it.toString() else "${it}p" },
                onSelect = { quality = it },
                enabled = !compact,
            )
            Spacer(Modifier.height(4.dp))
            CheckRow(compact, { compact = it }, Texts.Compact)
            if (compact) Txt(Texts.CompactNote, WxType.Small)
        }
        Spacer(Modifier.height(12.dp))
        Txt(Texts.formatNote(format), WxType.Small)

        Spacer(Modifier.height(28.dp))
        if (!prefs.legalAccepted) {
            CheckRow(legalOk, { legalOk = it }, Texts.LegalCheck)
            Spacer(Modifier.height(4.dp))
            Txt(Texts.LegalNotice, WxType.Small)
            Spacer(Modifier.height(16.dp))
        }
        PrimaryButton(
            Texts.AddToQueue,
            enabled = legalOk,
            onClick = {
                prefs.legalAccepted = true
                onAdd(format, effective)
            },
        )
        Spacer(Modifier.height(8.dp))
        TextAction(Texts.OtherLink, onClick = onOther)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun FormatGroup(
    title: String,
    formats: List<OutputFormat>,
    selected: OutputFormat,
    onSelect: (OutputFormat) -> Unit,
) {
    Txt(title, WxType.Label)
    Spacer(Modifier.height(8.dp))
    ChoiceRow(options = formats, selected = selected, label = { it.label }, onSelect = onSelect)
}

// ---------------------------------------------------------------------- 대기열

@Composable
private fun QueueSection(queue: List<QueueItem>, app: Application) {
    val zipping by DownloadCenter.zipping.collectAsStateWithLifecycle()
    val zipResult by DownloadCenter.zipResult.collectAsStateWithLifecycle()
    val notice by DownloadCenter.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val active = queue.any { it.state == ItemState.Queued || it.state == ItemState.Running }
    val finished = queue.any { it.state == ItemState.Done || it.state == ItemState.Failed || it.state == ItemState.Canceled }
    val fileCount = queue.filter { it.state == ItemState.Done }.sumOf { item -> item.saved.count { it.format.kind != Kind.Archive } }

    Txt("${Texts.Queue} ${queue.size}", WxType.Title.copy(fontSize = 18.sp), Modifier.semantics { heading() })
    Spacer(Modifier.height(8.dp))
    Divider()
    for (item in queue) {
        QueueRow(item)
        Divider()
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (active) TextAction(Texts.CancelAll, onClick = { DownloadCenter.cancelAll() })
        if (finished) TextAction(Texts.ClearFinished, onClick = { DownloadCenter.clearFinished() })
    }
    if (fileCount >= 2 && zipResult == null) {
        Spacer(Modifier.height(8.dp))
        OutlineButton(
            if (zipping) Texts.Zipping else "${Texts.ZipAll} (${fileCount}개)",
            enabled = !zipping,
            onClick = { DownloadCenter.zipDone() },
        )
        Spacer(Modifier.height(4.dp))
        Txt(Texts.ZipHint, WxType.Small)
    }
    zipResult?.let { zip ->
        Spacer(Modifier.height(16.dp))
        Txt(Texts.ZipDone, WxType.Label, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Txt("${zip.displayName} · ${zip.folder} · ${Texts.size(zip.sizeBytes)}", WxType.Small)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextAction(Texts.Open, onClick = { Opener.open(context, zip) })
            TextAction(Texts.Share, onClick = { Opener.share(context, zip) })
        }
    }
    notice?.let {
        Spacer(Modifier.height(8.dp))
        Txt(it, WxType.Label.copy(color = Wx.Error), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun QueueRow(item: QueueItem) {
    val context = LocalContext.current
    val p = item.progress
    Column(Modifier.padding(vertical = 12.dp)) {
        Txt(item.info.title, WxType.Label, maxLines = 2)
        Txt(Texts.qualityLabel(item.format, item.quality), WxType.Small)

        when (item.state) {
            ItemState.Queued -> {
                Txt(Texts.QueuedLabel, WxType.Small.copy(color = Wx.White))
                TextAction(Texts.Cancel, onClick = { DownloadCenter.cancelItem(item.id) })
            }

            ItemState.Running -> {
                val mode = when (p.phase) {
                    Phase.Preparing -> MeterMode.Sweep
                    Phase.Converting -> MeterMode.Pulse
                    else -> MeterMode.Determinate
                }
                val status = if (item.cancelling) Texts.Cancelling else Texts.phase(p.phase)
                val eta = if (p.phase == Phase.Downloading && !item.cancelling) Texts.eta(p.etaSeconds) else null
                Spacer(Modifier.height(8.dp))
                BarMeter(item.id, p.percent / 100f, mode, "진행률 ${p.percent}%", height = 40.dp)
                Spacer(Modifier.height(8.dp))
                Txt(
                    (listOfNotNull(status, eta) + "${p.percent}%").joinToString(" · "),
                    WxType.Label,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (item.cancelling.not()) TextAction(Texts.Cancel, onClick = { DownloadCenter.cancelItem(item.id) })
            }

            ItemState.Done -> {
                val first = item.saved.firstOrNull()
                if (first != null) {
                    Txt(
                        if (item.saved.size > 1) "${Texts.Saved} · ${item.saved.size}개 · ${first.folder}"
                        else "${Texts.Saved} · ${first.folder} · ${Texts.size(first.sizeBytes)}",
                        WxType.Small.copy(color = Wx.Yellow),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextAction(Texts.Open, onClick = { Opener.open(context, first) })
                        TextAction(Texts.Share, onClick = { Opener.share(context, first) })
                        TextAction(Texts.Remove, onClick = { DownloadCenter.removeItem(item.id) })
                    }
                }
            }

            ItemState.Failed -> {
                val error = item.error
                Txt(error?.message ?: Texts.FailedDownload, WxType.Label.copy(color = Wx.Error))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (error?.updateMayHelp == true) {
                        TextAction(Texts.UpdateAndRetry, onClick = { DownloadCenter.retryItem(item.id, updateFirst = true) })
                    }
                    TextAction(Texts.Retry, onClick = { DownloadCenter.retryItem(item.id) })
                    TextAction(Texts.Remove, onClick = { DownloadCenter.removeItem(item.id) })
                }
            }

            ItemState.Canceled -> {
                Txt(Texts.Canceled, WxType.Small)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextAction(Texts.AddAgain, onClick = { DownloadCenter.retryItem(item.id) })
                    TextAction(Texts.Remove, onClick = { DownloadCenter.removeItem(item.id) })
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- 링크 확인 실패

@Composable
private fun FailedScreen(failed: Screen.Failed, onOther: () -> Unit) {
    val error: WeltaxException = failed.error
    Frame {
        Wordmark(Modifier.padding(top = 8.dp), compact = true)
        Spacer(Modifier.height(48.dp))
        Heading(Texts.FailedAnalyze, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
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
