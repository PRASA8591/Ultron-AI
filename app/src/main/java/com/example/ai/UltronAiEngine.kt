package com.example.ai

import android.util.Log
import com.example.core.CustomCommand
import com.example.core.PerformanceTracker
import com.example.core.PlannedAction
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
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "UltronAiEngine"
private const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
private const val FALLBACK_MODEL = "gemini-4-hydrogen"
private const val PRIMARY_TIMEOUT_MS = 10_000L
private const val FALLBACK_TIMEOUT_MS = 15_000L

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

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = ToolActionType.entries.map { it.name },
                description = "Safe structured Android action type."
            ),
            "target" to Schema.string(
                description = "App name, contact name, settings category, URL, camera mode, or media key."
            ),
            "query" to Schema.string(
                description = "Search query or destination."
            ),
            "message" to Schema.string(
                description = "Message body or memory value."
            ),
            "numericValue" to Schema.integer(
                description = "Optional 0-100 percentage for volume or brightness.",
                nullable = true,
            ),
        ),
        optionalProperties = listOf("query", "message", "numericValue"),
    )

    private val toolSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Natural conversational reply in the user's preferred language (default Sinhala). Place this first for low-latency streaming."
            ),
            "intent" to Schema.string(
                description = "Canonical UPPER_SNAKE_CASE intent (e.g. YOUTUBE_PLAY, FLASHLIGHT_ON, CALL_CONTACT, CLARIFY)."
            ),
            "targetApp" to Schema.string(
                description = "Primary target app context (youtube, whatsapp, chrome, maps, gmail, camera, or empty)."
            ),
            "query" to Schema.string(
                description = "Primary search query or destination."
            ),
            "contactName" to Schema.string(
                description = "Contact name for calls/messages."
            ),
            "message" to Schema.string(
                description = "Message content or memory value."
            ),
            "confidenceSufficient" to Schema.boolean(
                description = "True whenever the user's intent is understandable. False ONLY if essential info (like which song/contact) is genuinely missing."
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True for CALL_CONTACT, WHATSAPP_MESSAGE, SMS_MESSAGE, COMPOSE_EMAIL."
            ),
            "actions" to Schema.array(
                items = stepSchema,
                description = "0 to 4 safe executable steps. Empty array for pure conversation or clarification."
            ),
        ),
        optionalProperties = listOf("targetApp", "query", "contactName", "message"),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = toolSchema
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemInstruction(
        language: PreferredLanguage,
        style: ResponseStyle,
        memories: List<UltronMemory>,
        customCommands: List<CustomCommand>,
        activeAppContext: String,
    ): Content {
        val memoryBlock = if (memories.isEmpty()) "None" else {
            memories.take(15).joinToString("; ") { "${it.memoryKey}=${it.memoryValue}" }
        }
        val customBlock = if (customCommands.isEmpty()) "None" else {
            customCommands.filter { it.enabled }.take(10).joinToString("; ") {
                "'${it.triggerPhrase}'->${it.actionType}(${it.target})"
            }
        }
        val langRule = when (language) {
            PreferredLanguage.SINHALA -> "Respond in concise natural spoken Sinhala (සිංහල)."
            PreferredLanguage.ENGLISH -> "Respond in concise natural English."
            PreferredLanguage.MIXED -> "Respond in natural Sinhala-English mixed phrasing."
        }
        val contextLine = if (activeAppContext.isNotBlank()) {
            "Active app context: '$activeAppContext'."
        } else {
            ""
        }

        val instructions = """
            You are ULTRON, a fast, intelligent native Android personal AI assistant.
            Understand Sinhala, English, and mixed Sinhala-English naturally. $langRule Style: ${style.promptHint} $contextLine
            RULES:
            - Always put the `reply` field FIRST in JSON for streaming.
            - Execute understandable commands immediately. NEVER reply with generic "පැහැදිලි මදි" if the user's intent is clear.
            - Set `confidenceSufficient = false` and `actions = []` ONLY when essential information is genuinely missing (e.g. "play a song" without naming it -> ask which song in Sinhala).
            - Sensitive actions (`CALL_CONTACT`, `WHATSAPP_MESSAGE`, `SMS_MESSAGE`, `COMPOSE_EMAIL`): ALWAYS `requiresConfirmation = true`.
            - Use `YOUTUBE_PLAY`/`YOUTUBE_SEARCH` for YouTube music/videos, `CHROME_SEARCH` for web, `MAPS_SEARCH`/`MAPS_NAVIGATE` for Maps, `TORCH_ON`/`TORCH_OFF`/`TORCH_TOGGLE` for flashlight, `OPEN_VOICE_SETTINGS` for voice changes, `CANCEL_TASK` for stop/cancel, `DEVICE_INFO` for phone specs, `REMEMBER_FACT` to save facts.
            - Never emit code, shell commands, or security bypass claims.
            Memory: $memoryBlock
            Custom commands: $customBlock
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
        block: suspend (model: GenerativeModel, modelName: String) -> T,
    ): Pair<String, T> {
        try {
            return PRIMARY_MODEL to withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            PerformanceTracker.recordAiTimeout()
            Log.w(TAG, "$PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "$PRIMARY_MODEL hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return try {
            FALLBACK_MODEL to withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            PerformanceTracker.recordAiTimeout()
            throw e
        }
    }

    suspend fun processCommand(
        userText: String,
        history: List<AiConversationTurn>,
        language: PreferredLanguage,
        style: ResponseStyle,
        memories: List<UltronMemory>,
        customCommands: List<CustomCommand>,
        activeAppContext: String = "",
        onPartialReply: (String) -> Unit = {},
    ): Result<UltronToolCommand> {
        val startedAtMs = System.currentTimeMillis()
        var firstTokenMs: Long? = null

        return try {
            val sysInstruction = buildSystemInstruction(
                language = language,
                style = style,
                memories = memories,
                customCommands = customCommands,
                activeAppContext = activeAppContext,
            )
            // Primary: ultra-fast gemini-3.5-flash-lite with ThinkingLevel.MINIMAL (10s cap)
            val primary = Firebase.ai.generativeModel(
                modelName = PRIMARY_MODEL,
                generationConfig = buildConfig(ThinkingLevel.MINIMAL),
                systemInstruction = sysInstruction,
            )
            // Fallback: deeper reasoning gemini-4-hydrogen with ThinkingLevel.LOW (15s cap)
            val fallback = Firebase.ai.generativeModel(
                modelName = FALLBACK_MODEL,
                generationConfig = buildConfig(ThinkingLevel.LOW),
                systemInstruction = sysInstruction,
            )

            val chatHistory = history.takeLast(8).map { turn ->
                content(if (turn.isUser) "user" else "model") { text(turn.text) }
            }

            val (modelUsed, rawJson) = runWithFallback(primary, fallback) { model, modelName ->
                val chat = model.startChat(history = chatHistory)
                val buffer = StringBuilder()
                var lastStreamedReply = ""
                chat.sendMessageStream(userText).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        if (firstTokenMs == null) {
                            firstTokenMs = System.currentTimeMillis() - startedAtMs
                            PerformanceTracker.recordAiFirstToken(modelName, firstTokenMs!!)
                        }
                        buffer.append(delta)
                        val partial = extractStreamingReplyField(buffer.toString())
                        if (!partial.isNullOrBlank() && partial != lastStreamedReply) {
                            lastStreamedReply = partial
                            onPartialReply(partial)
                        }
                    }
                }
                buffer.toString()
            }

            val totalMs = System.currentTimeMillis() - startedAtMs
            PerformanceTracker.recordAiCompleted(modelUsed, totalMs, firstTokenMs)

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
        } catch (e: JSONException) {
            Log.e(TAG, "AI returned malformed JSON", e)
            Result.failure(
                IllegalStateException("AI පිළිතුර කියවීමේ දෝෂයක්. කරුණාකර නැවත උත්සාහ කරන්න.", e)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI call failed", e)
            Result.failure(IllegalStateException(toSinhalaError(e), e))
        }
    }

    private fun parseToolCommand(rawJson: String): UltronToolCommand {
        val cleaned = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val json = JSONObject(cleaned)
        val intent = json.optString("intent", "GENERAL").uppercase()
        val reply = json.optString("reply").ifBlank { "හරි, මම උදව් කරන්නම්." }
        val targetApp = json.optString("targetApp", "")
        val topQuery = json.optString("query", "")
        val contactName = json.optString("contactName", "")
        val topMessage = json.optString("message", "")
        val confidenceSufficient = json.optBoolean("confidenceSufficient", true)
        val rawRequiresConfirm = json.optBoolean("requiresConfirmation", false)

        val parsedSteps = mutableListOf<PlannedAction>()
        val actionsArray = json.optJSONArray("actions")
        if (actionsArray != null) {
            for (i in 0 until actionsArray.length().coerceAtMost(4)) {
                val obj = actionsArray.optJSONObject(i) ?: continue
                val typeRaw = obj.optString("type", ToolActionType.NONE.name)
                val stepType = ToolActionType.entries.firstOrNull { it.name == typeRaw } ?: continue
                if (stepType == ToolActionType.NONE) continue
                val stepTarget = obj.optString("target", "").ifBlank {
                    when (stepType) {
                        ToolActionType.CALL_CONTACT,
                        ToolActionType.WHATSAPP_MESSAGE,
                        ToolActionType.SMS_MESSAGE -> contactName
                        else -> targetApp
                    }
                }
                val stepQuery = obj.optString("query", "").ifBlank { topQuery }
                val stepMessage = obj.optString("message", "").ifBlank { topMessage }
                val stepNum = if (obj.has("numericValue") && !obj.isNull("numericValue")) {
                    obj.optInt("numericValue")
                } else null
                parsedSteps.add(
                    PlannedAction(
                        type = stepType,
                        target = stepTarget,
                        query = stepQuery,
                        message = stepMessage,
                        numericValue = stepNum,
                    )
                )
            }
        }

        val primaryStep = parsedSteps.firstOrNull()
        val primaryType = primaryStep?.type ?: if (!confidenceSufficient) ToolActionType.CLARIFY else ToolActionType.NONE
        val anySensitive = parsedSteps.any { it.type.sensitive } || primaryType.sensitive
        val requiresConfirm = rawRequiresConfirm || anySensitive

        return UltronToolCommand(
            intent = intent,
            reply = reply,
            actionType = primaryType,
            target = primaryStep?.target?.ifBlank { contactName.ifBlank { targetApp } } ?: contactName.ifBlank { targetApp },
            query = primaryStep?.query?.ifBlank { topQuery } ?: topQuery,
            message = primaryStep?.message?.ifBlank { topMessage } ?: topMessage,
            numericValue = primaryStep?.numericValue,
            requiresConfirmation = requiresConfirm,
            offlineSource = false,
            actions = if (confidenceSufficient) parsedSteps else emptyList(),
            needsClarification = !confidenceSufficient,
            contextApp = targetApp.lowercase(),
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

    companion object {
        /**
         * Incrementally extracts the decoded text of the JSON `"reply"` field as chunks stream in,
         * allowing live display before the closing brace of the response arrives.
         */
        internal fun extractStreamingReplyField(rawBuffer: String): String? {
            val keyIdx = rawBuffer.indexOf("\"reply\"")
            if (keyIdx < 0) return null
            val colonIdx = rawBuffer.indexOf(':', keyIdx + 7)
            if (colonIdx < 0) return null
            var i = colonIdx + 1
            while (i < rawBuffer.length && rawBuffer[i].isWhitespace()) i++
            if (i >= rawBuffer.length || rawBuffer[i] != '"') return null
            i++ // skip opening quote

            val out = StringBuilder()
            while (i < rawBuffer.length) {
                val c = rawBuffer[i]
                if (c == '\\') {
                    if (i + 1 >= rawBuffer.length) break
                    val next = rawBuffer[i + 1]
                    when (next) {
                        '"', '\\', '/' -> out.append(next)
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 5 < rawBuffer.length) {
                                val hex = rawBuffer.substring(i + 2, i + 6)
                                val code = hex.toIntOrNull(16)
                                if (code != null) {
                                    out.append(code.toChar())
                                    i += 6
                                    continue
                                }
                            }
                            break
                        }
                        else -> out.append(next)
                    }
                    i += 2
                } else if (c == '"') {
                    break
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
    }
}
