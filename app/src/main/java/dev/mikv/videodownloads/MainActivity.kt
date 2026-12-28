package dev.mikv.videodownloads

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.*
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var url: EditText
    private lateinit var audio: CheckBox
    private lateinit var quality: Spinner
    private lateinit var button: Button
    private lateinit var bar: ProgressBar
    private lateinit var status: TextView

    private val qualityOptions = listOf(
        "Melhor qualidade disponível",
        "Até 1080p",
        "Até 720p",
        "Até 480p"
    )

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)

        url = EditText(this).apply {
            hint = "Cole o link do vídeo"
            setSingleLine()
        }

        quality = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_item,
                qualityOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }

        audio = CheckBox(this).apply {
            text = "Somente áudio (MP3)"
            setOnCheckedChangeListener { _, checked -> quality.isEnabled = !checked }
        }

        button = Button(this).apply {
            text = "Baixar"
            isEnabled = false
            setOnClickListener { download() }
        }

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
        }
        status = TextView(this).apply { text = "Preparando…" }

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

        thread {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
                // Atualiza o yt-dlp; se a atualização falhar, usa a versão incluída.
                runCatching {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        applicationContext,
                        YoutubeDL.UpdateChannel.STABLE
                    )
                }
                ui {
                    button.isEnabled = true
                    status.text = "Pronto"
                }
            } catch (e: Exception) {
                ui { status.text = "Erro ao iniciar: ${e.message}" }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShared(intent)
    }

    private fun readShared(intent: Intent) {
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { url.setText(it) }
    }

    private fun ui(block: () -> Unit) = runOnUiThread(block)

    private fun formatForQuality(position: Int): String = when (position) {
        1 -> "bestvideo[height<=1080]+bestaudio/best[height<=1080]"
        2 -> "bestvideo[height<=720]+bestaudio/best[height<=720]"
        3 -> "bestvideo[height<=480]+bestaudio/best[height<=480]"
        else -> "bestvideo+bestaudio/best"
    }

    private fun download() {
        val link = Regex("https?://\\S+").find(url.text)?.value
        if (link == null) {
            status.text = "Link inválido"
            return
        }

        val mp3 = audio.isChecked
        val selectedFormat = formatForQuality(quality.selectedItemPosition)

        button.isEnabled = false
        bar.progress = 0
        status.text = "Baixando…"

        thread {
            val dir = File(cacheDir, "dl").apply {
                deleteRecursively()
                mkdirs()
            }

            try {
                val request = YoutubeDLRequest(link).apply {
                    addOption("--no-playlist")
                    addOption("-o", "${dir.absolutePath}/%(title).80s.%(ext)s")

                    if (mp3) {
                        addOption("-x")
                        addOption("--audio-format", "mp3")
                        addOption("--audio-quality", "0")
                    } else {
                        // Seleciona vídeo e áudio separadamente para permitir a melhor resolução
                        // e os melhores codecs disponíveis; o FFmpeg faz a junção quando necessário.
                        addOption("-f", selectedFormat)
                    }
                }

                YoutubeDL.getInstance().execute(request, "download") { progress, _, _ ->
                    // Soma também os arquivos temporários (.part) enquanto o yt-dlp baixa.
                    val downloadedBytes = dir.walkTopDown()
                        .filter { it.isFile }
                        .sumOf { it.length() }
                    val percentage = progress.toInt().coerceIn(0, 100)
                    ui {
                        bar.progress = percentage
                        status.text = "Baixado: ${formatBytes(downloadedBytes)} • $percentage%"
                    }
                }

                val files = dir.listFiles().orEmpty().filter { it.isFile }
                check(files.isNotEmpty()) { "nenhum arquivo gerado" }
                files.forEach { save(it) }

                ui { status.text = "Salvo em Downloads" }
            } catch (e: Exception) {
                ui { status.text = "Erro: ${e.message}" }
            } finally {
                dir.deleteRecursively()
                ui { button.isEnabled = true }
            }
        }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) {
            String.format("%.2f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb)
        }
    }

    private fun save(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }

        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("não foi possível salvar")

        contentResolver.openOutputStream(uri)!!.use { output ->
            file.inputStream().use { input -> input.copyTo(output) }
        }
    }
}
