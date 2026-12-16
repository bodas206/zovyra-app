package com.zovyra.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * What this phone knows: what was watched and where it stopped, and what was
 * downloaded. Both live in the app's own storage, no account, no server.
 */
data class Watched(
    val workId: String,
    val title: String,
    val poster: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
) {
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

data class Downloaded(
    val workId: String,
    val title: String,
    val poster: String,
    val path: String,
    val bytes: Long,
    val totalBytes: Long,
    val done: Boolean
) {
    val progress: Float get() = if (totalBytes <= 0) 0f else (bytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

object Library {

    private fun historyFile(context: Context) = File(context.filesDir, "history.json")
    private fun downloadsFile(context: Context) = File(context.filesDir, "downloads.json")
    private fun downloadDir(context: Context) = File(context.filesDir, "downloads").apply { mkdirs() }

    suspend fun history(context: Context): List<Watched> = withContext(Dispatchers.IO) {
        val file = historyFile(context)
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { index ->
                val o = array.getJSONObject(index)
                Watched(
                    workId = o.getString("workId"),
                    title = o.getString("title"),
                    poster = o.optString("poster"),
                    positionMs = o.optLong("positionMs"),
                    durationMs = o.optLong("durationMs"),
                    updatedAt = o.optLong("updatedAt")
                )
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    /** One row per work: watching again moves it to the top, never duplicates it. */
    suspend fun remember(context: Context, watched: Watched) = withContext(Dispatchers.IO) {
        val current = history(context).filterNot { it.workId == watched.workId }
        val updated = (listOf(watched) + current).take(200)
        val array = JSONArray()
        updated.forEach { w ->
            array.put(
                JSONObject()
                    .put("workId", w.workId)
                    .put("title", w.title)
                    .put("poster", w.poster)
                    .put("positionMs", w.positionMs)
                    .put("durationMs", w.durationMs)
                    .put("updatedAt", w.updatedAt)
            )
        }
        historyFile(context).writeText(array.toString())
    }

    private fun listFile(context: Context) = File(context.filesDir, "saved.json")

    /** The works the viewer put on their own list. */
    suspend fun savedIds(context: Context): Set<String> = withContext(Dispatchers.IO) {
        try {
            val array = JSONArray(listFile(context).readText())
            (0 until array.length()).map { array.getString(it) }.toSet()
        } catch (t: Throwable) {
            emptySet()
        }
    }

    /** Put a work on the list, or take it off. Returns the new state. */
    suspend fun toggleSaved(context: Context, workId: String): Boolean = withContext(Dispatchers.IO) {
        val current = savedIds(context).toMutableSet()
        val nowSaved = if (!current.add(workId)) {
            current.remove(workId)
            false
        } else true
        val array = JSONArray()
        current.forEach { array.put(it) }
        listFile(context).writeText(array.toString())
        nowSaved
    }

    suspend fun downloads(context: Context): List<Downloaded> = withContext(Dispatchers.IO) {
        val file = downloadsFile(context)
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { index ->
                val o = array.getJSONObject(index)
                Downloaded(
                    workId = o.getString("workId"),
                    title = o.getString("title"),
                    poster = o.optString("poster"),
                    path = o.getString("path"),
                    bytes = o.optLong("bytes"),
                    totalBytes = o.optLong("totalBytes"),
                    done = o.optBoolean("done")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeDownloads(context: Context, items: List<Downloaded>) {
        val array = JSONArray()
        items.forEach { d ->
            array.put(
                JSONObject()
                    .put("workId", d.workId)
                    .put("title", d.title)
                    .put("poster", d.poster)
                    .put("path", d.path)
                    .put("bytes", d.bytes)
                    .put("totalBytes", d.totalBytes)
                    .put("done", d.done)
            )
        }
        downloadsFile(context).writeText(array.toString())
    }

    /**
     * Saves the file to the app's own storage and reports progress as it goes.
     * The row only says done when the bytes are on disk: a list entry for a file
     * that is not there would be worse than no list.
     */
    suspend fun download(
        context: Context,
        workId: String,
        title: String,
        poster: String,
        url: String,
        referer: String,
        onProgress: (Downloaded) -> Unit
    ): Downloaded? = withContext(Dispatchers.IO) {
        val target = File(downloadDir(context), workId.hashCode().toString() + ".mp4")
        var row = Downloaded(workId, title, poster, target.absolutePath, 0, 0, false)
        try {
            val connection = (URL(Http.encodePath(url)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", Http.UA)
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
            }
            val total = connection.contentLengthLong.coerceAtLeast(0)
            row = row.copy(totalBytes = total)
            writeDownloads(context, listOf(row) + downloads(context).filterNot { it.workId == workId })
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    var lastWrite = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        row = row.copy(bytes = written)
                        onProgress(row)
                        if (written - lastWrite >= 4L * 1024 * 1024) {
                            lastWrite = written
                            writeDownloads(
                                context,
                                listOf(row) + downloads(context).filterNot { it.workId == workId }
                            )
                        }
                    }
                }
            }
            row = row.copy(done = true, bytes = target.length(), totalBytes = target.length())
            val current = downloads(context).filterNot { it.workId == workId }
            writeDownloads(context, listOf(row) + current)
            row
        } catch (t: Throwable) {
            target.delete()
            null
        }
    }
}
