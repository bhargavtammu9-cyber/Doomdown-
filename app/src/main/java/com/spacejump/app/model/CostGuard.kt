package com.spacejump.app.model

/**
 * Keeps paid AI requests rare and visible. Every request to the AI goes through here:
 * - the AI must be switched on by the user and have a key;
 * - at most [maxPerMinute] requests a minute, and at least [minGapMs] apart;
 * - an account problem (no credits, bad key) switches the AI off for the rest of the session;
 * - a network failure pauses it for [networkCooldownMs] instead of retrying.
 * When it refuses, the caller falls back to local commands and tells the user why.
 */
class CostGuard(
    private val clock: () -> Long,
    private val maxPerMinute: Int = 8,
    private val minGapMs: Long = 1_200L,
    private val networkCooldownMs: Long = 30_000L,
) {
    private val sent = ArrayDeque<Long>()
    private var blockedUntil = 0L
    private var blockedWhy: String? = null
    private var accountProblem: String? = null

    /** Why a request may not be sent now, or null when it may. */
    fun refusal(): String? {
        val now = clock()
        accountProblem?.let { return it }
        if (now < blockedUntil) return blockedWhy
        while (sent.isNotEmpty() && now - sent.first() >= 60_000L) sent.removeFirst()
        if (sent.size >= maxPerMinute) return "AI request limit reached for this minute, so only built-in commands work right now"
        return null
    }

    /** Waits needed before the next request may go, to keep them [minGapMs] apart. */
    fun waitMs(): Long = sent.lastOrNull()?.let { (it + minGapMs - clock()).coerceAtLeast(0L) } ?: 0L

    fun noteSent() {
        sent.addLast(clock())
    }

    fun noteFailure(message: String?) {
        when {
            isAccount(message) -> accountProblem =
                "The AI account can't be used (no credits or a bad key), so only built-in commands work until you fix it in Settings"
            isNetwork(message) -> {
                blockedUntil = clock() + networkCooldownMs
                blockedWhy = "The AI couldn't be reached, so only built-in commands work for the next few seconds"
            }
        }
    }

    companion object {
        fun isAccount(message: String?): Boolean {
            val m = message ?: return false
            return m.contains("credits", true) || m.contains("HTTP 401") || m.contains("HTTP 403") || m.contains("HTTP 402")
        }

        fun isNetwork(message: String?): Boolean {
            val m = message ?: return false
            return listOf("timeout", "timed out", "unable to resolve", "failed to connect", "network", "connection", "socket", "resolve", "reset", "HTTP 5", "HTTP 429", "HTTP 408")
                .any { m.contains(it, true) }
        }
    }
}

/** Applies [CostGuard] to every request [inner] would make. */
class GuardedPlanner(
    private val inner: Planner,
    private val guard: CostGuard,
    private val sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
) : Planner {
    override val name: String get() = inner.name

    override fun unavailable(): String? = inner.unavailable() ?: guard.refusal()

    override suspend fun warm() {
        if (unavailable() == null) inner.warm()
    }

    override suspend fun plan(request: PlanRequest, onMove: suspend (Move) -> Unit) {
        unavailable()?.let { throw OfflineException(it) }
        guard.waitMs().takeIf { it > 0 }?.let { sleep(it) }
        guard.noteSent()
        try {
            inner.plan(request, onMove)
        } catch (e: OfflineException) {
            throw e
        } catch (e: PlannerException) {
            guard.noteFailure(e.message)
            throw e
        }
    }
}
