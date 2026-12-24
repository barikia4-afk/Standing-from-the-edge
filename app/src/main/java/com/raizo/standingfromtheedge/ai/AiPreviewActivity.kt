package com.raizo.standingfromtheedge.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.accessibility.EdgeAccessibilityService
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemeResources

/**
 * Reads screen text only after the user tapped an AI slice, shows it for review,
 * and sends it to the configured OpenAI-compatible endpoint only after an
 * explicit tap on Send. Password fields are skipped by the Accessibility reader.
 */
class AiPreviewActivity : Activity() {
    private lateinit var store: SettingsStore
    private var actionId: String = Actions.AI_ASSISTANT

    override fun onCreate(savedInstanceState: Bundle?) {
        store = SettingsStore.get()
        setTheme(ThemeResources.forPreset(store.settings.themePreset))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_preview)

        actionId = intent.getStringExtra(EXTRA_ACTION) ?: Actions.AI_ASSISTANT
        if (!AiClient.isConfigured(store)) {
            Toast.makeText(this, R.string.ai_config_missing, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val textPreview = findViewById<EditText>(R.id.aiTextPreview)
        val prompt = findViewById<EditText>(R.id.aiPrompt)
        val language = findViewById<EditText>(R.id.aiLanguage)
        val send = findViewById<Button>(R.id.aiSend)
        val progress = findViewById<ProgressBar>(R.id.aiProgress)
        val reply = findViewById<TextView>(R.id.aiReply)

        val screenText = runCatching { EdgeAccessibilityService.instance?.readScreenText() }
            .getOrNull().orEmpty()
        textPreview.setText(screenText.ifEmpty { "No readable screen text found. Edit this field to supply text." })

        language.setText(store.settings.keyboardLanguage.ifBlank { "English" })
        prompt.setText(when (actionId) {
            Actions.AI_ASK_PAGE -> "Explain what is on this screen, briefly."
            Actions.AI_TRANSLATE -> "Translate the following text accurately:"
            else -> "Help me with the following screen text:"
        })

        send.setOnClickListener {
            val instruction = prompt.text.toString().trim()
            val content = instruction + "\n\n" + textPreview.text.toString().trim()
            if (content.isBlank()) {
                Toast.makeText(this, "Enter a prompt or some text first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val finalInstruction = if (actionId == Actions.AI_TRANSLATE) {
                "$instruction ${language.text.toString().trim().ifBlank { "English" }}"
            } else instruction
            val finalContent = if (actionId == Actions.AI_TRANSLATE) {
                textPreview.text.toString().trim()
            } else content

            send.isEnabled = false
            progress.visibility = View.VISIBLE
            AiClient.send(store, finalInstruction, finalContent) { result ->
                progress.visibility = View.GONE
                send.isEnabled = true
                reply.text = result.getOrElse { "Request failed: ${it.message}" }
            }
        }
        findViewById<Button>(R.id.aiCancel).setOnClickListener { finish() }
    }

    companion object {
        const val EXTRA_ACTION = "ai_action"

        fun launchFromOverlay(context: android.content.Context, actionId: String) {
            val intent = Intent(context, AiPreviewActivity::class.java)
                .putExtra(EXTRA_ACTION, actionId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
