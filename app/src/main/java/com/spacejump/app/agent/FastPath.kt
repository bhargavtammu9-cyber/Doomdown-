package com.spacejump.app.agent

/**
 * Plain "open X" and "search for Y on X" requests don't need the model: the app can open the
 * app, or its search results, straight away. Anything longer or less clear goes to the model.
 */
object FastPath {

    sealed interface Ask {
        data class Open(val app: String) : Ask
        data class Search(val app: String, val query: String) : Ask
    }

    private val openers = listOf("open", "launch", "start")
    private val fillers = setOf("please", "hey", "ok", "okay", "now", "just", "bro", "spacejump", "doomdown", "can", "could", "you", "the", "app")
    /** "Search for X in this app" names no app: the model works out what is meant. */
    private val notAnApp = setOf("this", "that", "here", "it", "my", "phone", "the", "screen", "page", "there", "chat")

    /** Words that mean there's more to do than one open or one search. */
    private val more = setOf("then", "after", "also", "split", "send", "message", "call", "book", "buy", "pay", "order", "tell", "read", "check", "share", "post")

    private val splitter = Regex("[^\\p{L}\\p{M}\\p{N}+#&']+")

    fun parse(text: String): Ask? {
        val all = text.split(splitter).filter { it.isNotEmpty() }
        val skip = all.indexOfFirst { val w = it.lowercase(); !(w in fillers || w == "i" || w == "want" || w == "to") }
        if (skip < 0) return null
        val original = all.drop(skip)
        val words = original.map { it.lowercase() }
        fun said(from: Int, to: Int) = original.subList(from, to).joinToString(" ")
        /** The app's name as said, without filler words. */
        fun name(from: Int, to: Int) = original.subList(from, to).filter { it.lowercase() !in fillers }
        if (words.size < 2 || words.size > 12) return null
        if (words.any { it in more }) return null

        // "search for Y on X", "search Y in X", "play Y on YouTube"
        if (words[0] == "search" || words[0] == "play") {
            val start = if (words.getOrNull(1) == "for") 2 else 1
            val at = (words.size - 1 downTo start + 1).firstOrNull { words[it] == "on" || words[it] == "in" } ?: return null
            if (at == words.lastIndex) return null
            val app = name(at + 1, words.size)
            if (app.isEmpty() || app.size > 3 || app.all { it.lowercase() in notAnApp }) return null
            if (words[0] == "play" && app.joinToString("").lowercase() != "youtube") return null
            return Ask.Search(app.joinToString(" "), said(start, at))
        }

        teluguOpen(original, words)?.let { return it }
        if (words[0] !in openers) return null
        val rest = words.drop(1)
        val and = rest.indexOf("and")
        if (and < 0) {
            val app = name(1, words.size)
            if (app.isEmpty() || app.size > 4 || app.all { it.lowercase() in notAnApp }) return null
            return Ask.Open(app.joinToString(" "))
        }
        // "open X and search for Y", with nothing after Y
        val app = name(1, 1 + and)
        val tail = rest.drop(and + 1)
        if (app.isEmpty() || app.size > 3 || tail.isEmpty() || "and" in tail) return null
        if (tail[0] != "search") return null
        val from = 1 + and + 1 + if (tail.getOrNull(1) == "for") 2 else 1
        if (from >= words.size) return null
        return Ask.Search(app.joinToString(" "), said(from, words.size))
    }

    /** Telugu and Tenglish put the verb last: "YouTube ఓపెన్ చెయ్యి", "WhatsApp తెరువు", "maps open cheyyi". */
    private val teluguOpeners = setOf("ఓపెన్", "తెరువు", "తెరవు", "తెరవండి", "తెరిచి", "open", "kholo")
    private val teluguVerbs = setOf("చెయ్యి", "చేయి", "చేయండి", "చెయ్", "చెయ్యండి", "చేయ్", "cheyyi", "cheyi", "chey", "cheyandi", "karo")

    private val objectMarks = setOf("ని", "ను", "ని‌")

    private fun teluguOpen(original: List<String>, words: List<String>): Ask? {
        var end = words.size
        while (end > 0 && words[end - 1] in teluguVerbs) end--
        if (end < 2 || words[end - 1] !in teluguOpeners || words[0] in openers) return null
        val app = original.subList(0, end - 1).filter { it.lowercase() !in fillers && it !in objectMarks }
        if (app.isEmpty() || app.size > 4 || app.all { it.lowercase() in notAnApp }) return null
        return Ask.Open(app.joinToString(" "))
    }
}
