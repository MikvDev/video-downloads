package dev.mikv.videodownloads

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class DownloadService : Service() {
    companion object {
        const val ACTION_PROGRESS = "dev.mikv.videodownloads.DOWNLOAD_PROGRESS"
        const val EXTRA_URL = "url"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_FINISHED = "finished"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 42
    }

    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Progresso dos downloads" }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val link = intent?.getStringExtra(EXTRA_URL)
        if (link.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val notification = buildNotification("Preparando download…", 0, false)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val audio = intent.getBooleanExtra(EXTRA_AUDIO, false)
        val quality = intent.getIntExtra(EXTRA_QUALITY, 0)
        thread(name = "media-download") { runDownload(link, audio, quality, startId) }
        return START_NOT_STICKY
    }

    private fun runDownload(link: String, audio: Boolean, quality: Int, startId: Int) {
        val dir = File(cacheDir, "dl-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            YoutubeDL.getInstance().init(applicationContext)
            FFmpeg.getInstance().init(applicationContext)
            val format = when (quality) {
                1 -> "bestvideo[height<=1080]+bestaudio/best[height<=1080]"
                2 -> "bestvideo[height<=720]+bestaudio/best[height<=720]"
                3 -> "bestvideo[height<=480]+bestaudio/best[height<=480]"
                else -> "bestvideo+bestaudio/best"
            }
            val request = YoutubeDLRequest(link).apply {
                addOption("--no-playlist")
                // Prioriza resolução e FPS; em empate, prefere H.264 para melhor compatibilidade
                // com decodificação por hardware em celulares Android.
                addOption("--format-sort", "res,fps,+codec:avc:m4a")
                addOption("-o", "${dir.absolutePath}/%(title).80s.%(ext)s")
                if (audio) {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("--audio-quality", "0")
                } else addOption("-f", format)
            }
            YoutubeDL.getInstance().execute(request, "download") { progress, _, _ ->
                val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                val percent = progress.toInt().coerceIn(0, 100)
                val message = "Baixado: ${formatBytes(bytes)} • $percent%"
                updateProgress(percent, message, false)
            }
            val files = dir.listFiles().orEmpty().filter { it.isFile }
            check(files.isNotEmpty()) { "Nenhum arquivo gerado" }
            files.forEach { saveToDownloads(it) }
            updateProgress(100, "Download concluído • salvo em Downloads", true)
        } catch (e: Exception) {
            updateProgress(0, "Falha no download: ${e.message ?: "erro desconhecido"}", true)
        } finally {
            dir.deleteRecursively()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    private fun updateProgress(progress: Int, message: String, finished: Boolean) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(message, progress, finished))
        sendBroadcast(Intent(ACTION_PROGRESS).setPackage(packageName).apply {
            putExtra(EXTRA_PROGRESS, progress)
            putExtra(EXTRA_MESSAGE, message)
            putExtra(EXTRA_FINISHED, finished)
        })
    }

    private fun buildNotification(message: String, progress: Int, finished: Boolean): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (finished) "Video Downloads" else "Download em andamento")
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .setOngoing(!finished)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (!finished) builder.setProgress(100, progress, false)
        return builder.build()
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0)
        else String.format("%.1f MB", mb)
    }

    private fun saveToDownloads(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Não foi possível criar o arquivo em Downloads")
        try {
            contentResolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Não foi possível gravar o arquivo")
            contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }, null, null)
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}