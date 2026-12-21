package com.spacejump.app.agent

enum class QuickCommand {
    STOP, HOME, BACK, SCROLL_DOWN, SCROLL_UP, CLOSE_ALL, CLOSE_APP, WAIT, RESUME, NO, QUIET, TALK;

    companion object {
        private val fillers = setOf("please", "hey", "ok", "okay", "now", "just", "um", "uh", "spacejump", "doomdown", "bro", "ప్లీజ్", "చెయ్యి", "చేయి", "చేయండి", "cheyyi", "cheyi", "chey", "cheyandi", "vellu", "velli", "vellandi", "po", "ki", "ku", "వెళ్ళు", "వెళ్ళండి", "కి", "కు")
        private val phrases = mapOf(
            STOP to setOf("ఆపు", "ఆపండి", "ఆపేయ్", "ఆపెయ్", "రద్దు", "aapu", "aapandi", "stop", "stop it", "cancel", "cancel that", "never mind", "nevermind", "abort", "enough"),
            HOME to setOf("హోమ్", "హోమ్ స్క్రీన్", "హోమ్ కి వెళ్ళు", "home", "go home", "home screen", "go to home", "go to the home screen"),
            BACK to setOf("venakki", "venaki", "వెనక్కి", "వెనక్కు", "వెనక్కి వెళ్ళు", "బ్యాక్", "venakki", "back", "go back"),
            SCROLL_DOWN to setOf("kindaki", "kindiki", "కిందకి", "కిందికి", "కిందకు", "స్క్రోల్ డౌన్", "scroll down", "scroll", "down"),
            SCROLL_UP to setOf("paiki", "పైకి", "పైకు", "స్క్రోల్ అప్", "scroll up", "up"),
            CLOSE_ALL to setOf(
                "close everything", "close all", "close all apps", "close all the apps", "close the apps",
                "clear everything", "clear all", "clear all apps", "clear all the apps", "close all windows",
            ),
            CLOSE_APP to setOf(
                "close it", "close this", "close this app", "close the app", "close app", "close that", "close that app",
                "exit", "exit the app", "exit this app", "quit", "quit the app", "quit this app",
            ),
            WAIT to setOf("ఆగు", "ఆగండి", "ఒక్క నిమిషం", "ఒక్క సెకను", 
                "wait", "wait a sec", "wait a second", "wait a minute", "wait a moment", "hold on", "hold on a sec",
                "hold on a second", "one second", "one sec", "a second", "hang on", "give me a second",
            ),
            QUIET to setOf("మాట్లాడకు", "నిశ్శబ్దం", "మ్యూట్", 
                "be quiet", "stop talking", "don't talk", "don t talk", "quiet", "silence", "mute", "shut up",
                "stop speaking", "no voice", "talk less",
            ),
            TALK to setOf("మాట్లాడు", "మాట్లాడండి", 
                "talk to me", "speak", "speak up", "talk", "start talking", "unmute", "talk back", "speak to me",
                "voice on",
            ),
            RESUME to setOf("కొనసాగించు", "కానివ్వు", "కంటిన్యూ", "go on", "carry on", "continue", "keep going", "go ahead", "resume"),
            NO to setOf("వద్దు", "కాదు", "అది కాదు", "no", "no no", "not that", "not this", "wrong", "that's wrong", "that s wrong", "that is wrong", "nope"),
        )

        fun match(utterance: String): QuickCommand? {
            val kept = Words.of(utterance).filter { it !in fillers }
            val collapsed = kept.filterIndexed { i, w -> i == 0 || kept[i - 1] != w }.joinToString(" ")
            if (collapsed.isEmpty()) return null
            return phrases.entries.firstOrNull { collapsed in it.value }?.key
        }
    }
}
