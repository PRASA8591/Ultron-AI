package com.example.voice

import com.example.core.RecognitionCandidate

/**
 * Normalizes noisy Sinhala, English, and mixed speech recognition outputs,
 * applies custom user vocabulary corrections, and NEVER rejects valid understandable
 * commands just because Android's recognizer returned a 0.0f / missing / low score.
 */
class SpeechNormalizer {

    private val phraseCorrections = listOf(
        // Wake word & assistant name variants
        Regex("(?i)\\b(hey\\s+)?(altron|ultro|altran|ultra\\s*on|ultrone)\\b") to "ULTRON",
        Regex("අල්ට්‍රෝන්|අල්ට්‍රොන්|උල්ට්‍රොන්") to "ULTRON",

        // Popular app name normalization
        Regex("(?i)\\b(u\\s*tube|you\\s*tub|youtub|yu\\s*tube)\\b") to "YouTube",
        Regex("යූටියුබ්|යුටියුබ්|යූ\\s*ටියුබ්") to "YouTube",
        Regex("(?i)\\b(what'?s\\s*up|whats\\s*app|watsapp|wattsapp)\\b") to "WhatsApp",
        Regex("වට්ස්ඇප්|වට්සැප්|වොට්ස්ඇප්") to "WhatsApp",
        Regex("(?i)\\b(face\\s*book|f\\s*b)\\b") to "Facebook",
        Regex("ෆේස්බුක්|ෆෙස්බුක්") to "Facebook",
        Regex("(?i)\\b(google\\s*map|map\\s*s)\\b") to "Maps",
        Regex("(?i)\\b(g\\s*mail|jee\\s*mail)\\b") to "Gmail",
        Regex("(?i)\\b(kroam|krome|croam)\\b") to "Chrome",
        Regex("(?i)\\b(blue\\s*tooth|blutooth)\\b") to "Bluetooth",
        Regex("(?i)\\b(wi\\s*fi|wy\\s*fi)\\b") to "Wi-Fi",

        // Common flashlight / device terms
        Regex("(?i)\\b(flash\\s*light|flsh\\s*light|flaslight)\\b") to "Flashlight",
        Regex("ෆ්ලෑෂ්\\s*ලයිට්|ෆ්ලෙෂ්\\s*ලයිට්|ෆ්ලෑෂ්\\s*ලයිට") to "Flashlight",

        // Common artist / media term corrections
        Regex("(?i)\\b(arijith|arijit\\s*sin|arigit\\s*singh|arijeeth\\s*singh)\\b") to "Arijit Singh",
        Regex("අරිජිත්\\s*සිං|අරිජිත්\\s*සින්ග්") to "Arijit Singh",
        Regex("(?i)\\b(relax\\s*music|relaxing\\s*song)\\b") to "relaxing music",

        // Common Sinhala colloquial spacing normalization
        Regex("කොල්|කොල්ල") to "call",
        Regex("ප්ලේ\\s*කරන්න|ප්ලෙ\\s*කරන්න") to "play කරන්න",
        Regex("ඕපන්\\s*කරන්න|ඔපන්\\s*කරන්න") to "open කරන්න",
        Regex("ඔන්\\s*කරන්න") to "on කරන්න",
        Regex("ඕෆ්\\s*කරන්න|ඔෆ්\\s*කරන්න") to "off කරන්න",
    )

    private val cancelPatterns = listOf(
        "නවත්තන්න", "නවත්වන්න", "අවලංගු", "මේක නවත්තන්න", "ඒක නවත්තන්න", "එපා",
        "stop", "cancel", "abort", "never mind",
    )

    private val recognizedActionHints = listOf(
        "flashlight", "torch", "ෆ්ලෑෂ්", "ටෝච්", "ලයිට්",
        "youtube", "whatsapp", "facebook", "messenger", "gmail", "chrome", "maps", "spotify", "telegram", "camera", "කැමරා",
        "bluetooth", "බ්ලූටූත්", "wifi", "wi-fi", "වයිෆයි", "settings", "සැකසුම්",
        "volume", "sound", "ශබ්ද", "සද්ද", "brightness", "දීප්ති",
        "battery", "බැටරි", "time", "date", "වේලාව", "වෙලාව", "දිනය", "device", "දුරකථන",
        "call", "ඇමතුම", "කෝල්", "අම්ම", "තාත්ත", "message", "sms", "පණිවිඩ",
        "song", "music", "play", "සින්දු", "ගීත", "arijit", "ජනප්‍රිය", "popular",
        "voice", "හඬ", "jarvis", "ultron", "open", "විවෘත", "නවත්තන්න", "cancel", "stop",
    )

