package com.example.core

import com.example.phonecontrol.ActionExecutionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import java.util.UUID

/**
 * Reusable Multi-Step Task Execution Engine.
 * Tracks PENDING -> RUNNING -> WAITING_FOR_USER -> COMPLETED / FAILED / CANCELLED states,
 * supports cancellation, timeouts, step-level retries, and honest verification statuses.
 */
class TaskExecutionEngine(
    private val stepExecutor: suspend (PlannedAction) -> ActionExecutionResult,
    private val onProgressSi: (String) -> Unit = {},
) {
    @Volatile
    private var cancelRequested = false

    private val _activeRecord = MutableStateFlow<TaskExecutionRecord?>(null)
    val activeRecord: StateFlow<TaskExecutionRecord?> = _activeRecord.asStateFlow()

    private val _history = MutableStateFlow<List<TaskExecutionRecord>>(emptyList())
    val history: StateFlow<List<TaskExecutionRecord>> = _history.asStateFlow()

    fun requestCancel() {
        cancelRequested = true
        val current = _activeRecord.value
        if (current != null && (current.overallState == TaskState.RUNNING || current.overallState == TaskState.PENDING)) {
            val updated = current.copy(
                overallState = TaskState.CANCELLED,
                summarySi = "කාර්යය ඔබගේ ඉල්ලීම මත අවලංගු කළා.",
                steps = current.steps.map { step ->
                    if (step.state == TaskState.PENDING || step.state == TaskState.RUNNING) {
                        step.copy(state = TaskState.CANCELLED, detailSi = "අවලංගු කළා")
                    } else step
                },
            )
            _activeRecord.value = updated
            appendHistory(updated)
            UltronRuntimeBus.taskActive.value = false
            UltronRuntimeBus.taskProgressText.value = updated.summarySi
        }
    }

    suspend fun executePlan(
        commandText: String,
        plan: UltronToolCommand,
        perStepTimeoutMs: Long = 10_000L,
    ): TaskExecutionRecord {
        cancelRequested = false
        val actions = plan.effectiveActions()
        if (actions.isEmpty()) {
            val record = TaskExecutionRecord(
                id = UUID.randomUUID().toString(),
                commandText = commandText,
                intent = plan.intent,
                overallState = if (plan.needsClarification) TaskState.WAITING_FOR_USER else TaskState.COMPLETED,
                steps = emptyList(),
                summarySi = plan.reply,
            )
            _activeRecord.value = record
            appendHistory(record)
            return record
        }

        val initialSteps = actions.mapIndexed { idx, action ->
            TaskStepStatus(index = idx, action = action, state = TaskState.PENDING)
        }
        var current = TaskExecutionRecord(
            id = UUID.randomUUID().toString(),
            commandText = commandText,
            intent = plan.intent,
            overallState = TaskState.RUNNING,
            steps = initialSteps,
            summarySi = "කාර්යය ආරම්භ කරමින් පවතී...",
        )
        _activeRecord.value = current
        UltronRuntimeBus.taskActive.value = true

        val mutableSteps = initialSteps.toMutableList()
        var overallState = TaskState.COMPLETED
        val summaryParts = mutableListOf<String>()

        for (i in actions.indices) {
            if (cancelRequested) {
                overallState = TaskState.CANCELLED
                for (j in i until mutableSteps.size) {
                    mutableSteps[j] = mutableSteps[j].copy(state = TaskState.CANCELLED, detailSi = "අවලංගු කළා")
                }
                break
            }

            val action = actions[i]
            val stepLabel = "${i + 1}/${actions.size}: ${action.type.labelSi}"
            mutableSteps[i] = mutableSteps[i].copy(state = TaskState.RUNNING, detailSi = "ක්‍රියාත්මක වෙමින්...")
            current = current.copy(steps = mutableSteps.toList(), summarySi = stepLabel)
            _activeRecord.value = current
            UltronRuntimeBus.taskProgressText.value = stepLabel
            onProgressSi(stepLabel)

            // Retry once on transient failure
            var result: ActionExecutionResult? = null
            var lastError: String? = null
            for (attempt in 0..1) {
                try {
                    result = withTimeout(perStepTimeoutMs) { stepExecutor(action) }
                    if (result.success || attempt == 1) break
                } catch (e: TimeoutCancellationException) {
                    lastError = "පියවර සඳහා වැඩි වේලාවක් ගතවුණා."
                    if (attempt == 1) break
                } catch (e: CancellationException) {
                    cancelRequested = true
                    throw e
                } catch (e: Exception) {
                    lastError = e.localizedMessage ?: "ක්‍රියාත්මක කිරීමේ දෝෂයක්."
                    if (attempt == 1) break
                }
            }

            val finalStepResult = result ?: ActionExecutionResult(
                success = false,
                messageSi = lastError ?: "පියවර අසාර්ථක වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )

            val stepState = if (finalStepResult.success) TaskState.COMPLETED else TaskState.FAILED
            mutableSteps[i] = mutableSteps[i].copy(
                state = stepState,
                verification = finalStepResult.verification,
                detailSi = finalStepResult.messageSi,
            )
            summaryParts.add(finalStepResult.messageSi)
            current = current.copy(steps = mutableSteps.toList(), summarySi = finalStepResult.messageSi)
            _activeRecord.value = current

            if (!finalStepResult.success) {
                overallState = TaskState.FAILED
                break
            }
        }

        val finalSummary = when {
            overallState == TaskState.CANCELLED -> "කාර්යය අවලංගු කළා."
            summaryParts.isNotEmpty() -> summaryParts.last()
            else -> plan.reply
        }

        val finished = current.copy(
            overallState = overallState,
            steps = mutableSteps.toList(),
            summarySi = finalSummary,
        )
        _activeRecord.value = finished
        appendHistory(finished)
        UltronRuntimeBus.taskActive.value = false
        UltronRuntimeBus.taskProgressText.value = finalSummary
        return finished
    }

    private fun appendHistory(record: TaskExecutionRecord) {
        _history.value = (listOf(record) + _history.value).take(25)
    }
}
