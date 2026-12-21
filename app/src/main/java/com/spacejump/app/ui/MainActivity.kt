package com.spacejump.app.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.materialswitch.MaterialSwitch
import com.spacejump.app.R
import com.spacejump.app.agent.Phase
import com.spacejump.app.data.AppSettings
import com.spacejump.app.data.SecretStore
import com.spacejump.app.service.ListenState
import com.spacejump.app.service.SessionBus
import com.spacejump.app.service.SpaceJumpService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        /** Set by the "Hands-free is off, tap to turn it back on" notification. */
        const val EXTRA_RESUME_HANDS_FREE = "resume_hands_free"
    }

    private lateinit var settings: AppSettings
    private lateinit var secrets: SecretStore

    private lateinit var setupCard: View
    private lateinit var setupTitle: TextView
    private lateinit var setupDetail: TextView
    private lateinit var stateDot: View
    private lateinit var stateLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var statusDetail: TextView
    private lateinit var heardText: TextView
    private lateinit var timeline: LinearLayout
    private lateinit var timelineEmpty: View
    private lateinit var talk: TextView
    private lateinit var talkHint: TextView
    private lateinit var haloOuter: View
    private lateinit var haloInner: View
    private lateinit var handsFree: MaterialSwitch
    private lateinit var screenOffNote: TextView
    private lateinit var aiChip: TextView
    private var pulse: ValueAnimator? = null
    /** Set while the switch is being updated from code, so it doesn't count as a tap. */
    private var syncing = false
    private var startWake = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin(startWake) else {
            Toast.makeText(this, "DOOMDOWN needs the microphone to hear you. Allow it in Settings.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Allowed or not, go on: Android still shows the required notification in the shade.
        start(startWake)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch theme shows the DOOMDOWN logo while the app starts; switch to the normal one.
        setTheme(R.style.Theme_SpaceJump)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = AppSettings(this)
        secrets = SecretStore(this)

        setupCard = findViewById(R.id.setup_card)
        setupTitle = findViewById(R.id.setup_title)
        setupDetail = findViewById(R.id.setup_detail)
        stateDot = findViewById(R.id.state_dot)
        stateLabel = findViewById(R.id.state_label)
        statusLabel = findViewById(R.id.status_label)
        statusDetail = findViewById(R.id.status_detail)
        heardText = findViewById(R.id.heard_text)
        timeline = findViewById(R.id.timeline)
        timelineEmpty = findViewById(R.id.timeline_empty)
        talk = findViewById(R.id.talk)
        talkHint = findViewById(R.id.talk_hint)
        haloOuter = findViewById(R.id.halo_outer)
        haloInner = findViewById(R.id.halo_inner)
        handsFree = findViewById(R.id.hands_free)
        screenOffNote = findViewById(R.id.screen_off_note)
        aiChip = findViewById(R.id.ai_chip)

        findViewById<ImageButton>(R.id.settings).setOnClickListener { openSettings() }
        setupCard.setOnClickListener { openSettings() }
        aiChip.setOnClickListener { openSettings() }
        talk.setOnClickListener { onTalk() }
        handsFree.setOnCheckedChangeListener { _, on -> if (!syncing) onHandsFree(on) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { SessionBus.listenState.collect { refresh() } }
                launch { SessionBus.serviceConnected.collect { refresh() } }
                launch { SessionBus.pauseReason.collect { refresh() } }
                launch { SessionBus.status.collect { refresh() } }
                launch {
                    SessionBus.heard.collect { h ->
                        heardText.text = if (h.isBlank()) "" else "\u201C$h\u201D"
                        heardText.visibility = if (h.isBlank()) View.GONE else View.VISIBLE
                    }
                }
                launch {
                    SessionBus.screenOff.collect { note ->
                        screenOffNote.text = note
                        screenOffNote.visibility = if (note.isBlank()) View.GONE else View.VISIBLE
                    }
                }
                launch { SessionBus.timeline.collect { renderTimeline(it) } }
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** The user tapped "turn hands-free back on": that tap is the explicit request. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_RESUME_HANDS_FREE, false) != true) return
        intent.removeExtra(EXTRA_RESUME_HANDS_FREE)
        if (!SessionBus.running.value) talk.post { begin(wake = true) }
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
        refresh()
    }

    override fun onDestroy() {
        pulse?.cancel()
        super.onDestroy()
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun onHandsFree(on: Boolean) {
        if (!on) {
            settings.wakeMode = false
            SpaceJumpService.instance?.takeIf { it.handsFree }?.stopSession()
            refresh()
            return
        }
        // A Talk session is replaced by a hands-free one.
        SpaceJumpService.instance?.takeIf { SessionBus.running.value && !it.handsFree }?.stopSession()
        if (!begin(wake = true)) refresh()
    }

    private fun onTalk() {
        if (SessionBus.running.value) {
            // The user's Stop: nothing restarts listening until they start it again.
            settings.wakeMode = false
            SpaceJumpService.instance?.stopSession()
            return
        }
        begin(wake = false)
    }

    /** Checks setup, then starts listening. False when it couldn't start yet. */
    private fun begin(wake: Boolean): Boolean {
        startWake = wake
        if (Setup.accessibilityStuck(this)) {
            Toast.makeText(this, "Accessibility shows Not working. Turn DOOMDOWN off and on in Accessibility.", Toast.LENGTH_LONG).show()
            openSettings()
            return false
        }
        if (!Setup.accessibilityOn()) {
            Toast.makeText(this, "Turn on DOOMDOWN in Accessibility first", Toast.LENGTH_LONG).show()
            openSettings()
            return false
        }
        if (!Setup.micAllowed(this)) {
            askMic.launch(Manifest.permission.RECORD_AUDIO)
            return true
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return true
        }
        return start(wake)
    }

    private fun start(wake: Boolean): Boolean {
        val service = SpaceJumpService.instance ?: run { openSettings(); return false }
        val problem = service.startSession(wake)
        if (problem != null) {
            SessionBus.status.value = com.spacejump.app.agent.AgentStatus(Phase.ERROR, "Couldn't start listening", problem)
            refresh()
            return false
        }
        settings.wakeMode = wake
        refresh()
        return true
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)

    private fun refresh() {
        if (!::talk.isInitialized) return
        val state = SessionBus.listenState.value
        val running = SessionBus.running.value
        val status = SessionBus.status.value
        val service = SpaceJumpService.instance

        // State line: a coloured dot and a word.
        val (word, dotColor) = when {
            state == ListenState.HANDS_FREE -> "HANDS-FREE" to R.color.lime
            state == ListenState.LISTENING -> "LISTENING" to R.color.lime
            state == ListenState.PAUSED -> "PAUSED" to R.color.amber
            else -> "STOPPED" to R.color.text_faint
        }
        stateLabel.text = word
        stateLabel.setTextColor(color(if (state == ListenState.STOPPED) R.color.text_muted else dotColor))
        stateDot.backgroundTintList = ContextCompat.getColorStateList(this, dotColor)

        // Headline and detail.
        when {
            running && status.phase != Phase.IDLE -> {
                statusLabel.text = if (status.countdown != null) "${status.label} in ${status.countdown}" else
                    if (state == ListenState.HANDS_FREE && status.phase == Phase.LISTENING) "Say \u201C${settings.wakePhrase}\u201D" else status.label
                statusDetail.text = status.detail
            }
            state == ListenState.PAUSED -> {
                statusLabel.text = "Listening paused"
                statusDetail.text = SessionBus.pauseReason.value.ifBlank { "Tap Talk to listen again." } + ". Tap Talk to resume."
            }
            status.phase == Phase.ERROR -> {
                statusLabel.text = status.label
                statusDetail.text = status.detail
            }
            else -> {
                statusLabel.text = "Ready when you are"
                statusDetail.text = "Open apps, go back, scroll and more, in English or Telugu."
            }
        }
        statusDetail.visibility = if (statusDetail.text.isNullOrBlank()) View.GONE else View.VISIBLE
        statusLabel.setTextColor(
            color(
                when (status.phase) {
                    Phase.ERROR -> R.color.error
                    Phase.CONFIRMING -> R.color.amber
                    else -> R.color.text_primary
                }
            )
        )

        // Talk / Stop.
        talk.text = if (running) "Stop" else "Talk"
        talk.setBackgroundResource(if (running) R.drawable.bg_talk_stop else R.drawable.bg_talk)
        talk.setTextColor(color(if (running) R.color.lime else R.color.bg))
        talkHint.text = when {
            state == ListenState.HANDS_FREE -> "Hands-free is on. Tap Stop or switch it off to stop listening."
            running -> "Listening. Tap Stop to turn the microphone off."
            else -> "Tap Talk, then speak"
        }
        setPulse(running)

        syncing = true
        handsFree.isChecked = running && service?.handsFree == true
        syncing = false

        // Setup still needed.
        val missing = Setup.missing(this, secrets)
        if (missing.isEmpty() || running) {
            setupCard.visibility = View.GONE
        } else {
            setupCard.visibility = View.VISIBLE
            setupTitle.text = "Finish setup \u00B7 ${Setup.TOTAL - missing.size} of ${Setup.TOTAL} done"
            setupDetail.text = "Next: ${missing.first()}"
        }

        // AI status.
        val key = secrets.openRouterKey
        aiChip.text = when {
            !settings.aiEnabled -> "AI assistant off \u00B7 phone commands are free and work offline"
            key.isBlank() -> "AI assistant needs an OpenRouter key \u00B7 phone commands still work"
            else -> "AI assistant on \u00B7 ${Names.model(settings.primaryModel)} \u00B7 internet, paid per request"
        }
    }

    /** A slow, light pulse while listening; nothing at all when stopped. */
    private fun setPulse(on: Boolean) {
        if (on && pulse == null) {
            pulse = ObjectAnimator.ofPropertyValuesHolder(
                haloOuter,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.92f, 1.04f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.92f, 1.04f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.6f, 1f),
            ).apply {
                duration = 1400
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            haloInner.alpha = 1f
        } else if (!on && pulse != null) {
            pulse?.cancel()
            pulse = null
            haloOuter.scaleX = 1f
            haloOuter.scaleY = 1f
            haloOuter.alpha = 0.5f
            haloInner.alpha = 0.6f
        } else if (!on) {
            haloOuter.alpha = 0.5f
            haloInner.alpha = 0.6f
        }
    }

    private fun renderTimeline(steps: List<Pair<String, String>>) {
        timeline.removeAllViews()
        timelineEmpty.visibility = if (steps.isEmpty()) View.VISIBLE else View.GONE
        steps.takeLast(8).forEachIndexed { i, (what, detail) ->
            val last = i == steps.takeLast(8).size - 1
            timeline.addView(stepRow(what, detail, last))
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun stepRow(what: String, detail: String, last: Boolean): View {
        val color = when (what) {
            "Heard" -> R.color.text_muted
            "Problem", "Refused" -> R.color.error
            "Your turn" -> R.color.amber
            "Done", "Answered" -> R.color.text_primary
            else -> R.color.lime
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(dp(14), LinearLayout.LayoutParams.MATCH_PARENT)
        }
        rail.addView(View(this).apply {
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_voice)?.mutate()
            backgroundTintList = ContextCompat.getColorStateList(this@MainActivity, color)
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { topMargin = dp(6) }
        })
        if (!last) {
            rail.addView(View(this).apply {
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_line))
                layoutParams = LinearLayout.LayoutParams(dp(2), 0, 1f).apply { topMargin = dp(4) }
            })
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) }
            setPadding(0, 0, 0, dp(18))
        }
        texts.addView(TextView(this).apply {
            text = what
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            textSize = 14f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        texts.addView(TextView(this).apply {
            text = detail
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(rail)
        row.addView(texts)
        return row
    }
}
