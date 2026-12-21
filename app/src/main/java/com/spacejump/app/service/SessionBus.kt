package com.spacejump.app.service

import com.spacejump.app.agent.AgentStatus
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the screen of the app shows about the session. Written on the main thread. */
/** What the microphone is doing, shown in the app. */
enum class ListenState { STOPPED, LISTENING, HANDS_FREE, PAUSED }

object SessionBus {
    val serviceConnected = MutableStateFlow(false)
    val running = MutableStateFlow(false)
    val listenState = MutableStateFlow(ListenState.STOPPED)
    /** Why listening paused, shown with the Paused state. */
    val pauseReason = MutableStateFlow("")
    /** True while DOOMDOWN's own screen is in front: its status shows there, not in a floating pill. */
    val appVisible = MutableStateFlow(false)
    /** What was learned about listening with the screen off on this phone, or empty. */
    val screenOff = MutableStateFlow("")
    val status = MutableStateFlow(AgentStatus.idle)
    val heard = MutableStateFlow("")
    val log = MutableStateFlow<List<String>>(emptyList())
    val timeline = MutableStateFlow<List<Pair<String, String>>>(emptyList())

    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun step(what: String, detail: String) {
        timeline.value = (timeline.value + (what to detail)).takeLast(40)
    }

    fun add(line: String) {
        val entry = "${time.format(Date())}  $line"
        log.value = (log.value + entry).takeLast(80)
    }
}
