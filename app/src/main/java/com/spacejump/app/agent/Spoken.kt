package com.spacejump.app.agent

/**
 * The assistant's own fixed sentences, in the speech language. Answers from the AI model come
 * already in the user's language; these are the built-in ones.
 */
object Spoken {
    private val telugu = mapOf(
        "I'm listening." to "వింటున్నాను.",
        "Yes?" to "చెప్పండి?",
        "Done." to "అయిపోయింది.",
        "Closed." to "మూసేశాను.",
        "Okay, I'll stay quiet." to "సరే, మౌనంగా ఉంటాను.",
        "Okay, I'll talk." to "సరే, మాట్లాడతాను.",
        "Okay, waiting." to "సరే, ఆగుతున్నాను.",
        "Carrying on." to "కొనసాగిస్తున్నాను.",
        "Okay. What should I do instead?" to "సరే. బదులుగా ఏం చేయాలి?",
        "The phone didn't let me do that." to "ఫోన్ దానికి అనుమతించలేదు.",
        "Something went wrong." to "ఏదో తప్పు జరిగింది.",
        "I couldn't reach the AI just now." to "ఇప్పుడు AI అందుబాటులో లేదు.",
        "Hands-free is on. Say Hey DOOMDOWN when you need me." to "హ్యాండ్స్ ఫ్రీ ఆన్ అయింది. అవసరమైనప్పుడు హే డూమ్‌డౌన్ అనండి.",
        "That needs the AI assistant, which is off. I can open apps, scroll, go back or go home." to
            "దానికి AI అసిస్టెంట్ కావాలి, అది ఆఫ్‌లో ఉంది. యాప్‌లు తెరవడం, స్క్రోల్, వెనక్కి, హోమ్ చేయగలను.",
        "That's enough AI requests for this minute. Phone commands still work." to
            "ఈ నిమిషానికి AI అభ్యర్థనలు చాలు. ఫోన్ కమాండ్‌లు పనిచేస్తాయి.",
        "The AI account isn't working. Phone commands still work." to "AI ఖాతా పనిచేయడం లేదు. ఫోన్ కమాండ్‌లు పనిచేస్తాయి.",
        "Sorry, I didn't catch that." to "క్షమించండి, సరిగ్గా వినపడలేదు.",
        "Listening paused. Tap Talk to resume." to "వినడం ఆపాను. మళ్ళీ మొదలుపెట్టడానికి Talk నొక్కండి.",
        "DOOMDOWN is listening." to "డూమ్‌డౌన్ వింటోంది.",
        "I need an OpenRouter key for that. I can still open apps, scroll, go back or go home." to
            "దానికి OpenRouter కీ కావాలి. యాప్‌లు తెరవడం, స్క్రోల్, వెనక్కి, హోమ్ మాత్రం చేయగలను.",
        "No internet right now. I can still open apps, scroll, go back or go home." to
            "ఇప్పుడు ఇంటర్నెట్ లేదు. యాప్‌లు తెరవడం, స్క్రోల్, వెనక్కి, హోమ్ మాత్రం చేయగలను.",
    )

    fun inLanguage(text: String, language: String): String =
        if (language.startsWith("te")) telugu[text] ?: text else text
}
