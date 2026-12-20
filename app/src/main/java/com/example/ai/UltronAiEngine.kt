package com.example.ai

import android.util.Log
import com.example.core.CustomCommand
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

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = ToolActionType.entries.map { it.name },
                description = "Safe structured Android action type for this step."
            ),
            "target" to Schema.string(
                description = "App name, contact name, settings category, URL, camera mode, or media control key."
            ),
            "query" to Schema.string(
                description = "Search query or destination (e.g. Arijit Singh songs, Colombo Fort)."
            ),
            "message" to Schema.string(
                description = "Message body for WhatsApp/SMS/Email, or memory value."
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
            "intent" to Schema.string(
                description = "Short snake_case intent identifier (e.g. youtube_play, call_contact, whatsapp_message, open_voice_settings, cancel_task, clarify)."
            ),
            "reply" to Schema.string(
                description = "Natural conversational response in the user's preferred language (default Sinhala)."
            ),
            "targetApp" to Schema.string(
                description = "Primary target app context (youtube, whatsapp, chrome, maps, gmail, camera, or empty)."
            ),
            "query" to Schema.string(
                description = "Primary search query or destination, if applicable."
            ),
            "contactName" to Schema.string(
                description = "Contact name for calls/messages, if applicable."
            ),
            "message" to Schema.string(
                description = "Message content for WhatsApp/SMS/Email or memory value."
            ),
            "confidenceSufficient" to Schema.boolean(
                description = "False if the user's request is ambiguous/unclear and you need to ask them to clarify instead of acting."
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True for sensitive actions (CALL_CONTACT, WHATSAPP_MESSAGE, SMS_MESSAGE, COMPOSE_EMAIL) or risky actions."
            ),
            "actions" to Schema.array(
                items = stepSchema,
                description = "Ordered list of 0 to 4 safe executable steps. Empty array for pure conversation or clarification."
            ),
        ),
        optionalProperties = listOf("targetApp", "query", "contactName", "message"),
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
        activeAppContext: String,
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
        val contextLine = if (activeAppContext.isNotBlank()) {
            "Active app context from previous turn: '$activeAppContext'. Interpret follow-up requests (like 'play Arijit Singh' or 'දැන් සින්දුවක් දාන්න') inside '$activeAppContext'."
        } else {
            "No active app context yet."
        }

        val instructions = """
            You are ULTRON, a calm, intelligent, futuristic native Android personal AI assistant and multi-step action planner.
            Understand Sinhala, English, and Sinhala-English mixed speech naturally without requiring exact phrasing.
            $langRule
            Style: ${style.promptHint}
            $contextLine

            ACTION PLANNING RULES:
            - Never emit arbitrary shell commands, code, or security bypass instructions.
            - Never claim to unlock lock screens, bypass PIN/biometrics, or bypass YouTube Premium/ads/WhatsApp security.
            - Return 1-4 structured steps in `actions` when the user wants device actions completed.
            - For YouTube songs/videos: prefer `[OPEN_APP(YouTube), YOUTUBE_SEARCH(query=...)]` or `YOUTUBE_PLAY(query=...)` so ULTRON navigates straight to the content instead of just the home screen.
            - For Chrome/web searches: use `CHROME_SEARCH(query=...)` or `OPEN_URL(target=...)`.
            - For Maps: use `MAPS_SEARCH(query=...)` or `MAPS_NAVIGATE(query=...)`.
            - For Camera: use `OPEN_CAMERA(target='photo' or 'video')`.
            - For changing ULTRON's voice: use `OPEN_VOICE_SETTINGS`.
            - For stopping/cancelling active tasks ("මේක නවත්තන්න"): use `CANCEL_TASK`.
            - For sensitive actions (`CALL_CONTACT`, `WHATSAPP_MESSAGE`, `SMS_MESSAGE`): ALWAYS set `requiresConfirmation = true`.
            - If the command is unclear or ambiguous, set `confidenceSufficient = false`, leave `actions = []`, and ask a polite Sinhala clarifying question in `reply`.
            - Remember facts using `REMEMBER_FACT` with `target` as label and `message` as value.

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
        activeAppContext: String = "",
    ): Result<UltronToolCommand> {
        return try {
            val sysInstruction = buildSystemInstruction(
                language = language,
                style = style,
                memories = memories,
                customCommands = customCommands,
                activeAppContext = activeAppContext,
            )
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

            val chatHistory = history.takeLast(10).map { turn ->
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
        val intent = json.optString("intent", "general")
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
}
