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

    private lateinit var homeTab: Button
    private lateinit var downloadsTab: Button
    private lateinit var homeContent: LinearLayout
    private lateinit var downloadsContent: LinearLayout
    private lateinit var storageSummary: TextView
    private lateinit var storageProgress: ProgressBar

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        buildScreen()
        loadFonts(window.decorView)
        applyReferenceTheme()
        readShared(intent)
        requestNotificationPermission()
    }

    private fun buildScreen() {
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
            text = "↓  Baixar vídeo"; isAllCaps = false
            setOnClickListener { startDownload() }
        }
        updateButton = Button(this).apply {
            text = "Verificar atualizações"; isAllCaps = false
            setOnClickListener { checkForUpdates() }
        }
        previewButton = Button(this).apply {
            text = "Pré-visualizar vídeo"; isAllCaps = false
            setOnClickListener { loadPreview() }
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        status = TextView(this).apply { text = "Pronto" }
        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        previewImage = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        previewTitle = TextView(this).apply { textSize = 16f; typeface = Typeface.DEFAULT_BOLD }
        previewMeta = TextView(this).apply { textSize = 13f }
        previewCard.addView(previewImage, LinearLayout.LayoutParams(-1, dp(170)))
        previewCard.addView(previewTitle, spaced())
        previewCard.addView(previewMeta, spaced())

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(28))
            setBackgroundColor(Color.rgb(247, 248, 247))
        }
        val scroll = ScrollView(this).apply { clipToPadding = false; addView(page) }
        setContentView(scroll)

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val menu = TextView(this).apply {
            text = "☰"; textSize = 25f; gravity = android.view.Gravity.CENTER
            setTextColor(Color.rgb(30, 32, 31))
            background = pill(Color.WHITE, 999)
            setOnClickListener {
                PopupMenu(this@MainActivity, this).apply {
                    menu.add("Início").setOnMenuItemClickListener { showTab(false); true }
                    menu.add("Downloads").setOnMenuItemClickListener { showTab(true); true }
                    menu.add("Ajuda").setOnMenuItemClickListener { showHelp(); true }
                }.show()
            }
        }
        toolbar.addView(menu, LinearLayout.LayoutParams(dp(48), dp(48)))
        val brand = TextView(this).apply {
            text = "VIDEO DOWNLOADS"; textSize = 12f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(235, 75, 39))
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        toolbar.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        val flame = TextView(this).apply {
            text = "♨"; textSize = 23f; gravity = android.view.Gravity.CENTER
            setTextColor(Color.rgb(235, 75, 39)); background = pill(Color.WHITE, 999)
        }
        toolbar.addView(flame, LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(toolbar)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = pill(Color.WHITE, 999)
        }
        homeTab = tabButton("Home")
        downloadsTab = tabButton("Downloads")
        tabs.addView(homeTab, LinearLayout.LayoutParams(0, dp(48), 1f))
        tabs.addView(downloadsTab, LinearLayout.LayoutParams(0, dp(48), 1f))
        page.addView(tabs, spaced())

        homeContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        downloadsContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        page.addView(homeContent, spaced())
        page.addView(downloadsContent, spaced())

        val inputCard = card()
        inputCard.addView(TextView(this).apply {
            text = "Cole o link do vídeo"; textSize = 13f; setTextColor(Color.rgb(105, 108, 108))
        })
        inputCard.addView(url, spaced())
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val paste = Button(this).apply {
            text = "▣  Colar link"; isAllCaps = false
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = clipboard.primaryClip
                if (clip != null && clip.itemCount > 0) url.setText(clip.getItemAt(0).coerceToText(this@MainActivity))
                else status.text = "A área de transferência está vazia."
            }
        }
        actions.addView(paste, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) })
        actions.addView(button, LinearLayout.LayoutParams(0, dp(46), 1f))
        inputCard.addView(actions, spaced())
        homeContent.addView(inputCard)

        homeContent.addView(previewButton, spaced())
        homeContent.addView(previewCard, spaced())
        homeContent.addView(sectionTitle("Qualidade"))
        homeContent.addView(quality, spaced())
        homeContent.addView(audio, spaced())
        homeContent.addView(bar, spaced())
        homeContent.addView(status, spaced())
        homeContent.addView(sectionTitle("Ações rápidas"), spaced())
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val browser = quickCard("◎", "Abrir navegador") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
        }
        val help = quickCard("?", "Como baixar") { showHelp() }
        quick.addView(browser, LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginEnd = dp(8) })
        quick.addView(help, LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginStart = dp(8) })
        homeContent.addView(quick, spaced())
        homeContent.addView(updateButton, spaced())

        downloadsContent.addView(sectionTitle("Armazenamento"))
        val storageCard = card()
        storageSummary = TextView(this).apply { textSize = 14f }
        storageProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        storageCard.addView(storageSummary)
        storageCard.addView(storageProgress, spaced())
        downloadsContent.addView(storageCard, spaced())
        downloadsContent.addView(sectionTitle("Arquivos baixados"), spaced())
        refreshDownloads()
        homeTab.setOnClickListener { showTab(false) }
        downloadsTab.setOnClickListener { showTab(true) }
        updateStorage()
    }

    private fun tabButton(label: String) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 14f
        background = pill(Color.TRANSPARENT, 999)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = pill(Color.WHITE, 20)
    }

    private fun sectionTitle(label: String) = TextView(this).apply {
        text = label; textSize = 17f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(28, 30, 30)); setPadding(0, dp(18), 0, dp(4))
    }

    private fun quickCard(symbol: String, label: String, action: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER
        background = pill(Color.WHITE, 18); setOnClickListener { action() }
        addView(TextView(this@MainActivity).apply {
            text = symbol; textSize = 27f; gravity = android.view.Gravity.CENTER
            setTextColor(Color.rgb(235, 75, 39))
        })
        addView(TextView(this@MainActivity).apply {
            text = label; textSize = 12f; gravity = android.view.Gravity.CENTER
            setTextColor(Color.rgb(45, 47, 47)); setPadding(0, dp(8), 0, 0)
        })
    }

    private fun pill(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun showTab(downloads: Boolean) {
        homeContent.visibility = if (downloads) View.GONE else View.VISIBLE
        downloadsContent.visibility = if (downloads) View.VISIBLE else View.GONE
        homeTab.background = pill(if (!downloads) Color.rgb(242, 243, 242) else Color.TRANSPARENT, 999)
        downloadsTab.background = pill(if (downloads) Color.rgb(242, 243, 242) else Color.TRANSPARENT, 999)
        if (downloads) refreshDownloads()
    }

    private fun showHelp() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Como baixar")
            .setMessage("1. Cole o link do vídeo.\n2. Escolha a qualidade ou somente áudio.\n3. Toque em Baixar vídeo.\n\nO download continua em segundo plano e o arquivo é salvo na pasta Downloads.")
            .setPositiveButton("Entendi", null).show()
    }

    private fun updateStorage() {
        try {
            val stat = android.os.StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0)
            val percent = if (total > 0) (used * 100 / total).toInt() else 0
            storageSummary.text = "${formatBytes(used)} usados de ${formatBytes(total)}   •   ${percent}%"
            storageProgress.progress = percent
        } catch (_: Exception) {
            storageSummary.text = "Armazenamento indisponível"
        }
    }

    private fun refreshDownloads() {
        if (!::downloadsContent.isInitialized) return
        // A lista usa os arquivos reais da coleção Downloads do Android.
        val keep = downloadsContent.childCount
        while (downloadsContent.childCount > 3) downloadsContent.removeViewAt(downloadsContent.childCount - 1)
        try {
            val projection = arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, android.provider.MediaStore.MediaColumns.SIZE, android.provider.MediaStore.MediaColumns.DATE_ADDED)
            val sort = "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC"
            contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.SIZE)
                var count = 0
                while (cursor.moveToNext() && count < 30) {
                    val name = cursor.getString(nameIndex) ?: continue
                    val size = cursor.getLong(sizeIndex)
                    val item = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(13), dp(14), dp(13))
                        background = pill(Color.WHITE, 16)
                    }
                    item.addView(TextView(this).apply { text = name; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(35, 37, 37)) })
                    item.addView(TextView(this).apply { text = formatBytes(size); textSize = 12f; setTextColor(Color.GRAY); setPadding(0, dp(5), 0, 0) })
                    downloadsContent.addView(item, spaced())
                    count++
                }
                if (count == 0) downloadsContent.addView(TextView(this).apply {
                    text = "Seus arquivos baixados aparecerão aqui."; textSize = 14f
                    setTextColor(Color.GRAY); setPadding(0, dp(12), 0, dp(12))
                }, spaced())
            }
        } catch (_: Exception) {
            downloadsContent.addView(TextView(this).apply {
                text = "Não foi possível carregar os arquivos."; setTextColor(Color.GRAY)
            }, spaced())
        }
        updateStorage()
    }

    private fun applyReferenceTheme() {
        val background = Color.rgb(247, 248, 247)
        val foreground = Color.rgb(28, 30, 30)
        val muted = Color.rgb(112, 115, 115)
        val orange = Color.rgb(239, 79, 39)
        window.statusBarColor = background
        window.navigationBarColor = background
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.setBackgroundColor(background)
        fun style(view: View) {
            when (view) {
                is Button -> {
                    view.isAllCaps = false; view.textSize = 14f
                    val primary = view === button
                    view.setTextColor(if (primary) Color.WHITE else foreground)
                    view.background = pill(if (primary) Color.BLACK else Color.rgb(245, 246, 245), 999)
                    view.minHeight = dp(44); view.elevation = 0f
                }
                is EditText -> {
                    view.setTextColor(foreground); view.setHintTextColor(muted)
                    view.textSize = 14f; view.background = pill(Color.rgb(250, 250, 250), 999)
                    view.setPadding(dp(14), dp(12), dp(14), dp(12))
                }
                is CheckBox -> {
                    view.setTextColor(foreground)
                    view.buttonTintList = android.content.res.ColorStateList.valueOf(orange)
                }
                is TextView -> {
                    if (view !is Button) view.setTextColor(if (view.textSize <= 13f) muted else foreground)
                }
                is ProgressBar -> {
                    view.progressTintList = android.content.res.ColorStateList.valueOf(orange)
                    view.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(235, 236, 235))
                }
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) style(view.getChildAt(i))
        }
        style(window.decorView)
        previewCard.background = pill(Color.WHITE, 18)
        previewTitle.setTextColor(foreground)
        previewMeta.setTextColor(muted)
        status.setTextColor(muted)
        updateButton.setTextColor(foreground)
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