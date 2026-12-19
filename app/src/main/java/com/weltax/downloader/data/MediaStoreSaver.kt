package com.weltax.downloader.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.MediaStore
import com.weltax.downloader.engine.OutputFormat
import com.weltax.downloader.engine.WeltaxException
import com.weltax.downloader.engine.YtdlpErrors
import java.io.File
import java.io.IOException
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

/** 결과 파일을 MediaStore 로 옮긴다. Music/Movies 의 Weltax 폴더에 들어가며 저장소 권한이 필요 없다. */
object MediaStoreSaver {
    fun save(ctx: Context, source: File, displayName: String, format: OutputFormat): SavedFile {
        val resolver = ctx.contentResolver
        val (collection, folder) = when (format) {
            OutputFormat.MP3 -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Music/Weltax"
            OutputFormat.MP4 -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "Movies/Weltax"
        }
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
}
