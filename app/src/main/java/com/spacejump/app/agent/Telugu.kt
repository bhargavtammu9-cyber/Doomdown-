package com.spacejump.app.agent

/**
 * Writes Telugu script in Latin letters, roughly as it sounds ("యూట్యూబ్" → "yuutyuub"), so app
 * names said in Telugu can be matched against the English names apps have on the phone.
 */
object Telugu {
    private val vowels = mapOf(
        'అ' to "a", 'ఆ' to "aa", 'ఇ' to "i", 'ఈ' to "ii", 'ఉ' to "u", 'ఊ' to "uu", 'ఋ' to "ru",
        'ఎ' to "e", 'ఏ' to "e", 'ఐ' to "ai", 'ఒ' to "o", 'ఓ' to "o", 'ఔ' to "au",
    )
    private val signs = mapOf(
        'ా' to "aa", 'ి' to "i", 'ీ' to "ii", 'ు' to "u", 'ూ' to "uu", 'ృ' to "ru",
        'ె' to "e", 'ే' to "e", 'ై' to "ai", 'ొ' to "o", 'ో' to "o", 'ౌ' to "au",
    )
    private val consonants = mapOf(
        'క' to "k", 'ఖ' to "kh", 'గ' to "g", 'ఘ' to "gh", 'ఙ' to "n",
        'చ' to "ch", 'ఛ' to "ch", 'జ' to "j", 'ఝ' to "jh", 'ఞ' to "n",
        'ట' to "t", 'ఠ' to "th", 'డ' to "d", 'ఢ' to "dh", 'ణ' to "n",
        'త' to "t", 'థ' to "th", 'ద' to "d", 'ధ' to "dh", 'న' to "n",
        'ప' to "p", 'ఫ' to "f", 'బ' to "b", 'భ' to "bh", 'మ' to "m",
        'య' to "y", 'ర' to "r", 'ల' to "l", 'వ' to "v", 'శ' to "sh", 'ష' to "sh", 'స' to "s", 'హ' to "h",
        'ళ' to "l", 'ఱ' to "r",
    )
    private const val VIRAMA = '్'
    private const val ANUSVARA = 'ం'
    private const val VISARGA = 'ః'

    fun has(text: String) = text.any { it in '\u0C00'..'\u0C7F' }

    fun toLatin(text: String): String {
        if (!has(text)) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val next = text.getOrNull(i + 1)
            when {
                c in consonants -> {
                    out.append(consonants[c])
                    when {
                        next == VIRAMA -> i++
                        next != null && next in signs -> {
                            out.append(signs[next]); i++
                        }
                        // A final consonant has no sounded vowel in names ("బ్" and "బ" at the end).
                        next == null || !(next in consonants || next in vowels || next == ANUSVARA) -> Unit
                        else -> out.append('a')
                    }
                }
                c in vowels -> out.append(vowels[c])
                c == ANUSVARA -> out.append('n')
                c == VISARGA -> out.append('h')
                c == '\u200C' || c == '\u200D' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
