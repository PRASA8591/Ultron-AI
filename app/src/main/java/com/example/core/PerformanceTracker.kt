package com.example.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PerformanceMetrics(
    val lastRoute: String = "NONE",
    val lastModelUsed: String = "None",
    val lastLocalExecMs: Long = 0L,
    val lastAiFirstTokenMs: Long = 0L,
    val lastAiTotalMs: Long = 0L,
    val lastTtsSynthMs: Long = 0L,
    val lastTtsPlaybackStartMs: Long = 0L,
    val aiTimeoutCount: Int = 0,
    val localFastPathCount: Int = 0,
    val aiCallCount: Int = 0,
)

/**
 * Lightweight process-wide latency & route tracker for diagnosing response speed
 * across Local Fast Path, Gemini Streaming, and Neural/Device TTS.
 */
object PerformanceTracker {

    private val _metrics = MutableStateFlow(PerformanceMetrics())
    val metrics: StateFlow<PerformanceMetrics> = _metrics.asStateFlow()

    fun recordLocalExecution(durationMs: Long) {
        val cur = _metrics.value
        _metrics.value = cur.copy(
            lastRoute = "LOCAL_FAST_PATH",
            lastModelUsed = "Engine A (Local)",
            lastLocalExecMs = durationMs.coerceAtLeast(0L),
            localFastPathCount = cur.localFastPathCount + 1,
        )
    }

    fun recordAiFirstToken(modelName: String, ttftMs: Long) {
        val cur = _metrics.value
        _metrics.value = cur.copy(
            lastRoute = "GEMINI_STREAM",
            lastModelUsed = modelName,
            lastAiFirstTokenMs = ttftMs.coerceAtLeast(0L),
        )
    }

    fun recordAiCompleted(modelName: String, totalMs: Long, firstTokenMs: Long? = null) {
        val cur = _metrics.value
        _metrics.value = cur.copy(
            lastRoute = "GEMINI_STREAM",
            lastModelUsed = modelName,
            lastAiTotalMs = totalMs.coerceAtLeast(0L),
            lastAiFirstTokenMs = firstTokenMs?.coerceAtLeast(0L) ?: cur.lastAiFirstTokenMs,
            aiCallCount = cur.aiCallCount + 1,
        )
    }

    fun recordAiTimeout() {
        val cur = _metrics.value
        _metrics.value = cur.copy(aiTimeoutCount = cur.aiTimeoutCount + 1)
    }

    fun recordTtsSynthesis(durationMs: Long) {
        _metrics.value = _metrics.value.copy(lastTtsSynthMs = durationMs.coerceAtLeast(0L))
    }

    fun recordTtsPlaybackStart(durationMs: Long) {
        _metrics.value = _metrics.value.copy(lastTtsPlaybackStartMs = durationMs.coerceAtLeast(0L))
    }

    fun resetForTest() {
        _metrics.value = PerformanceMetrics()
    }
}
