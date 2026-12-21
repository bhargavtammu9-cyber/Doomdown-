package com.spacejump.app

import com.spacejump.app.agent.FastPath
import com.spacejump.app.agent.QuickCommand
import com.spacejump.app.agent.WakeGate
import com.spacejump.app.agent.WakeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordTest {
    @Test
    fun findsWakePhraseAndCommand() {
        assertEquals("open YouTube", WakeWord.find("Hey DOOMDOWN open YouTube")?.rest)
        assertEquals("open maps", WakeWord.find("hey doom down, open maps")?.rest)
        assertEquals("", WakeWord.find("hey dumb down")?.rest)
        assertEquals("యూట్యూబ్ ఓపెన్ చెయ్యి", WakeWord.find("హే డూమ్ డౌన్ యూట్యూబ్ ఓపెన్ చెయ్యి")?.rest)
    }

    @Test
    fun ignoresOtherSpeech() {
        assertNull(WakeWord.find("the countdown has started"))
        assertNull(WakeWord.find("lockdown was long"))
        assertNull(WakeWord.find("shut down the computer"))
        assertNull(WakeWord.find("hey how are you"))
    }

    @Test
    fun customPhrase() {
        assertEquals("call mom", WakeWord.find("ok jarvis call mom", "Hey Jarvis")?.rest)
        assertNull(WakeWord.find("hey doomdown call mom", "Hey Jarvis"))
    }

    @Test
    fun gateWakesThenAllowsFollowUps() {
        var now = 0L
        val gate = WakeGate(phrase = { WakeWord.DEFAULT }, clock = { now }, awakeMs = 10_000)
        assertEquals(WakeGate.Outcome.Ignore, gate.final("open youtube"))
        assertNull(gate.partial("open you"))
        assertEquals(WakeGate.Outcome.Woke, gate.final("hey doomdown"))
        now += 5_000
        assertEquals(WakeGate.Outcome.Pass("open youtube"), gate.final("open youtube"))
        now += 9_000
        assertEquals(WakeGate.Outcome.Pass("scroll down"), gate.final("scroll down"))
        now += 11_000
        assertEquals(WakeGate.Outcome.Ignore, gate.final("scroll down"))
        assertEquals("open", gate.partial("hey doomdown open"))
        // Words already handed on must be finished, even if the final transcript lost the name.
        assertEquals(WakeGate.Outcome.Pass("open maps"), gate.final("open maps"))
    }

    @Test
    fun teluguCommands() {
        assertEquals(FastPath.Ask.Open("YouTube"), FastPath.parse("YouTube ఓపెన్ చెయ్యి"))
        assertEquals(FastPath.Ask.Open("వాట్సాప్"), FastPath.parse("వాట్సాప్ ని తెరువు"))
        assertEquals(FastPath.Ask.Open("maps"), FastPath.parse("maps open cheyyi"))
        assertEquals(FastPath.Ask.Open("YouTube"), FastPath.parse("open YouTube"))
        assertEquals(QuickCommand.STOP, QuickCommand.match("ఆపు"))
        assertEquals(QuickCommand.BACK, QuickCommand.match("వెనక్కి వెళ్ళు"))
        assertEquals(QuickCommand.SCROLL_DOWN, QuickCommand.match("కిందకి"))
        assertTrue(QuickCommand.match("హోమ్") == QuickCommand.HOME)
    }
}
