package com.spacejump.app.agent

object Words {
    private val splitter = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private val camel = Regex("(?<=\\p{Ll})(?=\\p{Lu})")

    fun of(text: String): List<String> =
        text.replace(camel, " ").lowercase().split(splitter).filter { it.isNotEmpty() }

    fun same(a: String, b: String): Boolean = of(a) == of(b)

    fun containsPhrase(words: List<String>, phrase: List<String>): Boolean {
        if (phrase.isEmpty() || words.size < phrase.size) return false
        for (start in 0..words.size - phrase.size) {
            if (words.subList(start, start + phrase.size) == phrase) return true
        }
        return false
    }
}
