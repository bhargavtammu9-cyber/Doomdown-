package com.spacejump.app.agent

/**
 * Decides whether a finished sentence should be acted on. Recognizers sometimes deliver the same
 * sentence twice, and mumbled speech comes back with a low confidence: neither should run a
 * command, and neither should reach the AI.
 */
class CommandGuard(
    private val clock: () -> Long,
    private val duplicateWindowMs: Long = 1_500L,
    private val lowConfidence: Float = 0.3f,
) {
    enum class Verdict { ACCEPT, DUPLICATE, UNCLEAR }

    private var last = ""
    private var lastAt = Long.MIN_VALUE / 2

    /**
     * [confidence] is the recognizer's 0..1 score, or negative when it gave none. [local] is true
     * when the sentence is a built-in command: those are clear enough by their words alone.
     */
    fun check(text: String, confidence: Float, local: Boolean): Verdict {
        val key = Words.of(text).joinToString(" ")
        if (key.isEmpty()) return Verdict.ACCEPT
        val now = clock()
        if (key == last && now - lastAt < duplicateWindowMs) return Verdict.DUPLICATE
        if (!local && confidence >= 0f && confidence < lowConfidence) return Verdict.UNCLEAR
        last = key
        lastAt = now
        return Verdict.ACCEPT
    }

    companion object {
        /** True for sentences handled without the AI: instant commands and "open X". */
        fun isLocal(text: String) = QuickCommand.match(text) != null || FastPath.parse(text) != null
    }
}
