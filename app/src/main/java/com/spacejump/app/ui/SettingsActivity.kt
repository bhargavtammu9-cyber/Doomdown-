package com.spacejump.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.spacejump.app.BuildConfig
import com.spacejump.app.R
import com.spacejump.app.data.AppSettings
import com.spacejump.app.data.SecretStore
import com.spacejump.app.service.SessionBus

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var secrets: SecretStore
    private lateinit var setupRows: LinearLayout
    private lateinit var modelRows: LinearLayout
    private lateinit var helpRows: LinearLayout

    private lateinit var voiceRows: LinearLayout
    private lateinit var phoneRows: LinearLayout

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast("Without the microphone DOOMDOWN can't hear you. You can allow it in App info.")
        render()
    }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settings = AppSettings(this)
        secrets = SecretStore(this)
        setupRows = findViewById(R.id.setup_rows)
        voiceRows = findViewById(R.id.voice_rows)
        modelRows = findViewById(R.id.model_rows)
        phoneRows = findViewById(R.id.phone_rows)
        helpRows = findViewById(R.id.help_rows)
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        findViewById<TextView>(R.id.version).text = "DOOMDOWN ${BuildConfig.VERSION_NAME}"
    }

    override fun onStart() {
        super.onStart()
        SessionBus.appVisible.value = true
    }

    override fun onStop() {
        SessionBus.appVisible.value = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        setupRows.removeAllViews()
        val accessibility = Setup.accessibilityOn()
        val mic = Setup.micAllowed(this)
        val notifications = Setup.notificationsAllowed(this)
        val stuck = Setup.accessibilityStuck(this)
        setupRows.addView(row("Accessibility", if (accessibility) "On" else if (stuck) "Not working \u00B7 Fix" else "Turn on", done = accessibility) {
            if (stuck) explainStuck() else startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        setupRows.addView(row("Microphone", if (mic) "Allowed" else "Allow", done = mic) {
            if (mic) openAppSettings() else askMic.launch(Manifest.permission.RECORD_AUDIO)
        })
        setupRows.addView(row("Notifications", if (notifications) "Allowed" else "Allow", done = notifications) {
            if (notifications || android.os.Build.VERSION.SDK_INT < 33) openNotificationSettings()
            else askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        })

        voiceRows.removeAllViews()
        voiceRows.addView(row("Speech language", Names.language(settings.language)) { pickLanguage() })
        voiceRows.addView(row("Wake phrase", settings.wakePhrase) { editWakePhrase() })
        voiceRows.addView(row("Offline speech", offlineSpeech()) { explainOfflineSpeech() })

        modelRows.removeAllViews()
        val key = secrets.openRouterKey
        val aiOn = settings.aiEnabled && key.isNotBlank()
        modelRows.addView(row("AI assistant", if (aiOn) "On \u00B7 paid" else if (settings.aiEnabled) "On \u00B7 needs a key" else "Off \u00B7 free") { toggleAi() })
        modelRows.addView(row("OpenRouter key", if (key.isBlank()) "Not set" else "Saved \u00B7 \u2026${key.takeLast(4)}") { editKey() })
        if (settings.aiEnabled) {
            modelRows.addView(row("Main model", Names.model(settings.primaryModel)) { pickModel(main = true) })
            modelRows.addView(row("Backup model", Names.model(settings.fallbackModel)) { pickModel(main = false) })
        }

        phoneRows.removeAllViews()
        val power = getSystemService(android.os.PowerManager::class.java)
        val unrestricted = power?.isIgnoringBatteryOptimizations(packageName) == true
        phoneRows.addView(row("Battery", if (unrestricted) "Unrestricted" else "Optimized", done = unrestricted) { explainBattery() })
        phoneRows.addView(row("Background & autostart", "Open") { openAutostart() })

        helpRows.removeAllViews()
        helpRows.addView(row("Permissions and privacy", "How they're used") { explainPermissions() })
        helpRows.addView(row("Session log", "Recent activity") { showLog() })
        val crash = com.spacejump.app.DoomdownApp.crashFile(this)
        if (crash.exists()) helpRows.addView(row("Last crash", "View and copy") { showCrash() })
    }

    private fun toggleAi() {
        if (settings.aiEnabled) {
            settings.aiEnabled = false
            toast("AI assistant off. Phone commands still work, free.")
            render()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Turn on the AI assistant?")
            .setMessage(
                "Phone commands (open apps, back, home, scroll, stop) never use the AI.\n\n" +
                    "With the AI on, questions and complex tasks are sent to OpenRouter with the current screen. " +
                    "Each request costs credits on your OpenRouter account, and needs internet. Requests are limited " +
                    "to a few a minute, and failed requests are not retried.\n\nTakes effect the next time listening starts."
            )
            .setPositiveButton("Turn on") { _, _ ->
                settings.aiEnabled = true
                if (secrets.openRouterKey.isBlank()) editKey() else render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun offlineSpeech(): String {
        val available = android.os.Build.VERSION.SDK_INT >= 31 &&
            android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        return if (available) "Available" else "Not on this phone"
    }

    private fun explainOfflineSpeech() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Offline speech")
            .setMessage(
                "DOOMDOWN uses your phone's offline speech recognizer first, so your voice stays on the phone. " +
                    "If the offline language pack for ${Names.language(settings.language)} isn't installed, it uses " +
                    "the phone's online recognizer instead, which needs internet.\n\n" +
                    "To add a pack: phone Settings \u2192 System \u2192 Languages \u2192 Speech / Voice input \u2192 " +
                    "Offline speech recognition, then download English and Telugu if offered."
            )
            .setPositiveButton("Close", null)
            .show()
    }

    private fun openNotificationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    /**
     * vivo / iQOO phones keep their own list of apps allowed to run in the background. There is no
     * public API for it, so try their known screens and fall back to the app's own settings.
     */
    private fun openAutostart() {
        val candidates = listOf(
            android.content.ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            android.content.ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            android.content.ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        )
        for (c in candidates) {
            try {
                startActivity(Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                toast("Allow DOOMDOWN here")
                return
            } catch (e: Exception) {
                // Not on this phone: try the next.
            }
        }
        toast("Open Battery, then allow background activity for DOOMDOWN")
        openAppSettings()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun row(title: String, value: String, done: Boolean? = null, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_row)
            minimumHeight = dp(58)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(8) }
        }
        if (done != null) {
            val badge = FrameLayout(this).apply {
                background = ContextCompat.getDrawable(this@SettingsActivity, if (done) R.drawable.bg_check else R.drawable.bg_todo)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(14) }
            }
            if (done) badge.addView(ImageView(this).apply { setImageResource(R.drawable.ic_check) })
            row.addView(badge)
        }
        row.addView(TextView(this).apply {
            text = title
            setTextAppearance(R.style.RowTitle)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = value
            setTextAppearance(R.style.RowValue)
            if (done == false) setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.amber))
        })
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(10) }
        })
        return row
    }

    private fun input(hint: String, password: Boolean): EditText = EditText(this).apply {
        this.hint = hint
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or (if (password) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
    }

    private fun padded(view: View): View = FrameLayout(this).apply {
        setPadding(dp(24), dp(8), dp(24), 0)
        addView(view)
    }

    private fun editKey() {
        val field = input("sk-or-…", password = true)
        MaterialAlertDialogBuilder(this)
            .setTitle("OpenRouter key")
            .setMessage("Create one at openrouter.ai/keys. It's stored encrypted on this phone.")
            .setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isNotEmpty()) {
                    secrets.openRouterKey = value
                    toast("Key saved")
                }
                render()
            }
            .setNeutralButton("Remove") { _, _ ->
                secrets.openRouterKey = ""
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickModel(main: Boolean) {
        val ids = Names.modelIds + (if (main) emptyList() else listOf(""))
        val labels = ids.map { Names.model(it) } + "Custom model ID…"
        val current = if (main) settings.primaryModel else settings.fallbackModel
        MaterialAlertDialogBuilder(this)
            .setTitle(if (main) "Main model" else "Backup model")
            .setSingleChoiceItems(labels.toTypedArray(), ids.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                if (which == ids.size) {
                    customModel(main)
                } else {
                    if (main) settings.primaryModel = ids[which] else settings.fallbackModel = ids[which]
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun customModel(main: Boolean) {
        val field = input("provider/model-name", password = false)
        MaterialAlertDialogBuilder(this)
            .setTitle("OpenRouter model ID")
            .setMessage("Any model on openrouter.ai/models that accepts images.")
            .setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                val id = field.text.toString().trim()
                if (id.contains('/')) {
                    if (main) settings.primaryModel = id else settings.fallbackModel = id
                    render()
                } else {
                    toast("Model IDs look like provider/model-name")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editWakePhrase() {
        val field = input(com.spacejump.app.agent.WakeWord.DEFAULT, password = false).apply { setText(settings.wakePhrase) }
        MaterialAlertDialogBuilder(this)
            .setTitle("Wake phrase")
            .setMessage("Hands-free mode reacts only after it hears this. The greeting is optional: the name alone works too. Takes effect the next time hands-free starts.")
            .setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                settings.wakePhrase = field.text.toString().ifBlank { com.spacejump.app.agent.WakeWord.DEFAULT }
                render()
            }
            .setNeutralButton("Default") { _, _ ->
                settings.wakePhrase = com.spacejump.app.agent.WakeWord.DEFAULT
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun explainBattery() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Battery")
            .setMessage(
                "Hands-free listening runs as a foreground service with a notification. Some phones still stop " +
                    "background apps to save battery. If hands-free stops by itself, set DOOMDOWN's battery use to " +
                    "Unrestricted on the next screen. Listening uses more battery than leaving hands-free off, so " +
                    "turn it off when you don't need it."
            )
            .setPositiveButton("Open battery settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: Exception) {
                    openAppSettings()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun explainPermissions() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Permissions and privacy")
            .setMessage(
                "Microphone: to hear your voice. It is only on while a session or hands-free mode runs, and a " +
                    "notification shows the whole time. Nothing is recorded or saved.\n\n" +
                    "Speech recognition: done by your phone's speech service. In hands-free mode DOOMDOWN uses the " +
                    "phone's offline recognizer when it has your language; otherwise the phone's online recognizer is used.\n\n" +
                    "Notifications: shows that DOOMDOWN is listening, with a Stop button.\n\n" +
                    "Accessibility: to read the screen and tap, type and scroll for you. It never unlocks the phone or " +
                    "enters passwords or PINs, and it counts down before sending, paying, calling or deleting so you can say stop.\n\n" +
                    "AI assistant: off unless you turn it on. Phone commands never use it. When it's on, what you ask and the " +
                    "current screen go to your OpenRouter model, only for requests that need it. Your key is stored encrypted on this phone."
            )
            .setPositiveButton("Close", null)
            .show()
    }

    private fun pickLanguage() {
        val codes = Names.languages.keys.toList()
        val labels = Names.languages.values.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Speech language")
            .setSingleChoiceItems(labels, codes.indexOf(settings.language).coerceAtLeast(0)) { dialog, which ->
                settings.language = codes[which]
                dialog.dismiss()
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLog() {
        val text = SessionBus.log.value.joinToString("\n").ifEmpty { "Nothing yet. Start a session first." }
        val view = TextView(this).apply {
            this.text = text
            setTextIsSelectable(true)
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_secondary))
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Session log")
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton("Copy") { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DOOMDOWN log", text))
                toast("Copied")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun explainStuck() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Accessibility says \u201CNot working\u201D")
            .setMessage(
                "DOOMDOWN is switched on in Accessibility, but Android isn't running it. This usually happens " +
                    "after installing a new version, or when the phone's battery saver closed it.\n\n" +
                    "1. On the next screen, open DOOMDOWN and switch it OFF, then ON again.\n" +
                    "2. If it comes back, set Battery to Unrestricted here, and allow Autostart / background " +
                    "activity for DOOMDOWN in the phone's settings (often under Battery or App management).\n" +
                    "3. Still not working? Restart the phone. If a \u201CLast crash\u201D entry appears in Settings, " +
                    "copy it and send it to the developer."
            )
            .setPositiveButton("Open Accessibility") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCrash() {
        val file = com.spacejump.app.DoomdownApp.crashFile(this)
        val text = if (file.exists()) file.readText() else "No crash saved."
        val view = TextView(this).apply {
            this.text = text
            setTextIsSelectable(true)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_secondary))
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Last crash")
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton("Copy") { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DOOMDOWN crash", text))
                toast("Copied")
            }
            .setNeutralButton("Delete") { _, _ ->
                file.delete()
                render()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
