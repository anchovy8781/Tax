package com.weltax.downloader.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import com.weltax.downloader.engine.OutputFormat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class SavedFile(
    val uri: String,
    val displayName: String,
    val format: OutputFormat,
    val sizeBytes: Long,
    val savedAtMillis: Long,
    /** 사용자에게 알려줄 폴더 위치. 예: Music/Weltax */
    val folder: String,
)

/** 최근 저장한 파일 목록. 파일 자체는 MediaStore 에 있고 여기엔 가리키는 정보만 둔다. */
object HistoryStore {
    private const val KEY = "history"
    private const val MAX_ENTRIES = 30

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("weltax_history", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<SavedFile> {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun add(ctx: Context, file: SavedFile): List<SavedFile> {
        val updated = (listOf(file) + load(ctx).filterNot { it.uri == file.uri }).take(MAX_ENTRIES)
        save(ctx, updated)
        return updated
    }

    fun remove(ctx: Context, uri: String): List<SavedFile> {
        val updated = load(ctx).filterNot { it.uri == uri }
        save(ctx, updated)
        return updated
    }

    private fun save(ctx: Context, list: List<SavedFile>) {
        val array = JSONArray()
        list.forEach { array.put(toJson(it)) }
        prefs(ctx).edit().putString(KEY, array.toString()).apply()
    }

    private fun toJson(f: SavedFile) = JSONObject()
        .put("uri", f.uri)
        .put("name", f.displayName)
        .put("format", f.format.ext)
        .put("size", f.sizeBytes)
        .put("at", f.savedAtMillis)
        .put("folder", f.folder)

    private fun fromJson(o: JSONObject): SavedFile? {
        val uri = o.optString("uri", "")
        val name = o.optString("name", "")
        val format = OutputFormat.entries.firstOrNull { it.ext == o.optString("format", "") }
        if (uri.isEmpty() || name.isEmpty() || format == null) return null
        return SavedFile(uri, name, format, o.optLong("size", 0L), o.optLong("at", 0L), o.optString("folder", ""))
    }
}

/** 저장한 파일을 다른 앱으로 열거나 공유한다. */
object Opener {
    fun exists(ctx: Context, file: SavedFile): Boolean =
        try {
            ctx.contentResolver.query(
                Uri.parse(file.uri), arrayOf(MediaStore.MediaColumns._ID), null, null, null,
            )?.use { it.moveToFirst() } == true
        } catch (_: Exception) {
            false
        }

    fun open(ctx: Context, file: SavedFile): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(file.uri), file.format.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return start(ctx, intent, "이 파일을 열 수 있는 앱이 없어요.")
    }

    fun share(ctx: Context, file: SavedFile): Boolean {
        val send = Intent(Intent.ACTION_SEND)
            .setType(file.format.mime)
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(file.uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return start(ctx, Intent.createChooser(send, null), "공유할 수 있는 앱이 없어요.")
    }

    private fun start(ctx: Context, intent: Intent, failMessage: String): Boolean =
        try {
            if (ctx !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(ctx, failMessage, Toast.LENGTH_SHORT).show()
            false
        }
}
