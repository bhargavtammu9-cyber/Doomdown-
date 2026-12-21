package com.spacejump.app.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.spacejump.app.R
import com.spacejump.app.agent.Pilot
import com.spacejump.app.agent.AgentStatus
import com.spacejump.app.agent.AppMatch
import com.spacejump.app.agent.Hearing
import com.spacejump.app.data.AppSettings
import com.spacejump.app.data.SecretStore
import com.spacejump.app.model.BackedUpPlanner
import com.spacejump.app.model.OpenRouterPlanner
import com.spacejump.app.model.NoKeyPlanner
import com.spacejump.app.model.OnlineOnlyPlanner
import com.spacejump.app.agent.WakeGate
import com.spacejump.app.agent.Phase
import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
 * The accessibility service: it reads and drives the screen, draws the status pill, and while
 * a session runs, listens and hands what it hears to the agent loop.
 */
class SpaceJumpService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SpaceJumpService? = null
            private set

        private const val CHANNEL = "session"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.spacejump.app.STOP_SESSION"
        private const val IDLE_STOP_MS = 5 * 60_000L
        /** The banner warns this long before the idle stop. */
        private const val IDLE_WARN_MS = 30_000L
        private const val RESUMING = "resuming_hands_free"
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
        resumeHandsFree()
    }

    /**
     * Hands-free was on before (a restart or reboot): pick it up again shortly after connecting, if
     * Android allows it. If the last attempt crashed the app, hands-free is turned off instead, so
     * the accessibility service can't get stuck in a crash loop.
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
        if (!settings.wakeMode || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        android.os.Handler(mainLooper).postDelayed({
            if (instance !== this || pilot != null) return@postDelayed
            prefs.edit().putBoolean(RESUMING, true).commit()
            try {
                startSession(wake = true)?.let { SessionBus.add("Couldn't resume hands-free: $it") }
            } catch (e: Exception) {
                SessionBus.add("Couldn't resume hands-free listening: ${e.message}")
                stopSession()
            }
            // Survived the start: clear the marker after a moment.
            android.os.Handler(mainLooper).postDelayed({ prefs.edit().putBoolean(RESUMING, false).apply() }, 10_000)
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

    /** Starts listening and acting. Returns a problem to show the user, or null when it started. */
    fun startSession(wake: Boolean = false): String? {
        if (pilot != null) return null
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Allow the microphone first"
        }
        val key = SecretStore(this).openRouterKey
        val settings = AppSettings(this)
        val main = if (key.isBlank()) NoKeyPlanner() else OpenRouterPlanner(settings.primaryModel, key)
        val backupId = settings.fallbackModel
        val backup = if (key.isBlank() || backupId.isBlank() || backupId == settings.primaryModel) null else OpenRouterPlanner(backupId, key)
        val wakeGate = if (wake) WakeGate(phrase = { settings.wakePhrase }, clock = { SystemClock.elapsedRealtime() }) else null
        gate = wakeGate

        startForegroundNotice(wake, settings.wakePhrase)

        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = sessionScope
        val statusOverlay = StatusOverlay(this, onStop = { pilot?.stop() }, onCancel = { pilot?.cancelCountdown() })
        overlay = statusOverlay
        statusOverlay.show()

        val voice = Speaker(this, settings.language, onSpeaking = { text -> speech?.speaking = text })
        speaker = voice

        val hands = AccessibilityPhone(this)
        phone = hands
        val planner = OnlineOnlyPlanner(BackedUpPlanner(main, backup, note = { SessionBus.add(it) }), online = ::online)
        val agent = Pilot(
            phone = hands,
            planner = planner,
            scope = sessionScope,
            onStatus = { status ->
                SessionBus.status.value = status
                statusOverlay.update(status)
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

        val listener = SpeechListener(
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
                            statusOverlay.update(AgentStatus(Phase.LISTENING, "Listening", "Say what to do"))
                            voice.say("Yes?")
                            return@final
                        }
                        is WakeGate.Outcome.Pass -> text = outcome.text
                    }
                }
                if (text.isNotEmpty()) {
                    SessionBus.heard.value = text
                    statusOverlay.updateHeard(text)
                }
                agent.onHeard(text, final = true, alsoHeard = others)
            },
            onProblem = { problem ->
                SessionBus.add(problem)
                statusOverlay.update(AgentStatus(com.spacejump.app.agent.Phase.ERROR, "Speech", problem))
            },
            onNote = { note -> SessionBus.add(note) },
            choose = { guesses -> Hearing.pick(guesses, knownApps) },
            preferOffline = wake,
            onBargeIn = {
                voice.quiet()
                SessionBus.add("You spoke over me, so I stopped talking")
            },
            onVoice = {
                // While a video or music plays, its own sound would pause the work: wait for words instead.
                val audio = getSystemService(AudioManager::class.java)
                if (audio?.isMusicActive != true && (wakeGate == null || wakeGate.awake)) agent.onVoice()
            },
        )
        speech = listener
        listener.start()
        sessionScope.launch {
            knownApps = hands.installedApps()
            listener.bias = Hearing.biasing(knownApps)
        }

        SessionBus.timeline.value = emptyList()
        lastHeardAt = SystemClock.elapsedRealtime()
        sessionScope.launch { planner.warm() }
        sessionScope.launch {
            var warned = false
            while (true) {
                delay(5_000)
                // Time spent on a task doesn't count as quiet time.
                if (agent.busy) {
                    lastHeardAt = SystemClock.elapsedRealtime()
                    wakeGate?.keepAwake()
                }
                // Hands-free runs until switched off; it doesn't time out.
                if (wakeGate != null) continue
                val quiet = SystemClock.elapsedRealtime() - lastHeardAt
                if (quiet > IDLE_STOP_MS) {
                    SessionBus.add("No speech for 5 minutes, so the session stopped")
                    stopSession()
                    break
                }
                if (quiet > IDLE_STOP_MS - IDLE_WARN_MS) {
                    if (!warned) {
                        warned = true
                        statusOverlay.update(
                            AgentStatus(com.spacejump.app.agent.Phase.LISTENING, "Still listening?", "I'll stop in 30 seconds if I hear nothing")
                        )
                    }
                } else if (warned) {
                    warned = false
                    statusOverlay.update(SessionBus.status.value)
                }
            }
        }

        voice.say(if (wake) "Hands-free is on. Say Hey DOOMDOWN when you need me." else "I'm listening.")
        SessionBus.running.value = true
        SessionBus.add(
            (if (wake) "Hands-free started, waiting for \u201C${settings.wakePhrase}\u201D, with " else "Session started with ") +
                main.name + (backup?.let { ", backup ${it.name}" } ?: "")
        )
        return null
    }

    fun stopSession() {
        if (pilot == null) return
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
        SessionBus.status.value = AgentStatus.idle
        SessionBus.heard.value = ""
        SessionBus.add("Session stopped")
    }

    /** Best guess whether there is internet. When Android won't say, assume yes and let the request try. */
    private fun online(): Boolean = try {
        val manager = getSystemService(ConnectivityManager::class.java)
        val caps = manager?.getNetworkCapabilities(manager.activeNetwork)
        manager == null || (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
    } catch (e: Exception) {
        true
    }

    private fun startForegroundNotice(wake: Boolean, phrase: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getBroadcast(
            this, 1, Intent(ACTION_STOP).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_spacejump)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(if (wake) getString(R.string.notification_wake_text, phrase) else getString(R.string.notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
        try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            SessionBus.add("Couldn't show the session notification: ${e.message}")
        }
    }
}
