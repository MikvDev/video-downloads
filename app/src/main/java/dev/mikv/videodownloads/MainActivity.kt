package dev.mikv.videodownloads

import android.Manifest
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