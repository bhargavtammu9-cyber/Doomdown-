package com.spacejump.app

import com.spacejump.app.agent.AppMatch
import com.spacejump.app.agent.CommandGuard
import com.spacejump.app.agent.FastPath
import com.spacejump.app.agent.Pilot
import com.spacejump.app.agent.QuickCommand
import com.spacejump.app.agent.Telugu
import com.spacejump.app.model.CostGuard
import com.spacejump.app.model.Element
import com.spacejump.app.model.GuardedPlanner
import com.spacejump.app.model.Move
import com.spacejump.app.model.NoKeyPlanner
import com.spacejump.app.model.OfflineException
import com.spacejump.app.model.PlanRequest
import com.spacejump.app.model.Planner
import com.spacejump.app.model.PlannerException
import com.spacejump.app.model.Screen
import com.spacejump.app.phone.PhoneControl
import com.spacejump.app.speech.SpeechListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** Phone commands run locally and never reach the paid AI; the AI is guarded when it is used. */
class LocalFirstTest {

    private val apps = listOf(
        AppMatch.App("YouTube", "com.google.android.youtube"),
        AppMatch.App("Chrome", "com.android.chrome"),
        AppMatch.App("Instagram", "com.instagram.android"),
        AppMatch.App("Settings", "com.android.settings"),
        AppMatch.App("WhatsApp", "com.whatsapp"),
        AppMatch.App("Camera", "com.android.camera"),
    )

    private fun found(said: String) = (AppMatch.find(said, apps) as? AppMatch.Result.Found)?.app?.label

    // ---- the local command router ----

    @Test fun englishCommandsAreLocal() {
        assertEquals(FastPath.Ask.Open("YouTube"), FastPath.parse("Open YouTube"))
        assertEquals(FastPath.Ask.Open("chrome"), FastPath.parse("open chrome"))
        assertEquals(FastPath.Ask.Open("settings"), FastPath.parse("please open settings"))
        assertEquals(QuickCommand.HOME, QuickCommand.match("go home"))
        assertEquals(QuickCommand.BACK, QuickCommand.match("go back"))
        assertEquals(QuickCommand.SCROLL_DOWN, QuickCommand.match("scroll down"))
        assertEquals(QuickCommand.SCROLL_UP, QuickCommand.match("scroll up"))
        assertEquals(QuickCommand.STOP, QuickCommand.match("stop"))
    }

    @Test fun teluguAndTenglishCommandsAreLocal() {
        assertEquals(QuickCommand.HOME, QuickCommand.match("హోమ్ కి వెళ్ళు"))
        assertEquals(QuickCommand.HOME, QuickCommand.match("home ki vellu"))
        assertEquals(QuickCommand.BACK, QuickCommand.match("venakki vellu"))
        assertEquals(QuickCommand.SCROLL_DOWN, QuickCommand.match("kindaki"))
        assertEquals(QuickCommand.SCROLL_UP, QuickCommand.match("పైకి"))
        assertEquals(QuickCommand.STOP, QuickCommand.match("stop cheyyi"))
        assertEquals(FastPath.Ask.Open("సెట్టింగ్స్"), FastPath.parse("సెట్టింగ్స్ ఓపెన్ చెయ్యి"))
        assertEquals(FastPath.Ask.Open("instagram"), FastPath.parse("instagram open cheyyi"))
    }

    @Test fun appNamesSaidInTeluguFindTheApp() {
        assertEquals("YouTube", found("యూట్యూబ్"))
        assertEquals("Instagram", found("ఇన్‌స్టాగ్రామ్"))
        assertEquals("Settings", found("సెట్టింగ్స్"))
        assertEquals("Chrome", found("క్రోమ్"))
        assertEquals("WhatsApp", found("వాట్సాప్"))
        assertEquals("Camera", found("కెమెరా"))
        assertEquals("YouTube", found("youtube"))
        assertEquals("yuutyuub", Telugu.toLatin("యూట్యూబ్"))
    }

    // ---- Pilot never asks the AI for phone commands ----

    private class Phone(private val names: List<String>) : PhoneControl {
        val done = mutableListOf<Move>()
        private var shot = 0L
        override suspend fun capture(includeImage: Boolean): Screen {
            val els = listOf(Element(1, "button", "Thing $shot", "", 0, 0, 100, 100, editable = false, toggle = false))
            return Screen(1000, 2000, els, "Home (launcher)", "launcher", keyboard = false, jpeg = null, takenAt = ++shot)
        }
        override suspend fun perform(move: Move, screen: Screen) {
            done.add(move)
        }
        override suspend fun fingerprint(): Int = done.size
        override suspend fun waitQuiet() = Unit
        override suspend fun appNames(): List<String> = names
    }

