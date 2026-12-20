package com.example.ai

import android.util.Log
import com.example.core.CustomCommand
import com.example.core.PreferredLanguage
import com.example.core.ResponseStyle
import com.example.core.ToolActionType
import com.example.core.UltronMemory
import com.example.core.UltronToolCommand
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "UltronAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiConversationTurn(
    val isUser: Boolean,
    val text: String,
)

class UltronAiEngine {

    private val toolSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Natural conversational response in the user's preferred language (default Sinhala)."
            ),
            "action" to Schema.enumeration(
                values = ToolActionType.entries.map { it.name },
                description = "Structured safe Android tool action to invoke, or NONE for pure conversation."
            ),
            "target" to Schema.string(
                description = "App name, contact name, settings category (wifi, bluetooth, network, display, sound, battery, main), web search query, or memory key. Empty string if unused."
            ),
            "message" to Schema.string(
                description = "Prepared WhatsApp/SMS message text, or memory value to save. Empty string if unused."
            ),
            "numericValue" to Schema.integer(
                description = "Optional percentage 0-100 for VOLUME_SET or BRIGHTNESS_SET.",
                nullable = true
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True for sensitive actions (CALL_CONTACT, WHATSAPP_MESSAGE, SMS_MESSAGE) or when confirmation is safer."
            ),
        ),
        optionalProperties = listOf("numericValue"),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = toolSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemInstruction(
        language: PreferredLanguage,
        style: ResponseStyle,
        memories: List<UltronMemory>,
        customCommands: List<CustomCommand>,
    ): Content {
        val memoryBlock = if (memories.isEmpty()) {
            "None saved yet."
        } else {
            memories.take(20).joinToString("\n") { "- ${it.memoryKey}: ${it.memoryValue}" }
        }
        val customBlock = if (customCommands.isEmpty()) {
            "None."
        } else {
            customCommands.filter { it.enabled }.take(15).joinToString("\n") {
                "- Trigger '${it.triggerPhrase}' -> ${it.actionType} target='${it.target}'"
            }
        }
        val langRule = when (language) {
            PreferredLanguage.SINHALA -> "Always respond primarily in natural spoken Sinhala (සිංහල)."
            PreferredLanguage.ENGLISH -> "Respond in clear, natural English."
            PreferredLanguage.MIXED -> "Respond naturally in friendly Sinhala-English mixed phrasing."
        }

        val instructions = """
            You are ULTRON, a calm, intelligent, futuristic native Android personal AI assistant built for Sri Lankan and global Android users.
            Understand Sinhala, English, and Sinhala-English mixed commands naturally without requiring exact phrases.
            $langRule
            Style: ${style.promptHint}

            SECURITY & TOOL CALLING RULES:
            - Never emit code, shell commands, or bypass instructions.
            - Never claim to unlock the lock screen or bypass Android security/PIN/biometrics.
            - Choose ONLY one structured action from the allowed enum.
            - For CALL_CONTACT, WHATSAPP_MESSAGE, and SMS_MESSAGE: ALWAYS set requiresConfirmation=true and ask/inform the user in Sinhala before sending/calling.
            - For restricted toggles Android blocks (Wi-Fi/Bluetooth/Mobile Data toggles), use OPEN_SETTINGS with target 'wifi', 'bluetooth', or 'network' and explain clearly in Sinhala.
            - For REMEMBER_FACT, put a short label in 'target' and the fact in 'message'.

            User-approved Personal Memory:
            $memoryBlock

            User Custom Commands:
            $customBlock
        """.trimIndent()

        return content("system") { text(instructions) }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun processCommand(
        userText: String,
        history: List<AiConversationTurn>,
        language: PreferredLanguage,
        style: ResponseStyle,
        memories: List<UltronMemory>,
        customCommands: List<CustomCommand>,
    ): Result<UltronToolCommand> {
        return try {
            val sysInstruction = buildSystemInstruction(language, style, memories, customCommands)
            val primary = Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = buildConfig(ThinkingLevel.LOW),
                systemInstruction = sysInstruction,
            )
            val fallback = Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = buildConfig(ThinkingLevel.MINIMAL),
                systemInstruction = sysInstruction,
            )

            val chatHistory = history.takeLast(8).map { turn ->
                content(if (turn.isUser) "user" else "model") { text(turn.text) }
            }

            val rawJson = runWithFallback(primary, fallback) { model ->
                val chat = model.startChat(history = chatHistory)
                val buffer = StringBuilder()
                chat.sendMessageStream(userText).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("AI වෙතින් හිස් පිළිතුරක් ලැබුණා."))
            }

            Result.success(parseToolCommand(rawJson))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI generation timed out", e)
            Result.failure(
                IllegalStateException("AI ප්‍රතිචාරයට වැඩි වේලාවක් ගතවුණා. කරුණාකර නැවත උත්සාහ කරන්න.", e)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI call failed", e)
            Result.failure(IllegalStateException(toSinhalaError(e), e))
        }
    }

    private fun parseToolCommand(rawJson: String): UltronToolCommand {
        val json = JSONObject(rawJson)
        val reply = json.optString("reply").ifBlank { "හරි, මම උදව් කරන්නම්." }
        val actionRaw = json.optString("action", ToolActionType.NONE.name)
        val actionType = ToolActionType.entries.firstOrNull { it.name == actionRaw }
            ?: ToolActionType.NONE
        val target = json.optString("target", "")
        val message = json.optString("message", "")
        val numValue = if (json.has("numericValue") && !json.isNull("numericValue")) {
            json.optInt("numericValue")
        } else null
        val requiresConfirm = json.optBoolean("requiresConfirmation", false) || actionType.sensitive

        return UltronToolCommand(
            reply = reply,
            actionType = actionType,
            target = target,
            message = message,
            numericValue = numValue,
            requiresConfirmation = requiresConfirm,
            offlineSource = false,
        )
    }

    private fun toSinhalaError(e: Exception): String {
        val msg = e.message.orEmpty().lowercase()
        return when {
            "app check" in msg || "403" in msg ->
                "AI සේවා සත්‍යාපන දෝෂයක් (App Check 403). Firebase සැකසුම් පරීක්ෂා කරන්න."
            "quota" in msg || "429" in msg || "resource_exhausted" in msg ->
                "Gemini භාවිත සීමාව (Quota) තාවකාලිකව අවසන් වී ඇත. ටික වේලාවකින් නැවත උත්සාහ කරන්න."
            "unable to resolve host" in msg || "network" in msg || "offline" in msg ->
                "අන්තර්ජාල සම්බන්ධතාවය නොමැත. Offline මූලික විධාන තවමත් ක්‍රියාත්මක වේ."
            else -> "AI සම්බන්ධතා දෝෂය: ${e.localizedMessage ?: "නැවත උත්සාහ කරන්න."}"
        }
    }
}
