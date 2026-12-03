package io.github.magcargoj.clearcast.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.magcargoj.clearcast.ClearCastApp
import io.github.magcargoj.clearcast.R
import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.repo.EmbeddedArtworkExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class EpisodeDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val episodeId = inputData.getLong(KEY_EPISODE_ID, -1L)
        if (episodeId <= 0L) return@withContext Result.failure()

        val app = applicationContext as ClearCastApp
        val episodeDao = app.database.episodeDao()
        val episode = episodeDao.getById(episodeId) ?: return@withContext Result.failure()

        if (episode.downloadStatus == DownloadStatus.DOWNLOADED &&
            !episode.localFilePath.isNullOrBlank() &&
            File(episode.localFilePath).exists()
        ) {
            return@withContext Result.success()
        }

        val episodesDir = File(applicationContext.filesDir, "episodes").apply { mkdirs() }
        val ext = guessExtension(episode.audioUrl)
        val partFile = File(episodesDir, "ep_${episodeId}.part")
        val finalFile = File(episodesDir, "ep_${episodeId}.$ext")

        runCatching {
            setForeground(createForegroundInfo(episode.title, 0, episodeId.toInt()))
        }

        episodeDao.updateDownloadProgress(episodeId, DownloadStatus.DOWNLOADING, 0)

        try {
            val request = Request.Builder()
                .url(episode.audioUrl)
                .header("User-Agent", "ClearCast/1.0")
                .build()

            app.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    partFile.delete()
                    episodeDao.updateDownloadState(episodeId, DownloadStatus.FAILED, 0, null, null)
                    return@withContext if (response.code in 500..599) Result.retry() else Result.failure()
                }

                val body = response.body ?: run {
                    episodeDao.updateDownloadState(episodeId, DownloadStatus.FAILED, 0, null, null)
                    return@withContext Result.failure()
                }

                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastProgress = -1
                var lastUpdateMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (isStopped) {
                                partFile.delete()
                                episodeDao.updateDownloadState(
                                    episodeId,
                                    DownloadStatus.NOT_DOWNLOADED,
                                    0,
                                    null,
                                    null
                                )
                                return@withContext Result.failure()
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            val now = System.currentTimeMillis()
                            val progress = if (totalBytes > 0L) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            } else {
                                0
                            }
                            if ((progress >= lastProgress + 3 || now - lastUpdateMs > 700L) && progress != lastProgress) {
                                lastProgress = progress
                                lastUpdateMs = now
                                episodeDao.updateDownloadProgress(episodeId, DownloadStatus.DOWNLOADING, progress)
                                runCatching {
                                    setForeground(createForegroundInfo(episode.title, progress, episodeId.toInt()))
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            episodeDao.updateDownloadState(
                id = episodeId,
                status = DownloadStatus.DOWNLOADED,
                progress = 100,
                localFilePath = finalFile.absolutePath,
                downloadedAtMs = System.currentTimeMillis()
            )

            // If RSS feed didn't provide episode-specific art, check embedded MP3/M4A artwork
            if (episode.imageUrl.isNullOrBlank()) {
                val extractedArt = EmbeddedArtworkExtractor.extractIfNeeded(
                    applicationContext,
                    episodeId,
                    finalFile
                )
                if (extractedArt != null) {
                    episodeDao.updateLocalArtworkPath(episodeId, extractedArt)
                }
            }

            Result.success()
        } catch (_: Exception) {
            partFile.delete()
            if (isStopped) {
                episodeDao.updateDownloadState(episodeId, DownloadStatus.NOT_DOWNLOADED, 0, null, null)
                Result.failure()
            } else {
                episodeDao.updateDownloadState(episodeId, DownloadStatus.FAILED, 0, null, null)
                Result.retry()
            }
        }
    }

    private fun guessExtension(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            clean.endsWith(".m4a") -> "m4a"
            clean.endsWith(".aac") -> "aac"
            clean.endsWith(".ogg") -> "ogg"
            clean.endsWith(".opus") -> "opus"
            clean.endsWith(".wav") -> "wav"
            else -> "mp3"
        }
    }

    private fun createForegroundInfo(title: String, progress: Int, idSeed: Int): ForegroundInfo {
        ensureNotificationChannel()
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Downloading episode")
            .setContentText(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .build()

        val notifId = NOTIF_BASE_ID + (idSeed % 1000)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Episode Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background podcast episode downloads"
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val KEY_EPISODE_ID = "episode_id"
        private const val CHANNEL_ID = "clearcast_downloads"
        private const val NOTIF_BASE_ID = 4100

        fun uniqueWorkName(episodeId: Long): String = "download_episode_$episodeId"
    }
}