    /** Fails the test if any request reaches it. */
    private class NeverAsk(private val off: Boolean) : Planner {
        override val name = "never"
        var asked = 0
        override fun unavailable(): String? = if (off) NoKeyPlanner.REASON else null
        override suspend fun plan(request: PlanRequest, onMove: suspend (Move) -> Unit) {
            asked++
            fail("A phone command reached the AI: ${request.goal}")
        }
    }

    private fun session(planner: Planner, body: suspend (Pilot, Phone, List<String>) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val logs = mutableListOf<String>()
        val phone = Phone(listOf("YouTube", "Chrome", "Instagram", "Settings"))
        val pilot = Pilot(
            phone = phone, planner = planner, scope = scope, onStatus = {}, log = { logs.add(it) },
            selfPkg = "com.doomdown.assistant", clock = { System.nanoTime() / 1_000_000 },
        )
        try {
            body(pilot, phone, logs)
        } finally {
            pilot.shutdown()
            scope.cancel()
        }
    }

    private suspend fun waitFor(test: () -> Boolean) {
        repeat(300) {
            if (test()) return
            delay(10)
        }
    }

    @Test fun basicCommandsNeverCallTheAi() {
        for (aiOff in listOf(true, false)) {
            val planner = NeverAsk(off = aiOff)
            session(planner) { pilot, phone, logs ->
                val said = listOf(
                    "open YouTube" to Move.Launch("YouTube"),
                    "Chrome తెరువు" to Move.Launch("Chrome"),
                    "యూట్యూబ్ ఓపెన్ చెయ్యి" to Move.Launch("YouTube"),
                    "open settings" to Move.Launch("Settings"),
                    "instagram open cheyyi" to Move.Launch("Instagram"),
                )
                for ((text, move) in said) {
                    val before = logs.count { it.startsWith("Done") }
                    pilot.onHeard(text, final = true)
                    waitFor { logs.count { it.startsWith("Done") } > before }
                    assertTrue("$text should launch ${move}", phone.done.contains(move))
                    delay(1700) // past the amend window, so the next one is a new task
                }
                for (text in listOf("go home", "go back", "scroll down", "వెనక్కి", "కిందకి")) {
                    val before = phone.done.size
                    pilot.onHeard(text, final = true)
                    waitFor { phone.done.size > before }
                    assertTrue("$text should act", phone.done.size > before)
                }
            }
            assertEquals(0, planner.asked)
        }
    }

    @Test fun withTheAiOffAQuestionIsAnsweredLocallyWithoutARequest() {
        val planner = NeverAsk(off = true)
        session(planner) { pilot, _, logs ->
            pilot.onHeard("what is the capital of France", final = true)
            waitFor { logs.any { it.startsWith("Local only") } }
            assertTrue(logs.any { it.startsWith("Local only") })
        }
        assertEquals(0, planner.asked)
    }

    @Test fun anUnknownAppWithTheAiOffIsReportedLocally() {
        val planner = NeverAsk(off = true)
        session(planner) { pilot, phone, logs ->
            pilot.onHeard("open Zorblax", final = true)
            waitFor { logs.any { it.startsWith("Your turn") } }
            assertTrue(logs.any { it.contains("couldn't find an app called Zorblax") })
            assertFalse(phone.done.any { it is Move.Launch })
        }
        assertEquals(0, planner.asked)
    }

    // ---- the AI guard ----

    private class Counting(private val failWith: String? = null) : Planner {
        override val name = "counting"
        var calls = 0
        override suspend fun plan(request: PlanRequest, onMove: suspend (Move) -> Unit) {
            calls++
            failWith?.let { throw PlannerException(it) }
            onMove(Move.Finish("ok"))
        }
    }

    private fun request() = PlanRequest(
        goal = "g", speaking = false, history = emptyList(),
        screen = Screen(1000, 2000, emptyList(), "x", "x", keyboard = false, jpeg = null, takenAt = 1),
        apps = emptyList(), earlier = emptyList(), askOnly = false,
    )

    @Test fun zeroCreditsTurnsTheAiOffInsteadOfRetrying() = runBlocking {
        var now = 0L
        val inner = Counting(failWith = "deepseek: OpenRouter credits are too low. Add credits")
        val planner = GuardedPlanner(inner, CostGuard({ now }), sleep = {})
        try { planner.plan(request()) {} } catch (e: PlannerException) { }
        assertEquals(1, inner.calls)
        assertNotNull(planner.unavailable())
        now += 10 * 60_000
        try {
            planner.plan(request()) {}
            fail("should refuse")
        } catch (e: OfflineException) { }
        assertEquals("no second paid request after a credit failure", 1, inner.calls)
    }

