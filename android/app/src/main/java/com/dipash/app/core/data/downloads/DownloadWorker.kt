package com.dipash.app.core.data.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.dipash.app.MainActivity
import com.dipash.app.container
import com.dipash.app.core.data.debrid.ResolveProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Moves one download's bytes onto the phone. Runs in the foreground (a notification with progress) so it isn't
 * stopped while the app is in the background. A partial file is kept as "name.part" and carried on with an HTTP
 * Range request the next time, whether the job was paused, stopped by the system, or lost its connection.
 * A link that answers 401/403/404/410/451 gets one fresh link (the torrent is resolved again, or the add-on's
 * address asked again). Never logs links or headers: debrid links carry account tokens.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val manager get() = applicationContext.container.downloads

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        val m = manager
        val start = m.store().item(id) ?: run { m.finished(id); return Result.success() }
        if (start.state == DownloadState.Paused || start.state == DownloadState.Done || start.state == DownloadState.Failed) {
            m.finished(id); return Result.success()
        }
        // Without the foreground (Android refuses it from the background on some versions) the job still runs; if
        // the system stops it, WorkManager runs it again later and it carries on from the saved bytes.
        runCatching { setForeground(foregroundInfo(start, null)) }
        m.store().update(id) { it.copy(state = DownloadState.Downloading, error = null) }
        m.publish()
        return try {
            transfer(id)
            m.finished(id)
            Result.success()
        } catch (e: CancellationException) {
            // Paused or deleted by the user (already in the list), or stopped by the system / Wi-Fi lost: wait again.
            m.setPreparing(id, null)
            // Deleted while it was running: don't leave the partial file behind.
            if (m.store().item(id) == null) currentPart?.delete()
            if (m.store().item(id)?.state == DownloadState.Downloading) {
                m.store().update(id) { it.copy(state = DownloadState.Queued) }
                m.publish()
            }
            throw e
        } catch (e: Refused) {
            m.fail(id, e.message ?: "Stopped. Tap to try again.")
            m.finished(id)
            Result.success()
        } catch (e: IOException) {
            m.setPreparing(id, null)
            val stillOn = m.store().item(id)?.state == DownloadState.Downloading
            if (isStopped || !stillOn || runAttemptCount < RETRIES) {
                // A network blip (or the job was stopped mid-read): try again after a pause, carrying on from what has arrived.
                if (stillOn) m.store().update(id) { it.copy(state = DownloadState.Queued) }
                m.publish()
                Result.retry()
            } else {
                m.fail(id, "Stopped: ${e.message ?: "the connection dropped"}. Tap to carry on.")
                m.finished(id)
                Result.success()
            }
        } catch (e: Exception) {
            m.fail(id, "Couldn't get the file: ${e.message ?: e.javaClass.simpleName}. Tap to try again.")
            m.finished(id)
            Result.success()
        }
    }

    private class Refused(message: String) : Exception(message)

    /** The partial file being written, so a download deleted mid-way can be cleaned up. */
    @Volatile private var currentPart: File? = null

    private suspend fun transfer(id: String) = withContext(Dispatchers.IO) {
        val m = manager
        val http = applicationContext.container.playerHttp
        var relinked = false
        while (true) {
            val item = m.store().item(id) ?: return@withContext
            val url = link(item)
            val name = item.fileName ?: DownloadRules.fileName(item.target, item.source, url)
            if (item.fileName == null) m.store().update(id) { it.copy(fileName = name) }
            val part = File(m.folder, "$name.part")
            currentPart = part
            val have = if (part.isFile) part.length() else 0L
            val req = Request.Builder().url(url).apply {
                item.source.headers.forEach { (k, v) -> header(k, v) }
                if (have > 0) header("Range", "bytes=$have-")
            }.build()
            val res = http.newCall(req).execute()
            res.use { r ->
                if (!r.isSuccessful) {
                    if (r.code == 416 && have > 0 && item.bytesTotal in 1..have) {
                        // Everything had already arrived.
                        complete(id, part, name)
                        return@withContext
                    }
                    part.delete()
                    if (DownloadRules.needsFreshLink(r.code) && !relinked) {
                        // The link expired: one fresh link, from the start of the file.
                        relinked = true
                        m.store().update(id) { it.copy(bytesDone = 0) }
                        return@use
                    }
                    throw Refused("The server refused the file (${r.code}). Tap to try again.")
                }
                val type = r.header("Content-Type").orEmpty()
                if (type.startsWith("text/html")) { part.delete(); throw Refused("The server sent a web page instead of the file. Tap to try again.") }
                val body = r.body ?: throw IOException("empty answer")
                val resumed = r.code == 206 && have > 0
                val offset = if (resumed) have else 0L
                val total = (if (resumed) DownloadRules.totalFromContentRange(r.header("Content-Range")) else null)
                    ?: body.contentLength().takeIf { it > 0 }?.plus(offset) ?: 0L
                m.store().update(id) { it.copy(bytesDone = offset, bytesTotal = if (total > 0) total else it.bytesTotal, state = DownloadState.Downloading) }
                m.setPreparing(id, null)
                m.publish()
                var done = offset
                var lastPublish = 0L
                var lastSave = System.currentTimeMillis()
                var lastNotify = 0L
                FileOutputStream(part, resumed).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastPublish >= 500) {
                                lastPublish = now
                                // Keep the list lively without writing the file on every packet.
                                val save = now - lastSave >= 5_000
                                if (save) lastSave = now
                                val updated = m.store().update(id, persist = save) { it.copy(bytesDone = done) }
                                m.publish()
                                if (updated != null && now - lastNotify >= 1_000) {
                                    lastNotify = now
                                    runCatching { setForeground(foregroundInfo(updated, updated.fraction)) }
                                }
                            }
                        }
                    }
                }
                if (total > 0 && done < total) throw IOException("the connection dropped at ${(done * 100 / total)}%")
                complete(id, part, name)
                return@withContext
            }
        }
    }

    private fun complete(id: String, part: File, name: String) {
        val m = manager
        val dest = File(m.folder, name)
        dest.delete()
        if (!part.renameTo(dest)) throw IOException("couldn't save the file")
        val bytes = dest.length()
        m.store().update(id) { it.copy(state = DownloadState.Done, fileName = name, bytesDone = bytes, bytesTotal = maxOf(it.bytesTotal, bytes), error = null) }
        m.publish()
    }

    /**
     * The address to download: a torrent goes through the debrid service; an add-on's debrid link is used as it is
     * (the add-on forwards to a fresh file link each time it's asked).
     */
    private suspend fun link(item: DownloadItem): String {
        item.source.url?.let { return it }
        val hash = item.source.infoHash ?: throw Refused("The source has no file to download.")
        val m = manager
        val svc = m.serviceFor(item.source.debrid) ?: throw Refused("Connect a debrid service in Settings to download torrents.")
        val n = svc.name
        m.setPreparing(item.id, "$n: getting the file…")
        return svc.resolveTorrent(hash, item.source.fileIdx, item.source.filename, item.target.season?.let { s -> item.target.episode?.let { s to it } }, item.target.expected().takeIf { it.movie }) { p ->
            m.setPreparing(item.id, when (p) {
                ResolveProgress.Adding -> "$n: adding…"
                is ResolveProgress.Downloading -> "$n: ${p.status.replace('_', ' ')} ${p.percent}%"
            })
        }
    }

    private fun foregroundInfo(d: DownloadItem, fraction: Double?): ForegroundInfo {
        val ctx = applicationContext
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of films and episodes you download"
            })
        }
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${d.displayName}")
            .setContentText(DownloadRules.status(d.copy(state = DownloadState.Downloading)))
            .setProgress(1000, ((fraction ?: 0.0) * 1000).toInt(), fraction == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        val nid = NOTIFICATION_BASE + (d.id.hashCode() and 0xFFFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(nid, n)
    }

    companion object {
        const val KEY_ID = "id"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_BASE = 0x4D00000
        private const val RETRIES = 4
    }
}
