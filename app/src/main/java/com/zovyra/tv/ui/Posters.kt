package com.zovyra.tv.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.zovyra.tv.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Artwork, fetched once and kept. A row without its poster looks unfinished,
 * so this is not decoration: it is the difference between a list of titles and
 * a list of films.
 */
object Posters {

    private val cache = HashMap<String, ImageBitmap?>()

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        cache[url]?.let { return@withContext it }
        val bitmap = runCatching {
            val bytes = Http.bytes(url)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
        cache[url] = bitmap
        bitmap
    }
}
