package com.spacejump.app.agent

/**
 * Finds the wake phrase ("Hey DOOMDOWN") in what the recognizer heard, in English or Telugu
 * script, allowing for the usual mishearings ("doom down", "dum down"). Only the assistant's
 * name has to be heard: the greeting before it is optional.
 */
object WakeWord {
    const val DEFAULT = "Hey DOOMDOWN"

    private val greetings = setOf("hey", "hi", "hello", "ok", "okay", "a", "hay", "హే", "హాయ్", "హలో", "ఓకే")
    private val fillers = setOf("please", "can", "you", "and", "so", "ప్లీజ్")
    private val invisible = Regex("[\u200B-\u200D\uFEFF]")

    /** Ways the recognizer writes "doomdown", joined without spaces. */
    private val doomdown = setOf(
        "doomdown", "doomdawn", "dumdown", "dumbdown", "doomsdown", "domdown", "dhoomdown", "doomdaun",
        "డూమ్డౌన్", "డూమ్డౌను", "డూండౌన్", "డుమ్డౌన్", "డూమ్డవున్", "దూమ్డౌన్",
    )

    data class Hit(val rest: String)

    /** The assistant's name from [phrase], without the greeting, lowercase and joined. */
    fun nameOf(phrase: String): String {
        val words = Words.of(phrase.replace(invisible, ""))
        val name = words.dropWhile { it in greetings }.ifEmpty { words }
        return name.joinToString("")
    }

    private val token = Regex("[\\p{L}\\p{M}\\p{N}]+")

    /** Where the wake phrase is in [text], and what was said after it (as said); null when it isn't there. */
    fun find(text: String, phrase: String = DEFAULT): Hit? {
        val name = nameOf(phrase).ifEmpty { return null }
        val clean = text.replace(invisible, "")
        val tokens = token.findAll(clean).toList()
        val words = tokens.map { it.value.lowercase() }
        val known = if (name == "doomdown") doomdown else setOf(name)
        for (i in words.indices) {
            for (n in 1..3) {
                if (i + n > words.size) break
                val joined = words.subList(i, i + n).joinToString("")
                if (known.any { close(joined, it) }) {
                    var from = i + n
                    while (from < words.size && words[from] in fillers) from++
                    val rest = if (from < tokens.size) clean.substring(tokens[from].range.first).trim().trimEnd('.', '!', '?') else ""
                    return Hit(rest)
                }
            }
        }
        return null
    }

    private fun close(heard: String, name: String): Boolean {
        if (heard == name) return true
        val allowed = if (name.length >= 7) 2 else if (name.length >= 4) 1 else 0
        if (allowed == 0 || kotlin.math.abs(heard.length - name.length) > allowed) return false
        return distance(heard, name) <= allowed
    }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}

/**
 * Hands-free mode: speech reaches the assistant only after the wake phrase. After it, the
 * assistant stays awake for [awakeMs] so follow-up commands need no wake phrase; anything it
 * says or does keeps it awake. Must be used from one thread.
 */
class WakeGate(
    private val phrase: () -> String,
    private val clock: () -> Long,
    private val awakeMs: Long = AWAKE_MS,
) {
    sealed interface Outcome {
        /** Hand this text to the assistant. */
        data class Pass(val text: String) : Outcome
        /** Only the wake phrase was said: acknowledge and wait for the command. */
        data object Woke : Outcome
        /** Not for the assistant. */
        data object Ignore : Outcome
    }

    private var awakeUntil = 0L
    /** Partial words of this sentence were already handed on, so its end must be too. */
    private var passedPartial = false

    val awake: Boolean get() = clock() < awakeUntil

    fun keepAwake() {
        awakeUntil = clock() + awakeMs
    }

    fun sleep() {
        awakeUntil = 0L
    }

    /** What of a partial transcript to hand on, or null. */
    fun partial(text: String): String? {
        val hit = WakeWord.find(text, phrase())
        val out = when {
            hit != null -> hit.rest
            awake -> text
            else -> return null
        }
        if (out.isBlank()) return null
        passedPartial = true
        return out
    }

    fun final(text: String): Outcome {
        val started = passedPartial
        passedPartial = false
        val hit = WakeWord.find(text, phrase())
        return when {
            hit != null -> {
                keepAwake()
                if (hit.rest.isBlank()) Outcome.Woke else Outcome.Pass(hit.rest)
            }
            awake || started -> {
                keepAwake()
                Outcome.Pass(text)
            }
            else -> Outcome.Ignore
        }
    }

    companion object {
        const val AWAKE_MS = 20_000L
    }
}
