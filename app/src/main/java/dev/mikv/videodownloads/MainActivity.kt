package dev.mikv.videodownloads

import android.Manifest
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.FileOutputStream
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private lateinit var url: EditText
    private lateinit var audio: CheckBox
    private lateinit var quality: Spinner
    private lateinit var button: Button
    private lateinit var bar: ProgressBar
    private lateinit var status: TextView
    private lateinit var updateButton: Button
    private var pendingApk: java.io.File? = null
    private var receiverRegistered = false

    private val qualityOptions = listOf(
        "Melhor qualidade disponível",
        "Até 1080p",
        "Até 720p",
        "Até 480p"
    )

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadService.ACTION_PROGRESS) return
            val progress = intent.getIntExtra(DownloadService.EXTRA_PROGRESS, 0)
            val message = intent.getStringExtra(DownloadService.EXTRA_MESSAGE) ?: "Baixando…"
            bar.progress = progress.coerceIn(0, 100)
            status.text = message
            button.isEnabled = intent.getBooleanExtra(DownloadService.EXTRA_FINISHED, false)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        url = EditText(this).apply { hint = "Cole o link do vídeo"; setSingleLine() }
        quality = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, qualityOptions)
                .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }
        audio = CheckBox(this).apply {
            text = "Somente áudio (MP3)"
            setOnCheckedChangeListener { _, checked -> quality.isEnabled = !checked }
        }
        updateButton = Button(this).apply {
            text = "Verificar atualizações"
            setOnClickListener { checkForUpdates() }
        }
        button = Button(this).apply {
            text = "Baixar"
            setOnClickListener { startDownload() }
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        status = TextView(this).apply { text = "Pronto" }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(url)
            addView(TextView(this@MainActivity).apply { text = "Qualidade do vídeo" })
            addView(quality)
            addView(audio)
            addView(button)
            addView(updateButton)
            addView(bar)
            addView(status)
        })
        readShared(intent)
        requestNotificationPermission()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(DownloadService.ACTION_PROGRESS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(downloadReceiver, filter)
        receiverRegistered = true
    }

    override fun onStop() {
        if (receiverRegistered) {
            unregisterReceiver(downloadReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val apk = pendingApk
        if (apk != null && packageManager.canRequestPackageInstalls()) {
            pendingApk = null
            installApk(apk)
        }
    }

    private fun checkForUpdates() {
        updateButton.isEnabled = false
        status.text = "Verificando atualizações…"
        Thread {
            try {
                val connection = (URL("https://api.github.com/repos/MikvDev/video-downloads/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "VideoDownloads-Android")
                }
                val releaseText = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val release = JSONObject(releaseText)
                val latestTag = release.optString("tag_name").removePrefix("v")
                val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
                val latestParts = latestTag.split(".").map { it.toIntOrNull() ?: 0 }
                val currentParts = currentVersion.split(".").map { it.toIntOrNull() ?: 0 }
                val newer = (0 until maxOf(latestParts.size, currentParts.size)).firstNotNullOfOrNull { i ->
                    val latest = latestParts.getOrElse(i) { 0 }
                    val current = currentParts.getOrElse(i) { 0 }
                    if (latest != current) latest > current else null
                } ?: false
                if (!newer) {
                    runOnUiThread { status.text = "Você já está na versão mais recente ($currentVersion)." }
                    return@Thread
                }
                val assets = release.getJSONArray("assets")
                var downloadUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name") == "video-downloads.apk") {
                        downloadUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                if (downloadUrl.isNullOrBlank()) error("APK não encontrado na publicação.")
                runOnUiThread { status.text = "Nova versão $latestTag encontrada. Baixando…" }
                val apkConnection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                val apk = java.io.File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "video-downloads-update.apk")
                apk.parentFile?.mkdirs()
                val total = apkConnection.contentLength
                apkConnection.inputStream.use { input ->
                    FileOutputStream(apk).use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            downloaded += count
                            if (total > 0) {
                                val percent = (downloaded * 100 / total).toInt()
                                runOnUiThread {
                                    bar.progress = percent
                                    status.text = "Atualização: $percent% (${formatBytes(downloaded)})"
                                }
                            }
                        }
                    }
                }
                apkConnection.disconnect()
                runOnUiThread {
                    bar.progress = 100
                    status.text = "Download da atualização concluído."
                    installApk(apk)
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Não foi possível atualizar: ${e.message}" }
            } finally {
                runOnUiThread { updateButton.isEnabled = true }
            }
        }.start()
    }

    private fun installApk(apk: java.io.File) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            pendingApk = apk
            status.text = "Permita instalar apps desta fonte e volte ao aplicativo."
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(installIntent)
            status.text = "Confirme a instalação no Android."
        } catch (e: Exception) {
            status.text = "Falha ao abrir instalador: ${e.message}"
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShared(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0)
        else String.format("%.1f MB", mb)
    }

    private fun readShared(intent: Intent) {
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { url.setText(it) }
    }

    private fun startDownload() {
        val link = Regex("https?://\\S+").find(url.text)?.value
        if (link == null) {
            status.text = "Link inválido"
            return
        }
        button.isEnabled = false
        bar.progress = 0
        status.text = "Iniciando download…"
        val serviceIntent = Intent(this, DownloadService::class.java).apply {
            putExtra(DownloadService.EXTRA_URL, link)
            putExtra(DownloadService.EXTRA_AUDIO, audio.isChecked)
            putExtra(DownloadService.EXTRA_QUALITY, quality.selectedItemPosition)
        }
        try {
            ContextCompat.startForegroundService(this, serviceIntent)
        } catch (e: Exception) {
            button.isEnabled = true
            status.text = "Não foi possível iniciar: ${e.message}"
        }
    }
}