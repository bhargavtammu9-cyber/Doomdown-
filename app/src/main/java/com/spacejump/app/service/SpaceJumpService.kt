package com.spacejump.app.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.spacejump.app.R
import com.spacejump.app.agent.AgentStatus
import com.spacejump.app.agent.AppMatch
import com.spacejump.app.agent.CommandGuard
import com.spacejump.app.agent.Hearing
import com.spacejump.app.agent.Phase
import com.spacejump.app.agent.Pilot
import com.spacejump.app.agent.WakeGate
import com.spacejump.app.data.AppSettings
import com.spacejump.app.data.SecretStore
import com.spacejump.app.model.BackedUpPlanner
import com.spacejump.app.model.CostGuard
import com.spacejump.app.model.GuardedPlanner
import com.spacejump.app.model.NoKeyPlanner
import com.spacejump.app.model.OnlineOnlyPlanner
import com.spacejump.app.model.OpenRouterPlanner
import com.spacejump.app.model.Planner
import com.spacejump.app.phone.AccessibilityPhone
import com.spacejump.app.speech.SpeechListener
import com.spacejump.app.ui.MainActivity
import com.spacejump.app.ui.StatusOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The accessibility service: it reads and drives the screen and, while a session runs, listens
 * and hands what it hears to the agent. Two kinds of session:
 * - Talk: started from the app; listens to everything said until Stop, or pauses after a long
 *   silence (never silently: the app shows Paused and why).
 * - Hands-free: started with the switch; reacts only after "Hey DOOMDOWN", until switched off.
 * Either way the microphone runs in a foreground service with a silent, minimal notification,
 * because Android requires one for microphone use while another app is in front.
 */
