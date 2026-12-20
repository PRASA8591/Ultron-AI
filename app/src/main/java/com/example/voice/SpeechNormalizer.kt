package com.example.voice

import com.example.core.RecognitionCandidate

/**
 * Normalizes noisy Sinhala, English, and mixed speech recognition outputs,
 * applies custom user vocabulary corrections, and protects sensitive commands
 * from executing on low-confidence transcriptions.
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

        // Common artist / media term corrections
        Regex("(?i)\\b(arijith|arijit\\s*sin|arigit\\s*singh|arijeeth\\s*singh)\\b") to "Arijit Singh",
        Regex("අරිජිත්\\s*සිං|අරිජිත්\\s*සින්ග්") to "Arijit Singh",
        Regex("(?i)\\b(relax\\s*music|relaxing\\s*song)\\b") to "relaxing music",

        // Common Sinhala colloquial spacing normalization
        Regex("කොල්|කොල්ල") to "call",
        Regex("ප්ලේ\\s*කරන්න|ප්ලෙ\\s*කරන්න") to "play කරන්න",
        Regex("ඕපන්\\s*කරන්න|ඔපන්\\s*කරන්න") to "open කරන්න",
    )

    private val cancelPatterns = listOf(
        "නවත්තන්න", "නවත්වන්න", "අවලංගු", "මේක නවත්තන්න", "එපා",
        "stop", "cancel", "abort", "never mind",
    )

    private val sensitiveKeywords = listOf(
        "call", "ඇමතුම", "ඇමතුම්", "කෝල්", "whatsapp", "sms", "message", "පණිවිඩ", "යවන්න", "send",
    )

    fun isCancelCommand(text: String): Boolean {
        val lower = text.trim().lowercase()
        return cancelPatterns.any { lower == it || lower.contains(it) }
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
                clarificationSi = "කිසිම හඬක් පැහැදිලිව හඳුනාගත නොහැකි වුණා. කරුණාකර නැවත කියන්න.",
            )
        }

        val customTerms = customVocabularyCsv
            .split(",", "\n")
            .map { it.trim() }
            .filter { it.length >= 2 }

        // Choose the best candidate considering both confidence score and custom vocabulary hits
        var bestIdx = 0
        var bestRank = -1f
        for (i in rawMatches.indices) {
            val baseConf = if (confidenceScores != null && i < confidenceScores.size && confidenceScores[i] >= 0f) {
                confidenceScores[i]
            } else {
                // Unknown confidence from OEM recognizer: assign decreasing neutral rank
                (0.78f - i * 0.08f).coerceAtLeast(0.4f)
            }
            val vocabBoost = if (customTerms.any { rawMatches[i].contains(it, ignoreCase = true) }) 0.12f else 0f
            val rank = baseConf + vocabBoost
            if (rank > bestRank) {
                bestRank = rank
                bestIdx = i
            }
        }

        val chosenRaw = rawMatches[bestIdx].trim()
        val chosenConfidence = if (confidenceScores != null && bestIdx < confidenceScores.size && confidenceScores[bestIdx] >= 0f) {
            confidenceScores[bestIdx]
        } else {
            -1f // Unknown
        }

        var normalized = chosenRaw
        for ((regex, replacement) in phraseCorrections) {
            normalized = regex.replace(normalized, replacement)
        }

        // Apply case-preserving / typo-friendly custom vocabulary replacement
        for (term in customTerms) {
            if (normalized.equals(term, ignoreCase = true)) {
                normalized = term
            }
        }

        normalized = normalized.replace(Regex("\\s+"), " ").trim()

        val looksSensitive = sensitiveKeywords.any { normalized.contains(it, ignoreCase = true) }
        val isLowConf = (chosenConfidence in 0f..0.48f) ||
            (looksSensitive && chosenConfidence in 0f..0.62f)

        val isTooShortOrUnclear = normalized.length <= 1 ||
            normalized.all { !it.isLetterOrDigit() && it !in '\u0D80'..'\u0DFF' }

        val clarification = when {
            isTooShortOrUnclear -> "ඔබ කියපු දේ මට පැහැදිලි වුණේ නැහැ. කරුණාකර නැවත කියන්න."
            isLowConf && looksSensitive -> "මේ සංවේදී විධානය හරියටම ඇසුනේ නැහැ (\"$normalized\"). කරුණාකර නැවත පැහැදිලිව කියන්න."
            isLowConf -> "මට \"$normalized\" ලෙස ඇසුනා, නමුත් එය පැහැදිලි මදි. කරුණාකර නැවත කියන්නද?"
            else -> null
        }

        return RecognitionCandidate(
            rawText = chosenRaw,
            normalizedText = normalized,
            confidence = chosenConfidence,
            alternatives = rawMatches.filterIndexed { idx, _ -> idx != bestIdx }.take(4),
            usedLocale = usedLocale,
            lowConfidenceWarning = isLowConf || isTooShortOrUnclear,
            clarificationSi = clarification,
        )
    }
}
