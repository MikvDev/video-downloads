package dev.mikv.videodownloads

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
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
import android.view.ViewGroup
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
    private lateinit var previewButton: Button
    private lateinit var previewCard: LinearLayout
    private lateinit var previewImage: ImageView
    private lateinit var previewTitle: TextView
    private lateinit var previewMeta: TextView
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
            text = "Verificar atualizações"; isAllCaps=false; setTextColor(Color.rgb(45,19,95))
            background = GradientDrawable().apply { setColor(Color.rgb(197,197,211)); cornerRadius=dp(12).toFloat() }
            setOnClickListener { checkForUpdates() }
        }
        button = Button(this).apply {
            text = "Baixar vídeo"; isAllCaps=false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.rgb(236,41,56)); cornerRadius=dp(12).toFloat() }
            setOnClickListener { startDownload() }
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        status = TextView(this).apply { text = "Pronto" }

        setContentView(ScrollView(this).apply { addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(dp(20), dp(24), dp(20), dp(32))
            setBackgroundColor(Color.rgb(250,250,250))
            addView(TextView(this@MainActivity).apply { text = "VIDEO DOWNLOADS"; textSize=12f; setTextColor(Color.rgb(236,41,56)); typeface=Typeface.DEFAULT_BOLD })
            addView(TextView(this@MainActivity).apply { text = "Baixe com qualidade."; tag="display-title"; textSize=25f; setTextColor(Color.rgb(34,0,34)); typeface=Typeface.create("sans-serif-medium",Typeface.BOLD); setPadding(0,dp(12),0,dp(16)) })
            val inputCard = LinearLayout(this@MainActivity).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(16),dp(16),dp(16)); background=GradientDrawable().apply { setColor(Color.rgb(223,223,229)); cornerRadius=dp(16).toFloat() } }
            inputCard.addView(TextView(this@MainActivity).apply { text="LINK DO VÍDEO"; textSize=11f; setTextColor(Color.DKGRAY) })
            inputCard.addView(url)
            addView(inputCard, spaced())
            previewButton = Button(this@MainActivity).apply { text="Pré-visualizar vídeo"; isAllCaps=false; setTextColor(Color.rgb(45,19,95)); background=GradientDrawable().apply { setColor(Color.rgb(197,197,211)); cornerRadius=dp(12).toFloat() }; setOnClickListener { loadPreview() } }
            addView(previewButton, spaced())
            previewCard = LinearLayout(this@MainActivity).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE; setPadding(dp(16),dp(16),dp(16),dp(16)); background=GradientDrawable().apply { setColor(Color.rgb(223,223,229)); cornerRadius=dp(16).toFloat() } }
            previewImage = ImageView(this@MainActivity).apply { scaleType=ImageView.ScaleType.CENTER_CROP }
            previewCard.addView(previewImage, LinearLayout.LayoutParams(-1, dp(180)))
            previewTitle = TextView(this@MainActivity).apply { textSize=17f; setTextColor(Color.rgb(34,0,34)); typeface=Typeface.DEFAULT_BOLD; setPadding(0,dp(12),0,dp(4)) }
            previewMeta = TextView(this@MainActivity).apply { textSize=13f; setTextColor(Color.DKGRAY) }
            previewCard.addView(previewTitle); previewCard.addView(previewMeta)
            addView(previewCard, spaced())
            addView(TextView(this@MainActivity).apply { text = "Qualidade do vídeo"; textSize=12f; setTextColor(Color.DKGRAY); setPadding(0,dp(16),0,0) })
            addView(quality, spaced())
            addView(audio, spaced())
            addView(button, spaced())
            addView(updateButton, spaced())
            addView(bar, spaced())
            addView(status, spaced())
        }) })
        loadFonts(window.decorView)
        applyLinearTheme()
        readShared(intent)
        requestNotificationPermission()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(DownloadService.ACTION_PROGRESS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, RECEIVER_NOT_EXPORTED)
        else { @Suppress("DEPRECATION") registerReceiver(downloadReceiver, filter) }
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


    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun spaced(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) }

    // Apply available system sans-serif fonts safely; custom font assets can replace these
    // without making the screen dependent on a network request during startup.
    private fun loadFonts(root: View) {
        val bodyTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val headingTypeface = Typeface.create("sans-serif-medium", Typeface.BOLD)

        fun applyToView(view: View) {
            if (view is TextView) view.typeface = bodyTypeface
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    applyToView(view.getChildAt(index))
                }
            }
        }

        applyToView(root)
        root.findViewWithTag<TextView>("display-title")?.typeface = headingTypeface
    }


    // Linear-inspired dark visual system: near-black canvas, restrained surfaces,
    // muted secondary text, subtle borders and pill-shaped actions.
    private fun applyLinearTheme() {
        val canvas = Color.rgb(8, 9, 10)       // #08090a
        val foreground = Color.rgb(247, 248, 248) // #f7f8f8
        val muted = Color.rgb(138, 143, 152)   // #8a8f98
        val surface = Color.rgb(15, 16, 17)    // #0f1011
        val secondary = Color.rgb(21, 22, 22)  // #151616
        val border = Color.rgb(35, 37, 42)     // #23252a

        window.statusBarColor = canvas
        window.navigationBarColor = canvas
        window.decorView.setBackgroundColor(canvas)

        fun rounded(color: Int, radiusDp: Int, stroke: Int? = null) =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(radiusDp).toFloat()
                if (stroke != null) setStroke(dp(1), stroke)
            }

        fun style(view: View) {
            if (view is LinearLayout) view.setBackgroundColor(canvas)
            when (view) {
                is Button -> {
                    val primary = view === button
                    view.isAllCaps = false
                    view.textSize = 14f
                    view.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    view.setTextColor(if (primary) canvas else foreground)
                    view.background = rounded(if (primary) Color.rgb(229, 229, 230) else secondary, 999)
                    view.setPadding(dp(16), 0, dp(16), 0)
                    view.minHeight = dp(40)
                    view.elevation = 0f
                }
                is EditText -> {
                    view.setTextColor(foreground)
                    view.setHintTextColor(muted)
                    view.textSize = 15f
                    view.background = rounded(secondary, 8, border)
                    view.setPadding(dp(12), dp(12), dp(12), dp(12))
                }
                is CheckBox -> {
                    view.setTextColor(foreground)
                    view.textSize = 14f
                    view.buttonTintList = android.content.res.ColorStateList.valueOf(muted)
                }
                is TextView -> {
                    view.setTextColor(foreground)
                    if (view.textSize < 13f) view.setTextColor(muted)
                }
                is ProgressBar -> {
                    view.progressTintList = android.content.res.ColorStateList.valueOf(foreground)
                    view.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border)
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) style(view.getChildAt(index))
            }
        }

        style(window.decorView)
        url.setHint("Cole o link do vídeo")
        status.setTextColor(muted)
        previewMeta.setTextColor(muted)
        previewTitle.setTextColor(foreground)
        previewTitle.textSize = 16f
        previewCard.background = rounded(surface, 12, border)

        // Give the two content panels the same quiet surface treatment.
        fun stylePanels(view: View) {
            if (view is LinearLayout && view !== (window.decorView as? ViewGroup)) {
                val containsInput = (0 until view.childCount).any { view.getChildAt(it) === url }
                val containsPreview = (0 until view.childCount).any { view.getChildAt(it) === previewImage }
                if (containsInput || containsPreview) view.background = rounded(surface, 12, border)
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) stylePanels(view.getChildAt(index))
            }
        }
        stylePanels(window.decorView)
    }

    private fun loadPreview() {
        val linkValue = Regex("https?://\\S+").find(url.text)?.value
        if (linkValue == null) { status.text = "Cole um link válido primeiro."; return }
        previewButton.isEnabled = false
        previewButton.text = "Buscando informações…"
        Thread {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                val request = YoutubeDLRequest(linkValue).apply {
                    addOption("--dump-single-json"); addOption("--skip-download")
                    addOption("--no-playlist"); addOption("--no-warnings")
                }
                val info = JSONObject(YoutubeDL.getInstance().execute(request).out)
                val title = info.optString("title", "Vídeo encontrado")
                val uploader = info.optString("uploader", info.optString("channel", ""))
                val seconds = info.optDouble("duration", 0.0).toInt()
                val duration = if (seconds > 0) "%d:%02d".format(seconds/60, seconds%60) else ""
                var bitmap: android.graphics.Bitmap? = null
                val thumbnail = info.optString("thumbnail", "")
                if (thumbnail.startsWith("http")) try { URL(thumbnail).openStream().use { bitmap = BitmapFactory.decodeStream(it) } } catch (_: Exception) {}
                runOnUiThread {
                    previewTitle.text = title
                    previewMeta.text = listOf(uploader, duration).filter { it.isNotBlank() }.joinToString(" • ")
                    previewImage.setImageBitmap(bitmap)
                    previewCard.visibility = View.VISIBLE
                    status.text = "Prévia carregada."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Não foi possível carregar a prévia: " + (e.message ?: "erro desconhecido") }
            } finally {
                runOnUiThread { previewButton.isEnabled = true; previewButton.text = "Atualizar prévia" }
            }
        }.start()
    }

    private fun checkForUpdates() {
        updateButton.isEnabled = false
        status.text = "Verificando atualizações…"
        Thread {
            try {
                val connection = (URL("https://api.github.com/repos/MikvDev/video-downloads/releases").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 15000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "VideoDownloads-Android")
                }
                val releases = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                connection.disconnect()
                var release: JSONObject? = null
                var downloadUrl: String? = null
                for (i in 0 until releases.length()) {
                    val candidate = releases.getJSONObject(i)
                    if (candidate.optBoolean("draft") || candidate.optBoolean("prerelease")) continue
                    val assets = candidate.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        if (asset.optString("name") == "video-downloads.apk") {
                            release = candidate
                            downloadUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                    if (downloadUrl != null) break
                }
                if (release == null || downloadUrl.isNullOrBlank()) {
                    runOnUiThread { status.text = "Nenhuma atualização instalável publicada. A Release precisa conter video-downloads.apk." }
                    return@Thread
                }
                val latestTag = release.optString("tag_name").removePrefix("v")
                val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
                if (compareVersions(latestTag, currentVersion) <= 0) {
                    runOnUiThread { status.text = "Você já está na versão mais recente ($currentVersion)." }
                    return@Thread
                }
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


    private fun compareVersions(a: String, b: String): Int {
        val av = a.split(".").map { it.toIntOrNull() ?: 0 }
        val bv = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(av.size, bv.size)) {
            val diff = av.getOrElse(i) { 0 }.compareTo(bv.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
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
        url.text.clear()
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