class SpaceJumpService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SpaceJumpService? = null
            private set

        /** Silent, minimal channel for the required microphone notification. */
        const val CHANNEL = "doomdown_listening"
        /** Silent channel for one-off notes, such as "tap to turn hands-free back on". */
        private const val NOTES = "doomdown_notes"
        private val OLD_CHANNELS = listOf("session")
        private const val NOTIFICATION_ID = 1
        private const val RESUME_NOTE_ID = 2
        private const val ACTION_STOP = "com.spacejump.app.STOP_SESSION"
        /** A Talk session with no speech for this long pauses, to save battery. */
        const val IDLE_PAUSE_MS = 10 * 60_000L
        private const val IDLE_WARN_MS = 30_000L
        private const val RESUMING = "resuming_hands_free"
        /** Recognizer errors with the screen off, in a row, before concluding the phone blocks it. */
        private const val SCREEN_OFF_FAILURES = 6
    }

    private var scope: CoroutineScope? = null
    private var pilot: Pilot? = null
    private var phone: AccessibilityPhone? = null
    private var speech: SpeechListener? = null
    private var speaker: Speaker? = null
    private var knownApps: List<AppMatch.App> = emptyList()
    private var overlay: StatusOverlay? = null
    private var lastHeardAt = 0L
    /** Set while hands-free mode waits for the wake phrase. */
    private var gate: WakeGate? = null
    private var screenOffFailures = 0

    /** True while a hands-free (wake phrase) session runs. */
    val handsFree: Boolean get() = gate != null

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Stopping from the notification also turns hands-free off, so it stays off.
            AppSettings(this@SpaceJumpService).wakeMode = false
            stopSession()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        SessionBus.serviceConnected.value = true
        try {
            registerReceiver(stopReceiver, IntentFilter(ACTION_STOP), Context.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            SessionBus.add("Couldn't register the Stop button: ${e.message}")
        }
        createChannels()
        resumeHandsFree()
    }

    /**
     * Hands-free was on before (a restart or reboot): pick it up again shortly after connecting.
     * Android may refuse to start the microphone from the background; then a silent notification
     * offers to turn it back on with a tap. If the last attempt crashed the app, hands-free is
     * turned off instead, so the service can't get stuck in a crash loop.
     */
    private fun resumeHandsFree() {
        val settings = AppSettings(this)
        val prefs = getSharedPreferences("service", Context.MODE_PRIVATE)
        if (prefs.getBoolean(RESUMING, false)) {
            prefs.edit().putBoolean(RESUMING, false).commit()
            settings.wakeMode = false
            SessionBus.add("Hands-free was turned off because it failed to start last time")
            return
        }
        if (!settings.wakeMode || !micAllowed()) return
        Handler(mainLooper).postDelayed({
            if (instance !== this || pilot != null) return@postDelayed
            prefs.edit().putBoolean(RESUMING, true).commit()
            val problem = try {
                startSession(wake = true)
            } catch (e: Exception) {
                stopSession()
                e.message ?: e.javaClass.simpleName
            }
            if (problem != null) {
                SessionBus.add("Couldn't resume hands-free in the background: $problem")
                noteResume()
            }
            // Survived the start: clear the marker after a moment.
            Handler(mainLooper).postDelayed({ prefs.edit().putBoolean(RESUMING, false).apply() }, 10_000)
        }, 1_500)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            phone?.noteEvent()
        } catch (e: Exception) {
            // A bad event must never take the service down.
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        stopSession()
        try {
            unregisterReceiver(stopReceiver)
        } catch (e: IllegalArgumentException) {
            // It was never registered.
        }
        instance = null
        SessionBus.serviceConnected.value = false
        super.onDestroy()
    }

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The planner for this session: local only unless the user switched the AI assistant on. */
    private fun plannerFor(settings: AppSettings): Planner {
        val key = SecretStore(this).openRouterKey
        if (!settings.aiEnabled || key.isBlank()) return NoKeyPlanner()
        val main = OpenRouterPlanner(settings.primaryModel, key)
        val backupId = settings.fallbackModel
        val backup = if (backupId.isBlank() || backupId == settings.primaryModel) null else OpenRouterPlanner(backupId, key)
        val guarded = GuardedPlanner(BackedUpPlanner(main, backup, note = { SessionBus.add(it) }), CostGuard({ SystemClock.elapsedRealtime() }))
        return OnlineOnlyPlanner(guarded, online = ::online)
    }

    /** Starts listening and acting. Returns a problem to show the user, or null when it started. */
    fun startSession(wake: Boolean = false): String? {
        if (pilot != null) return null
        if (!micAllowed()) return "Allow the microphone first"
        val settings = AppSettings(this)
        val planner = plannerFor(settings)
        val aiOn = planner !is NoKeyPlanner

        // The notification must be up before the microphone starts; without it Android stops
        // the microphone as soon as DOOMDOWN isn't in front, so don't pretend to listen.
        startForegroundNotice(wake, settings.wakePhrase)?.let { return it }

        val wakeGate = if (wake) WakeGate(phrase = { settings.wakePhrase }, clock = { SystemClock.elapsedRealtime() }) else null
        gate = wakeGate
        screenOffFailures = 0

        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = sessionScope
        val statusOverlay = StatusOverlay(this, onStop = { pilot?.stop() }, onCancel = { pilot?.cancelCountdown() })
        overlay = statusOverlay
        statusOverlay.show()
        fun showOverlay(status: AgentStatus) {
            // In DOOMDOWN's own screen the status shows there. Elsewhere a small pill appears only
            // while something is happening (thinking, acting, the countdown before a send), never
            // just for listening.
            statusOverlay.setShown(!SessionBus.appVisible.value && status.phase != Phase.LISTENING && status.phase != Phase.IDLE)
            statusOverlay.update(status)
        }
        showOverlay(AgentStatus.listening)
        sessionScope.launch { SessionBus.appVisible.collect { showOverlay(SessionBus.status.value) } }

        val voice = Speaker(this, settings.language, onSpeaking = { text -> speech?.speaking = text })
        speaker = voice

        val hands = AccessibilityPhone(this)
        phone = hands
        val agent = Pilot(
            phone = hands,
            planner = planner,
            scope = sessionScope,
            onStatus = { status ->
                SessionBus.status.value = status
                showOverlay(status)
            },
            log = { SessionBus.add(it) },
            selfPkg = packageName,
            onStep = { what, detail -> SessionBus.step(what, detail) },
            speak = { text ->
                // Whatever the assistant says invites an answer: stay awake for it.
                wakeGate?.keepAwake()
                voice.say(text)
            },
        )
        pilot = agent
        val commands = CommandGuard({ SystemClock.elapsedRealtime() })
        val power = getSystemService(PowerManager::class.java)

        lateinit var listener: SpeechListener
        listener = SpeechListener(
            context = this,
            language = settings.language,
            onPartial = partial@{ heard ->
                val text = if (wakeGate == null) heard else wakeGate.partial(heard) ?: return@partial
                lastHeardAt = SystemClock.elapsedRealtime()
                SessionBus.heard.value = text
                statusOverlay.updateHeard(text)
                agent.onHeard(text, final = false)
            },
            onFinal = final@{ heard, others ->
                var text = heard
                if (wakeGate != null) {
                    when (val outcome = wakeGate.final(heard)) {
                        WakeGate.Outcome.Ignore -> return@final
                        WakeGate.Outcome.Woke -> {
                            SessionBus.add("Wake phrase heard")
                            SessionBus.status.value = AgentStatus(Phase.LISTENING, "Listening", "Say what to do")
                            voice.say("Yes?")
                            return@final
                        }
                        is WakeGate.Outcome.Pass -> text = outcome.text
                    }
                }
                if (power?.isInteractive == false && text.isNotBlank()) {
                    screenOffFailures = 0
                    SessionBus.screenOff.value = "Heard you with the screen off on this phone."
                }
                when (commands.check(text, listener.lastConfidence, CommandGuard.isLocal(text))) {
                    CommandGuard.Verdict.DUPLICATE -> {
                        SessionBus.add("Ignored a repeat of \u201C$text\u201D")
                        return@final
                    }
                    CommandGuard.Verdict.UNCLEAR -> {
                        SessionBus.add("Not clear enough (confidence ${"%.2f".format(listener.lastConfidence)}): $text")
                        voice.say("Sorry, I didn't catch that.")
                        return@final
                    }
                    CommandGuard.Verdict.ACCEPT -> Unit
                }
                if (text.isNotEmpty()) {
                    SessionBus.heard.value = text
                    statusOverlay.updateHeard(text)
                }
                agent.onHeard(text, final = true, alsoHeard = others)
            },
            onProblem = { problem ->
                SessionBus.add(problem)
                SessionBus.status.value = AgentStatus(Phase.ERROR, "Speech", problem)
            },
            onNote = { note -> SessionBus.add(note) },
            choose = { guesses -> Hearing.pick(guesses, knownApps) },
            onBargeIn = {
                voice.quiet()
                SessionBus.add("You spoke over me, so I stopped talking")
            },
            onVoice = {
                // While a video or music plays, its own sound would pause the work: wait for words instead.
                val audio = getSystemService(AudioManager::class.java)
                if (audio?.isMusicActive != true && (wakeGate == null || wakeGate.awake)) agent.onVoice()
            },
            // Audio stays on the phone whenever its offline recognizer has the language.
            preferOffline = true,
            onGiveUp = { why -> pause(why) },
            onErrorCode = { code ->
                if (power?.isInteractive == false && ++screenOffFailures == SCREEN_OFF_FAILURES) {
                    SessionBus.screenOff.value =
                        "This phone stops speech recognition while the screen is off (error $code). Hands-free works with the screen on; " +
                            "allowing background activity and unrestricted battery for DOOMDOWN may help."
                    SessionBus.add("Speech recognition fails with the screen off (error $code)")
                }
            },
        )
        speech = listener
        listener.start()
        sessionScope.launch {
            knownApps = hands.installedApps()
            listener.bias = Hearing.biasing(knownApps)
        }

        SessionBus.timeline.value = emptyList()
        SessionBus.pauseReason.value = ""
        lastHeardAt = SystemClock.elapsedRealtime()
        if (aiOn) sessionScope.launch { planner.warm() }
        if (!wake) sessionScope.launch { watchIdle(agent) }

        voice.say(if (wake) "Hands-free is on. Say Hey DOOMDOWN when you need me." else "I'm listening.")
        SessionBus.running.value = true
        SessionBus.listenState.value = if (wake) ListenState.HANDS_FREE else ListenState.LISTENING
        SessionBus.status.value = AgentStatus.listening
        SessionBus.add(
            (if (wake) "Hands-free started, waiting for \u201C${settings.wakePhrase}\u201D" else "Listening started") +
                if (aiOn) ", AI assistant on (${planner.name})" else ", local commands only (AI assistant off)"
        )
        return null
    }

    /** A Talk session pauses after a long silence, and says so; it never just stops. */
    private suspend fun watchIdle(agent: Pilot) {
        var warned = false
        while (true) {
            delay(5_000)
            // Time spent on a task doesn't count as quiet time.
            if (agent.busy) lastHeardAt = SystemClock.elapsedRealtime()
            val quiet = SystemClock.elapsedRealtime() - lastHeardAt
            if (quiet > IDLE_PAUSE_MS) {
                pause("No speech for ${IDLE_PAUSE_MS / 60_000} minutes")
                return
            }
            if (quiet > IDLE_PAUSE_MS - IDLE_WARN_MS) {
                if (!warned) {
                    warned = true
                    SessionBus.status.value = AgentStatus(Phase.LISTENING, "Still listening?", "I'll pause in 30 seconds if I hear nothing")
                }
            } else if (warned) {
                warned = false
                SessionBus.status.value = AgentStatus.listening
            }
        }
    }

    /** Stops listening for a reason other than the user's Stop, and shows it as Paused. */
    private fun pause(why: String) {
        if (pilot == null) return
        speaker?.say("Listening paused. Tap Talk to resume.")
        val wasHandsFree = handsFree
        val session = pilot
        // Let the short message finish before the voice is released.
        Handler(mainLooper).postDelayed({
            if (pilot !== session) return@postDelayed
            stopSession(ListenState.PAUSED)
            SessionBus.pauseReason.value = why
            if (wasHandsFree) noteResume()
        }, 1_800)
        speech?.stop()
        SessionBus.add("Listening paused: $why")
    }

    /** Stops listening and releases the microphone. [state] is what the app shows afterwards. */
    fun stopSession(state: ListenState = ListenState.STOPPED) {
        if (pilot == null) {
            if (state == ListenState.STOPPED) SessionBus.listenState.value = ListenState.STOPPED
            return
        }
        speech?.stop()
        speech = null
        speaker?.shutdown()
        speaker = null
        pilot?.shutdown()
        pilot = null
        phone = null
        scope?.cancel()
        scope = null
        overlay?.hide()
        overlay = null
        gate = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        SessionBus.running.value = false
        SessionBus.listenState.value = state
        if (state == ListenState.STOPPED) SessionBus.pauseReason.value = ""
        SessionBus.status.value = AgentStatus.idle
        SessionBus.heard.value = ""
        SessionBus.add(if (state == ListenState.PAUSED) "Listening paused" else "Listening stopped")
    }

    /** Best guess whether there is internet. When Android won't say, assume yes and let the request try. */
    private fun online(): Boolean = try {
        val manager = getSystemService(ConnectivityManager::class.java)
        val caps = manager?.getNetworkCapabilities(manager.activeNetwork)
        manager == null || (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
    } catch (e: Exception) {
        true
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        OLD_CHANNELS.forEach { manager.deleteNotificationChannel(it) }
        // Minimum importance: no sound, no vibration, no pop-up, no status bar icon.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_MIN).apply {
                description = getString(R.string.channel_description)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(NOTES, getString(R.string.notes_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    /** Shows the required microphone notification. Returns a problem when Android refuses. */
    private fun startForegroundNotice(wake: Boolean, phrase: String): String? {
        createChannels()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getBroadcast(
            this, 1, Intent(ACTION_STOP).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_spacejump)
            .setContentTitle(getString(if (wake) R.string.notification_wake_title else R.string.notification_title))
            .setContentText(if (wake) getString(R.string.notification_wake_text, phrase) else getString(R.string.notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
        return try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            null
        } catch (e: Exception) {
            SessionBus.add("Android refused the microphone service: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
            "Android didn't allow the microphone in the background. Open DOOMDOWN and start again."
        }
    }

    /** A silent note: hands-free isn't running and can be turned back on with a tap. */
    private fun noteResume() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels()
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_RESUME_HANDS_FREE, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            RESUME_NOTE_ID,
            Notification.Builder(this, NOTES)
                .setSmallIcon(R.drawable.ic_stat_spacejump)
                .setContentTitle("DOOMDOWN Hands-free is off")
                .setContentText("Tap to turn it back on.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
        )
    }
}