    @Test fun networkFailuresCoolDownThenRecover() = runBlocking {
        var now = 0L
        val inner = Counting(failWith = "deepseek: timeout")
        val planner = GuardedPlanner(inner, CostGuard({ now }), sleep = {})
        try { planner.plan(request()) {} } catch (e: PlannerException) { }
        assertNotNull(planner.unavailable())
        now += 31_000
        assertNull(planner.unavailable())
    }

    @Test fun requestsAreRateLimited() = runBlocking {
        var now = 0L
        val inner = Counting()
        val guard = CostGuard({ now }, maxPerMinute = 3)
        val planner = GuardedPlanner(inner, guard, sleep = { now += it })
        repeat(3) { planner.plan(request()) {} }
        assertNotNull(planner.unavailable())
        try {
            planner.plan(request()) {}
            fail("should refuse")
        } catch (e: OfflineException) { }
        assertEquals(3, inner.calls)
        now += 61_000
        assertNull(planner.unavailable())
    }

    @Test fun requestsAreSpacedOut() = runBlocking {
        var now = 0L
        val waits = mutableListOf<Long>()
        val planner = GuardedPlanner(Counting(), CostGuard({ now }, minGapMs = 1_200), sleep = { waits.add(it); now += it })
        planner.plan(request()) {}
        planner.plan(request()) {}
        assertEquals(listOf(1_200L), waits)
    }

    @Test fun theAiIsOffWithoutAKey() {
        assertNotNull(NoKeyPlanner().unavailable())
    }

    // ---- duplicates and unclear speech ----

    @Test fun duplicateSentencesAreDropped() {
        var now = 0L
        val guard = CommandGuard({ now })
        assertEquals(CommandGuard.Verdict.ACCEPT, guard.check("open YouTube", -1f, local = true))
        now += 400
        assertEquals(CommandGuard.Verdict.DUPLICATE, guard.check("Open YouTube.", -1f, local = true))
        now += 2_000
        assertEquals(CommandGuard.Verdict.ACCEPT, guard.check("open YouTube", -1f, local = true))
    }

    @Test fun unclearSpeechIsNotActedOn() {
        val guard = CommandGuard({ 0L })
        assertEquals(CommandGuard.Verdict.UNCLEAR, guard.check("what's the weather like", 0.12f, local = false))
        // Built-in commands are clear by their words; an unknown score is trusted.
        assertEquals(CommandGuard.Verdict.ACCEPT, guard.check("go back", 0.12f, local = true))
        assertEquals(CommandGuard.Verdict.ACCEPT, guard.check("tell me a joke", -1f, local = false))
        assertTrue(CommandGuard.isLocal("YouTube ఓపెన్ చెయ్యి"))
        assertFalse(CommandGuard.isLocal("what is the capital of France"))
    }

    // ---- listening lifecycle ----

    @Test fun recognizerRestartsBackOffAndAreCapped() {
        assertEquals(400L, SpeechListener.backoffMs(1))
        assertTrue(SpeechListener.backoffMs(3) > SpeechListener.backoffMs(2))
        assertEquals(SpeechListener.MAX_BACKOFF_MS, SpeechListener.backoffMs(50))
        assertTrue(SpeechListener.MAX_FAILURES in 5..30)
    }

    // ---- Android 16 manifest and notification requirements ----

    private fun source(path: String) = File(path).takeIf { it.exists() }?.readText() ?: File("app/$path").readText()

    @Test fun manifestDeclaresTheMicrophoneServiceProperly() {
        val m = source("src/main/AndroidManifest.xml")
        for (p in listOf("RECORD_AUDIO", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_MICROPHONE", "POST_NOTIFICATIONS", "ACCESS_NETWORK_STATE")) {
            assertTrue("missing $p", m.contains("android.permission.$p\""))
        }
        assertTrue(m.contains("android:foregroundServiceType=\"microphone\""))
        // No unsafe workarounds.
        for (p in listOf("SYSTEM_ALERT_WINDOW", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED")) {
            assertFalse("unexpected $p", m.contains("android.permission.$p\""))
        }
    }

    @Test fun theListeningNotificationIsSilent() {
        val s = source("src/main/java/com/spacejump/app/service/SpaceJumpService.kt")
        assertTrue(s.contains("NotificationManager.IMPORTANCE_MIN"))
        assertFalse(s.contains("IMPORTANCE_HIGH"))
        assertFalse(s.contains("IMPORTANCE_DEFAULT"))
        assertTrue(s.contains("setOnlyAlertOnce(true)"))
        assertTrue(s.contains("FOREGROUND_SERVICE_TYPE_MICROPHONE"))
        assertTrue(s.contains("stopForeground(STOP_FOREGROUND_REMOVE)"))
    }

    @Test fun reportAProblemIsGone() {
        val s = source("src/main/java/com/spacejump/app/ui/SettingsActivity.kt")
        assertFalse(s.contains("Report a problem"))
        assertFalse(s.contains("issues"))
    }
}
