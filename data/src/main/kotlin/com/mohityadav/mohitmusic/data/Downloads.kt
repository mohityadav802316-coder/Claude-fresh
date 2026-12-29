package com.mohityadav.mohitmusic.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mohityadav.mohitmusic.core.Links
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val KEY_ID = "id"
private fun workName(id: String) = "download:$id"
private fun partialFile(context: Context, id: String) =
    File(context.filesDir, "partial").apply { mkdirs() }.resolve(Integer.toHexString(id.hashCode()) + ".part")

/**
 * Downloads are limited to direct audio links that the user supplies.
 * YouTube streams are deliberately not downloadable.
 */
class DownloadRepository(private val context: Context, private val dao: DownloadDao) {
    val downloads: Flow<List<DownloadEntity>> = dao.all()

    suspend fun start(track: Track) {
        require(track.source == SourceType.DIRECT && Links.isDirectAudioUrl(track.uri)) {
            "Only direct https audio links can be downloaded."
        }
        dao.upsert(DownloadEntity(track.id, track.uri, track.title, "QUEUED", createdAt = System.currentTimeMillis()))
        enqueue(track.id)
    }

    suspend fun pause(id: String) {
        dao.setStatus(id, "PAUSED", null)
        WorkManager.getInstance(context).cancelUniqueWork(workName(id))
    }

    /** Also used to retry a failed download; continues from the partial file when the server allows. */
    suspend fun resume(id: String) {
        dao.setStatus(id, "QUEUED", null)
        enqueue(id)
    }

    /** Cancels and removes the entry. A finished file is deleted only when [deleteFile] is true. */
    suspend fun remove(id: String, deleteFile: Boolean) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(id))
        val entry = dao.get(id)
        dao.delete(id)
        withContext(Dispatchers.IO) {
            partialFile(context, id).delete()
            val destination = entry?.destinationUri
            if (deleteFile && destination != null) {
                val uri = Uri.parse(destination)
                runCatching {
                    if (uri.scheme == "file") File(uri.path!!).delete()
                    else DocumentFile.fromSingleUri(context, uri)?.delete()
                }
            }
        }
    }

    private fun enqueue(id: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(KEY_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val dao = MusicDatabase.get(context).downloads()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(KEY_ID) ?: return@withContext Result.failure()
        val entry = dao.get(id) ?: return@withContext Result.success()
        if (entry.status != "QUEUED" && entry.status != "RUNNING") return@withContext Result.success()
        try {
            download(entry)
            Result.success()
        } catch (e: CancellationException) {
            throw e // pause or cancel; CancellationException is also an IllegalStateException
        } catch (e: IOException) {
            if (runAttemptCount < 3) Result.retry() else fail(id, e.message ?: "Network error")
        } catch (e: IllegalStateException) {
            fail(id, e.message ?: "Download failed")
        } catch (e: SecurityException) {
            fail(id, "No access to the download folder. Choose it again in Settings.")
        }
    }

    private suspend fun fail(id: String, message: String): Result {
        dao.setStatus(id, "FAILED", message)
        return Result.failure()
    }

    private suspend fun download(entry: DownloadEntity) = withContext(Dispatchers.IO) {
        val part = partialFile(applicationContext, entry.id)
        val have = part.length()
        val request = Request.Builder().url(entry.url).header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        val client = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
        var mime = "audio/mpeg"
        client.newCall(request).execute().use { response ->
            if (response.code == 416) {
                part.delete()
                throw IOException("Restarting download")
            }
            check(response.isSuccessful) { "Server returned ${response.code}" }
            val body = checkNotNull(response.body) { "Empty response" }
            val type = body.contentType()
            check(type?.type != "text") { "The link is a web page, not an audio file." }
            if (type != null && type.type == "audio") mime = "${type.type}/${type.subtype}"
            val append = response.code == 206
            var done = if (append) have else 0L
            val total = if (body.contentLength() >= 0) done + body.contentLength() else -1L
            var lastUpdate = 0L
            FileOutputStream(part, append).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate > 500) {
                            lastUpdate = now
                            dao.progress(entry.id, done, total)
                        }
                    }
                }
            }
            if (total >= 0 && done < total) throw IOException("Connection closed early")
        }
        ensureActive()
        val size = part.length()
        val destination = publish(part, entry, mime)
        part.delete()
        dao.complete(entry.id, destination.toString(), size)
    }

    private suspend fun publish(part: File, entry: DownloadEntity, mime: String): Uri {
        var name = Links.fileName(entry.url)
        if ('.' !in name) name += "." + (MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp3")
        val tree = SettingsRepository(applicationContext).current().downloadTreeUri
        if (tree != null) {
            val folder = checkNotNull(DocumentFile.fromTreeUri(applicationContext, Uri.parse(tree))) { "Folder unavailable" }
            val file = checkNotNull(folder.createFile(mime, name)) { "Could not create the file" }
            checkNotNull(applicationContext.contentResolver.openOutputStream(file.uri)) { "Could not write the file" }
                .use { out -> part.inputStream().use { it.copyTo(out) } }
            return file.uri
        }
        val dir = checkNotNull(applicationContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)) { "Storage unavailable" }
        val target = File(dir, "${System.currentTimeMillis()}-$name")
        part.copyTo(target, overwrite = true)
        return Uri.fromFile(target)
    }
}
