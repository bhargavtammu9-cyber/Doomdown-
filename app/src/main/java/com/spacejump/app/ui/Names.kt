package com.spacejump.app.ui

import com.spacejump.app.model.Models

object Names {
    private val models = linkedMapOf(
        Models.DEEPSEEK_FLASH to "DeepSeek V4.1 Flash",
        Models.GPT_TERRA to "GPT-6.1 Terra",
        Models.GEMINI_FLASH to "Gemini 3.5 Flash",
        Models.CLAUDE_OPUS to "Claude Opus 5.5",
    )

    val modelIds: List<String> get() = models.keys.toList()

    fun model(id: String): String = when {
        id.isBlank() -> "None"
        else -> models[id] ?: id.substringAfter('/')
    }

    val languages = linkedMapOf(
        "" to "Phone default",
        "en-IN" to "English (India)",
        "en-US" to "English (US)",
        "te-IN" to "Telugu",
        "hi-IN" to "Hindi",
        "ta-IN" to "Tamil",
        "kn-IN" to "Kannada",
    )

    fun language(code: String): String = languages[code] ?: code
}
