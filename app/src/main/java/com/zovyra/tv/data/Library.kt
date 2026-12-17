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
    val done: Boolean,
    /** It stopped without finishing: the row stays, marked, and a tap tries again. */
    val failed: Boolean = false,
    /** Where it came from, kept only so a failed row can be tried again. */
    val url: String = "",
    val referer: String = ""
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
                    done = o.optBoolean("done"),
                    failed = o.optBoolean("failed"),
                    url = o.optString("url"),
                    referer = o.optString("referer")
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
                    .put("failed", d.failed)
                    .put("url", d.url)
                    .put("referer", d.referer)
            )
        }
        downloadsFile(context).writeText(array.toString())
    }

    /**
     * Saves the file to the app's own storage and reports progress as it goes.
     * The row only says done when the bytes are on disk: a list entry for a file
     * that is not there would be worse than no list.
     */
    /**
     * Download into the phone's own Downloads folder, where a file manager can
     * find it and it survives the app being uninstalled: MediaStore on Android
     * 10 and up, the public Downloads directory with the storage permission
     * below that. The row is on the list from the first byte, so what the
     * downloads screen shows is what is really on disk.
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
        val safeName = title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifBlank { "zovyra" }
        val fileName = safeName + "-" + workId.hashCode().toString().takeLast(6) + ".mp4"
        // A copy already on disk is not touched until the new one is whole: a
        // second attempt that fails must not take away the film he has.
        val kept = downloads(context).firstOrNull { it.workId == workId && it.done }
        var row = Downloaded(workId, title, poster, "", 0, 0, false, false, url, referer)
        var mediaUri: android.net.Uri? = null
        var publicFile: java.io.File? = null
        try {
            val connection = (URL(Http.encodePath(url)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", Http.UA)
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
            }
            val total = connection.contentLengthLong.coerceAtLeast(0)
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "dl start code=" + connection.responseCode + " total=" + total + " url=" + url.take(80))
            }
            val resolver = context.contentResolver
            val output: java.io.OutputStream
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "video/mp4")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values
                ) ?: throw java.io.IOException("no Downloads row")
                mediaUri = uri
                output = resolver.openOutputStream(uri) ?: throw java.io.IOException("no stream")
                row = row.copy(path = uri.toString())
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                )
                dir.mkdirs()
                val file = java.io.File(dir, fileName)
                publicFile = file
                output = java.io.FileOutputStream(file)
                row = row.copy(path = file.absolutePath)
            }
            row = row.copy(totalBytes = total)
            if (kept == null) {
                writeDownloads(context, listOf(row) + downloads(context).filterNot { it.workId == workId })
            }
            connection.inputStream.use { input ->
                output.use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    var lastWrite = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        sink.write(buffer, 0, read)
                        written += read
                        row = row.copy(bytes = written)
                        onProgress(row)
                        if (written - lastWrite >= 4L * 1024 * 1024 && kept == null) {
                            lastWrite = written
                            writeDownloads(
                                context,
                                listOf(row) + downloads(context).filterNot { it.workId == workId }
                            )
                        }
                    }
                    row = row.copy(bytes = written, totalBytes = if (total > 0) total else written)
                }
            }
            mediaUri?.let { uri ->
                val done = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            row = row.copy(done = true)
            writeDownloads(context, listOf(row) + downloads(context).filterNot { it.workId == workId })
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "dl done bytes=" + row.bytes + " path=" + row.path)
            }
            row
        } catch (t: Throwable) {
            if (com.zovyra.tv.BuildConfig.CI_DIAGNOSTICS) {
                android.util.Log.i("ZovyraCI", "dl failed " + t.javaClass.simpleName + " " + (t.message ?: "").take(120))
            }
            mediaUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            publicFile?.delete()
            // The row stays, marked, with where it came from: a download that
            // vanishes on failure reads as the app losing his film. A tap on it
            // tries again.
            if (kept != null) {
                // The copy on disk stays exactly as it was.
                writeDownloads(context, listOf(kept) + downloads(context).filterNot { it.workId == workId })
            } else {
                row = row.copy(path = "", bytes = 0, done = false, failed = true)
                writeDownloads(context, listOf(row) + downloads(context).filterNot { it.workId == workId })
            }
            null
        }
    }

}
