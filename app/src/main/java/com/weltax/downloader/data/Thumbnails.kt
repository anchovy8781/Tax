package com.weltax.downloader.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * 썸네일 로더. 주소는 앱이 video id 로 직접 만든 `https://i.ytimg.com/vi/` 아래만 허용한다.
 * yt-dlp 가 준 임의의 URL 을 따라가지 않는다.
 */
object Thumbnails {
    private const val ALLOWED_PREFIX = "https://i.ytimg.com/vi/"
    private const val MAX_BYTES = 2 * 1024 * 1024
    private val cache = LruCache<String, Bitmap>(8)

    suspend fun load(url: String): Bitmap? {
        if (!url.startsWith(ALLOWED_PREFIX)) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    instanceFollowRedirects = false
                }
                try {
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
                    val bytes = connection.inputStream.use { readBounded(it) } ?: return@withContext null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(url, it) }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    /** readNBytes 는 API 33 이상이라 직접 읽는다. 한도를 넘으면 버린다. */
    private fun readBounded(input: java.io.InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > MAX_BYTES) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