    fun isCancelCommand(text: String): Boolean {
        val lower = text.trim().lowercase()
        return cancelPatterns.any { lower == it || lower.contains(it) }
    }

    /**
     * Checks whether a normalized transcript contains recognizable assistant intent/entities
     * so we never falsely reject a valid command due to low/zero provider confidence.
     */
    fun hasRecognizableIntentHints(text: String): Boolean {
        val lower = text.trim().lowercase()
        if (lower.length < 2) return false
        return recognizedActionHints.any { lower.contains(it) }
    }

    fun normalize(
        rawMatches: List<String>,
        confidenceScores: FloatArray?,
        customVocabularyCsv: String = "",
        usedLocale: String = "si-LK",
    ): RecognitionCandidate {
        if (rawMatches.isEmpty()) {
            return RecognitionCandidate(
                rawText = "",
                normalizedText = "",
                confidence = 0f,
                usedLocale = usedLocale,
                lowConfidenceWarning = true,
                clarificationSi = "කිසිම හඬක් ඇසුනේ නැහැ. කරුණාකර නැවත කියන්න.",
            )
        }

        val customTerms = customVocabularyCsv
            .split(",", "\n")
            .map { it.trim() }
            .filter { it.length >= 2 }

        // Rank candidates by confidence (when provided > 0), custom vocab hits, AND known intent hints
        var bestIdx = 0
        var bestRank = -1f
        for (i in rawMatches.indices) {
            val raw = rawMatches[i]
            val hasScore = confidenceScores != null && i < confidenceScores.size && confidenceScores[i] > 0f
            val baseConf = if (hasScore) {
                confidenceScores!![i]
            } else {
                // Android Sinhala SpeechRecognizer often emits 0.0f or omits confidence — treat neutrally!
                (0.80f - i * 0.06f).coerceAtLeast(0.45f)
            }
            val vocabBoost = if (customTerms.any { raw.contains(it, ignoreCase = true) }) 0.14f else 0f
            val intentBoost = if (hasRecognizableIntentHints(raw)) 0.18f else 0f
            val rank = baseConf + vocabBoost + intentBoost
            if (rank > bestRank) {
                bestRank = rank
                bestIdx = i
            }
        }

        val chosenRaw = rawMatches[bestIdx].trim()
        // Treat 0.0f from Android SpeechRecognizer as UNKNOWN (-1f), NOT "0% accurate"!
        val chosenConfidence = if (confidenceScores != null && bestIdx < confidenceScores.size && confidenceScores[bestIdx] > 0f) {
            confidenceScores[bestIdx]
        } else {
            -1f
        }

        var normalized = chosenRaw
        for ((regex, replacement) in phraseCorrections) {
            normalized = regex.replace(normalized, replacement)
        }

        for (term in customTerms) {
            if (normalized.equals(term, ignoreCase = true)) {
                normalized = term
            }
        }

        normalized = normalized.replace(Regex("\\s+"), " ").trim()

        val hasIntent = hasRecognizableIntentHints(normalized)
        val isPureNoise = normalized.length <= 1 ||
            normalized.all { !it.isLetterOrDigit() && it !in '\u0D80'..'\u0DFF' }

        // CRITICAL FIX: Never reject clear commands because of low/missing provider confidence!
        // Only warn if the transcript is pure noise OR (no recognizable intent AND genuinely terrible score < 0.25).
        val trulyUnclear = isPureNoise || (!hasIntent && chosenConfidence in 0.01f..0.24f)

        val clarification = when {
            isPureNoise -> "මට හඬ පැහැදිලිව ඇසුනේ නැහැ. කරුණාකර නැවත කියන්න."
            trulyUnclear -> "ඔයා කියපු දේ මට හරියටම තේරුණේ නැහැ — \"$normalized\" ගැන තව පැහැදිලි කරන්නද?"
            else -> null
        }

        return RecognitionCandidate(
            rawText = chosenRaw,
            normalizedText = normalized,
            confidence = chosenConfidence,
            alternatives = rawMatches.filterIndexed { idx, _ -> idx != bestIdx }.take(4),
            usedLocale = usedLocale,
            lowConfidenceWarning = trulyUnclear,
            clarificationSi = clarification,
        )
    }
}
