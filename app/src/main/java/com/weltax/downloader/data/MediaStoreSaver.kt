package com.weltax.downloader.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.MediaStore
import com.weltax.downloader.engine.Kind
import com.weltax.downloader.engine.OutputFormat
import com.weltax.downloader.engine.WeltaxException
import com.weltax.downloader.engine.YtdlpErrors
import java.io.File
import java.io.BufferedOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.UUID

/** 앱 전용 임시 작업 폴더 관리. 작업이 끝나면 항상 지운다. */
object Jobs {
    private const val MIN_FREE_BYTES = 300L * 1024 * 1024

    fun root(ctx: Context): File = File(ctx.applicationContext.filesDir, "jobs")

    fun dir(ctx: Context, jobId: String): File = File(root(ctx), jobId)

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    /** 앱이 시작될 때 이전 실행에서 남은 임시 파일을 모두 지운다. (작업은 프로세스를 넘어 이어지지 않는다) */
    fun cleanAll(ctx: Context) {
        root(ctx).deleteRecursively()
    }

    fun remove(dir: File) {
        dir.deleteRecursively()
    }

    fun requireFreeSpace(ctx: Context) {
        val root = root(ctx).apply { mkdirs() }
        val free = StatFs(root.path).availableBytes
        if (free < MIN_FREE_BYTES) {
            throw YtdlpErrors.storage("저장 공간이 부족해요. 최소 300MB가 필요해요.")
        }
    }
}

private const val FOLDER_DOWNLOAD = "Download/Weltax"

private fun collectionFor(format: OutputFormat): Pair<Uri, String> = when (format.kind) {
    Kind.Audio -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Music/Weltax"
    Kind.Video -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Movies/Weltax"
    // 자막과 ZIP 은 미디어가 아니라 다운로드 폴더에 둔다.
    Kind.Subtitles, Kind.Archive -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to FOLDER_DOWNLOAD
}

/** 결과 파일을 MediaStore 로 옮긴다. Music/Movies 의 Weltax 폴더에 들어가며 저장소 권한이 필요 없다. */
object MediaStoreSaver {
    fun save(ctx: Context, source: File, displayName: String, format: OutputFormat): SavedFile {
        val resolver = ctx.contentResolver
        val (collection, folder) = collectionFor(format)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, format.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(collection, values)
            ?: throw YtdlpErrors.storage("파일을 저장할 위치를 만들지 못했어요.")

        try {
            val output = resolver.openOutputStream(uri, "w")
                ?: throw YtdlpErrors.storage("파일을 저장하지 못했어요.")
            output.use { out -> source.inputStream().use { input -> input.copyTo(out, 256 * 1024) } }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            if (t is WeltaxException) throw t
            val noSpace = (t is IOException) && (t.message.orEmpty().contains("No space left", ignoreCase = true))
            throw YtdlpErrors.storage(
                if (noSpace) "저장 공간이 부족해요. 공간을 확보한 뒤 다시 시도해 주세요." else "파일을 저장하지 못했어요.",
                t,
            )
        }

        // 같은 이름이 있으면 시스템이 "이름 (1).mp3" 처럼 바꾸므로 실제 이름을 다시 읽는다.
        val finalName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: displayName

        return SavedFile(
            uri = uri.toString(),
            displayName = finalName,
            format = format,
            sizeBytes = source.length(),
            savedAtMillis = System.currentTimeMillis(),
            folder = folder,
        )
    }

    /**
     * 저장된 파일 여러 개를 ZIP 하나로 묶어 다운로드 폴더에 둔다. 원본 파일은 그대로 둔다.
     * 같은 이름이 겹치면 "이름 (2).mp3" 처럼 구분한다.
     */
    fun zip(ctx: Context, files: List<SavedFile>, onFile: (Int) -> Unit = {}): SavedFile {
        require(files.isNotEmpty()) { "묶을 파일이 없어요." }
        val resolver = ctx.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val displayName = "Weltax-$stamp.zip"
        val (collection, folder) = collectionFor(OutputFormat.ZIP)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, OutputFormat.ZIP.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw YtdlpErrors.storage("ZIP 파일을 저장할 위치를 만들지 못했어요.")
        try {
            val raw = resolver.openOutputStream(uri, "w") ?: throw YtdlpErrors.storage("ZIP 파일을 저장하지 못했어요.")
            val used = HashSet<String>()
            ZipOutputStream(BufferedOutputStream(raw, 256 * 1024)).use { zip ->
                files.forEachIndexed { index, file ->
                    val input = resolver.openInputStream(Uri.parse(file.uri))
                        ?: throw YtdlpErrors.storage("${file.displayName} 파일을 읽지 못했어요. 지워졌을 수 있어요.")
                    input.use {
                        zip.putNextEntry(ZipEntry(uniqueName(file.displayName, used)))
                        it.copyTo(zip, 256 * 1024)
                        zip.closeEntry()
                    }
                    onFile(index + 1)
                }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            if (t is WeltaxException) throw t
            val noSpace = (t is IOException) && t.message.orEmpty().contains("No space left", ignoreCase = true)
            throw YtdlpErrors.storage(
                if (noSpace) "저장 공간이 부족해요. 공간을 확보한 뒤 다시 시도해 주세요." else "ZIP 파일을 만들지 못했어요.",
                t,
            )
        }

        var finalName = displayName
        var size = 0L
        resolver.query(
            uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null,
        )?.use {
            if (it.moveToFirst()) {
                finalName = it.getString(0) ?: displayName
                size = it.getLong(1)
            }
        }
        return SavedFile(uri.toString(), finalName, OutputFormat.ZIP, size, System.currentTimeMillis(), folder)
    }

    private fun uniqueName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (!used.add("$stem ($n)$ext")) n++
        return "$stem ($n)$ext"
    }
}
