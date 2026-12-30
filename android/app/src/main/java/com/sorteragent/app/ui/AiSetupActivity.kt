package com.sorteragent.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.sorteragent.app.data.Prefs

/** Step-by-step guide to get a free Gemini API key, plus a custom OpenAI-compatible endpoint and key. Keys stay on the phone. */
class AiSetupActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pr = Prefs(this)
        val ui = Ui(this)
        ui.title("Connect AI for unsorted items")
        ui.card {
            h("Free Gemini API key")
            p("1. Tap \"Open Google AI Studio\" below and sign in with your Google account.")
            p("2. Tap \"Create API key\". If asked, choose or create a project.")
            p("3. Tap the copy icon next to the new key.")
            p("4. Come back here and paste the key into the box.")
            p("5. Tap \"Save and check\". The key is stored only on this phone and is never written to logs or reports.", 13f)
            button("Open Google AI Studio", outlined = true) {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }
                catch (e: Exception) { Toast.makeText(this@AiSetupActivity, "No browser found. Open aistudio.google.com/apikey yourself.", Toast.LENGTH_LONG).show() }
            }
            val key: EditText = edit("Paste Gemini API key", pr.geminiKey, password = true)
            button("Save and check") {
                val k = key.text.toString().trim()
                if (k.isEmpty()) { Toast.makeText(this@AiSetupActivity, "Paste the key first.", Toast.LENGTH_LONG).show(); return@button }
                pr.geminiKey = k; pr.aiProvider = "gemini"; if (pr.aiMode == "off") pr.aiMode = "ask"
                Toast.makeText(this@AiSetupActivity, "Gemini key saved.", Toast.LENGTH_LONG).show(); finish()
            }
        }
        ui.card {
            h("Custom API (OpenAI-compatible)")
            p("Any service that uses the OpenAI chat format: enter its base URL (https), your key and the model name.", 13f)
            val base = edit("Base URL, e.g. https://api.openai.com/v1", pr.customBase)
            val ckey = edit("API key", pr.customKey, password = true)
            val model = edit("Model, e.g. gpt-4o-mini", pr.customModel)
            button("Save custom API") {
                pr.customBase = base.text.toString(); pr.customKey = ckey.text.toString(); pr.customModel = model.text.toString()
                if (!pr.customReady) { Toast.makeText(this@AiSetupActivity, "Need an https base URL, a key and a model name.", Toast.LENGTH_LONG).show(); return@button }
                pr.aiProvider = "custom"; if (pr.aiMode == "off") pr.aiMode = "ask"
                Toast.makeText(this@AiSetupActivity, "Custom API saved.", Toast.LENGTH_LONG).show(); finish()
            }
        }
        if (pr.geminiKey.isNotBlank() || pr.customKey.isNotBlank()) ui.button("Remove saved keys", outlined = true) {
            pr.geminiKey = ""; pr.customKey = ""; pr.aiMode = "off"
            Toast.makeText(this@AiSetupActivity, "Keys removed.", Toast.LENGTH_LONG).show(); finish()
        }
        ui.show()
    }
}
