package dev.mikv.videodownloads

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.*
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var url: EditText
    private lateinit var audio: CheckBox
    private lateinit var button: Button
    private lateinit var bar: ProgressBar
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        url = EditText(this).apply { hint = "Cole o link do vídeo"; setSingleLine() }
        audio = CheckBox(this).apply { text = "Somente áudio (MP3)" }
        button = Button(this).apply { text = "Baixar"; isEnabled = false; setOnClickListener { download() } }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        status = TextView(this).apply { text = "Preparando…" }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            listOf(url, audio, button, bar, status).forEach { addView(it) }
        })
        readShared(intent)
        thread {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
                // o YouTube muda com frequência: atualiza o yt-dlp; se falhar, usa o embutido
                runCatching { YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE) }
                ui { button.isEnabled = true; status.text = "Pronto" }
            } catch (e: Exception) {
                ui { status.text = "Erro ao iniciar: ${e.message}" }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readShared(intent)
    }

    private fun readShared(intent: Intent) {
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { url.setText(it) }
    }

    private fun ui(block: () -> Unit) = runOnUiThread(block)

    private fun download() {
        val link = Regex("https?://\\S+").find(url.text)?.value
        if (link == null) { status.text = "Link inválido"; return }
        val mp3 = audio.isChecked
        button.isEnabled = false
        bar.progress = 0
        status.text = "Baixando…"
        thread {
            val dir = File(cacheDir, "dl").apply { deleteRecursively(); mkdirs() }
            try {
                val request = YoutubeDLRequest(link).apply {
                    addOption("--no-playlist")
                    addOption("-o", "${dir.absolutePath}/%(title).80s.%(ext)s")
                    if (mp3) {
                        addOption("-x")
                        addOption("--audio-format", "mp3")
                    } else {
                        addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
                        addOption("--merge-output-format", "mp4")
                    }
                }
                YoutubeDL.getInstance().execute(request, "download") { p, _, _ ->
                    ui { bar.progress = p.toInt() }
                }
                val files = dir.listFiles().orEmpty()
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

    private fun save(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("não foi possível salvar")
        contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }
}
