package app.subtext

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/** Receives a chat screenshot or copied text from the share sheet and loads it for the keyboard. */
class ShareActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val label = TextView(this).apply {
            text = "Reading the chat…"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }
        setContentView(label)

        if (intent?.action != Intent.ACTION_SEND) { finish(); return }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)

        if (uri == null) {
            if (text.isNullOrBlank()) { done("Nothing to read."); return }
            Store.setManual(this, text)
            done("Chat loaded. Open the Subtext keyboard and tap Reply.")
            return
        }

        val p = Store.provider(this)
        val key = Store.key(this)
        val model = Store.model(this)
        if (key.isEmpty() || model.isEmpty()) { done("Add your " + p.label + " key and model in the Subtext app first."); return }
        val send = {
        io.execute {
            val msg = try {
                val out = Llm.askText(p, key, model, null, Prompts.TRANSCRIBE, Llm.Image(encode(uri)), 1500).trim()
                Store.addUsage(this, p, model, Llm.lastIn, Llm.lastOut)
                if (ChatParse.fromText(out).lines.isEmpty()) "No messages found in the screenshot."
                else { Store.setManual(this, out); "Chat loaded. Open the Subtext keyboard and tap Reply." }
            } catch (e: Exception) {
                e.message ?: "Reading the screenshot failed."
            }
            runOnUiThread { done(msg) }
        }
        }
        if (BuildConfig.PLAY_STORE) {
            label.text = "Screenshot selected. Nothing has been sent."
            AlertDialog.Builder(this)
                .setTitle("Send screenshot to " + p.label + "?")
                .setMessage("The selected image will be sent to " + p.label + " using your configured AI key to read chat text. Their retention, processing and billing terms apply. Continue only if you have permission to share this image.")
                .setPositiveButton("Send to AI") { _, _ -> PlayShareConsent.run(true, send) }
                .setNegativeButton("Cancel") { _, _ -> PlayShareConsent.run(false, send); finish() }
                .setOnCancelListener { finish() }
                .show()
        } else send()
    }

    private fun encode(uri: Uri): String {
        val src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IllegalStateException("Reading the image failed.")
        val long = maxOf(src.width, src.height)
        val scale = if (long > 1500) 1500f / long else 1f
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos)
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    private fun done(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }
}
