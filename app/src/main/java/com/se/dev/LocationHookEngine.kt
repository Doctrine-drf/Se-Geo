package com.se.dev

import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class HookPhase(val wireName: String) {
    PRE_TOOL_USE("PreToolUse"),
    POST_TOOL_USE("PostToolUse")
}

enum class HookEffect {
    REWRITE_INPUT,
    ALLOW,
    REJECT
}

data class HookPayload(
    val toolName: String,
    val input: Map<String, Any?>,
    val metadata: Map<String, String> = emptyMap()
)

data class HookDecision(
    val effect: HookEffect,
    val rewrittenInput: Map<String, Any?>? = null,
    val reason: String? = null
)

fun interface HookMatcher {
    fun matches(payload: HookPayload): Boolean
}

class DescribedHookMatcher(
    val description: String,
    private val predicate: (HookPayload) -> Boolean
) : HookMatcher {
    override fun matches(payload: HookPayload): Boolean = predicate(payload)
}

fun matchTool(toolName: String): DescribedHookMatcher =
    DescribedHookMatcher("tool == \"$toolName\"") { payload -> payload.toolName == toolName }

fun matchAny(): DescribedHookMatcher =
    DescribedHookMatcher("*") { true }

fun rewriteInput(updates: Map<String, Any?>): HookDecision =
    HookDecision(effect = HookEffect.REWRITE_INPUT, rewrittenInput = updates)

fun allowInput(reason: String? = null): HookDecision =
    HookDecision(effect = HookEffect.ALLOW, reason = reason)

fun rejectInput(reason: String): HookDecision =
    HookDecision(effect = HookEffect.REJECT, reason = reason)

data class HookInventoryQuery(
    val phase: HookPhase? = null,
    val activeOnly: Boolean = true
)

data class HookDispatchTraceQuery(
    val phase: HookPhase? = null,
    val toolName: String? = null,
    val limit: Int = 20
)

data class HookInventoryItem(
    val id: String,
    val name: String,
    val phase: HookPhase,
    val matcherDescription: String,
    val declaredEffects: Set<HookEffect>,
    val isActive: Boolean,
    val hitCount: Long
)

data class HookDispatchTrace(
    val traceId: Long,
    val timestampMs: Long,
    val phase: HookPhase,
    val toolName: String,
    val hookId: String,
    val hookName: String,
    val matched: Boolean,
    val appliedEffect: HookEffect,
    val inputBefore: Map<String, Any?>,
    val inputAfter: Map<String, Any?>,
    val durationMicros: Long,
    val note: String? = null
)

data class HookDispatchOutcome(
    val allowed: Boolean,
    val finalInput: Map<String, Any?>,
    val rejectionReason: String? = null,
    val traces: List<HookDispatchTrace>
)

class HookHandle internal constructor(
    val id: String,
    val phase: HookPhase,
    private val onDispose: (String) -> Unit
) {
    @Volatile
    var isActive: Boolean = true
        private set

    fun dispose() {
        if (isActive) {
            isActive = false
            onDispose(id)
        }
    }
}

internal data class RegisteredHook(
    val id: String,
    val name: String,
    val phase: HookPhase,
    val matcher: HookMatcher,
    val matcherDescription: String,
    val declaredEffects: Set<HookEffect>,
    val handler: (HookPayload) -> HookDecision,
    @Volatile var isActive: Boolean = true,
    val hitCount: AtomicLong = AtomicLong(0L)
)

class HookRegistry internal constructor(
    private val onRegister: (RegisteredHook) -> Unit,
    private val onDispose: (String) -> Unit
) {
    fun onPreToolUse(
        handler: (HookPayload) -> HookDecision,
        match: HookMatcher = matchAny(),
        effects: Set<HookEffect> = setOf(HookEffect.ALLOW, HookEffect.REWRITE_INPUT, HookEffect.REJECT),
        name: String = "PreToolUseHook"
    ): HookHandle = register(HookPhase.PRE_TOOL_USE, name, match, effects, handler)

    fun onPostToolUse(
        handler: (HookPayload) -> HookDecision,
        match: HookMatcher = matchAny(),
        effects: Set<HookEffect> = setOf(HookEffect.ALLOW),
        name: String = "PostToolUseHook"
    ): HookHandle = register(HookPhase.POST_TOOL_USE, name, match, effects, handler)

    private fun register(
        phase: HookPhase,
        name: String,
        match: HookMatcher,
        effects: Set<HookEffect>,
        handler: (HookPayload) -> HookDecision
    ): HookHandle {
        val id = "hk_${UUID.randomUUID().toString().take(8)}"
        val desc = (match as? DescribedHookMatcher)?.description ?: "custom"
        val hook = RegisteredHook(
            id = id,
            name = name,
            phase = phase,
            matcher = match,
            matcherDescription = desc,
            declaredEffects = effects.toSet(),
            handler = handler
        )
        onRegister(hook)
        return HookHandle(id = id, phase = phase, onDispose = onDispose)
    }
}

class HookSession(
    private val maxTraceHistory: Int = 200
) {
    private val lock = Any()
    private val registeredHooks = mutableListOf<RegisteredHook>()
    private val traceHistory = ArrayDeque<HookDispatchTrace>()
    private val traceSequence = AtomicLong(1L)

    val hooks: HookRegistry = HookRegistry(
        onRegister = { hook ->
            synchronized(lock) {
                registeredHooks.add(hook)
            }
        },
        onDispose = { id ->
            synchronized(lock) {
                registeredHooks.find { it.id == id }?.isActive = false
            }
        }
    )

    fun dispatchPreToolUse(
        toolName: String,
        initialInput: Map<String, Any?>,
        metadata: Map<String, String> = emptyMap()
    ): HookDispatchOutcome = dispatch(HookPhase.PRE_TOOL_USE, toolName, initialInput, metadata)

    fun dispatchPostToolUse(
        toolName: String,
        input: Map<String, Any?>,
        metadata: Map<String, String> = emptyMap()
    ): HookDispatchOutcome = dispatch(HookPhase.POST_TOOL_USE, toolName, input, metadata)

    private fun dispatch(
        phase: HookPhase,
        toolName: String,
        initialInput: Map<String, Any?>,
        metadata: Map<String, String>
    ): HookDispatchOutcome {
        val snapshotHooks = synchronized(lock) {
            registeredHooks.filter { it.phase == phase && it.isActive }
        }

        val currentInput = initialInput.toMutableMap()
        var allowed = true
        var rejectionReason: String? = null
        val stepTraces = mutableListOf<HookDispatchTrace>()

        for (hook in snapshotHooks) {
            val payload = HookPayload(
                toolName = toolName,
                input = currentInput.toMap(),
                metadata = metadata
            )
            val startNanos = System.nanoTime()
            val matched = hook.matcher.matches(payload)

            if (!matched) {
                val trace = HookDispatchTrace(
                    traceId = traceSequence.getAndIncrement(),
                    timestampMs = System.currentTimeMillis(),
                    phase = phase,
                    toolName = toolName,
                    hookId = hook.id,
                    hookName = hook.name,
                    matched = false,
                    appliedEffect = HookEffect.ALLOW,
                    inputBefore = payload.input,
                    inputAfter = payload.input,
                    durationMicros = (System.nanoTime() - startNanos) / 1_000L,
                    note = "Skipped (matcher mismatch)"
                )
                stepTraces.add(trace)
                continue
            }

            hook.hitCount.incrementAndGet()
            val decision = try {
                hook.handler(payload)
            } catch (t: Throwable) {
                HookDecision(effect = HookEffect.REJECT, reason = t.message ?: "Hook execution error")
            }

            val beforeSnapshot = currentInput.toMap()
            var appliedEffect = decision.effect
            var note = decision.reason

            if (decision.effect !in hook.declaredEffects) {
                appliedEffect = HookEffect.ALLOW
                note = "Effect ${decision.effect} diabaikan karena tidak dideklarasikan di effects"
            } else {
                when (decision.effect) {
                    HookEffect.REWRITE_INPUT -> {
                        decision.rewrittenInput?.let { updates ->
                            currentInput.putAll(updates)
                        }
                        if (note == null) {
                            note = "Rewrote ${decision.rewrittenInput?.keys?.joinToString(", ").orEmpty()}"
                        }
                    }
                    HookEffect.REJECT -> {
                        allowed = false
                        rejectionReason = decision.reason ?: "Rejected by ${hook.name}"
                    }
                    HookEffect.ALLOW -> Unit
                }
            }

            val trace = HookDispatchTrace(
                traceId = traceSequence.getAndIncrement(),
                timestampMs = System.currentTimeMillis(),
                phase = phase,
                toolName = toolName,
                hookId = hook.id,
                hookName = hook.name,
                matched = true,
                appliedEffect = appliedEffect,
                inputBefore = beforeSnapshot,
                inputAfter = currentInput.toMap(),
                durationMicros = (System.nanoTime() - startNanos) / 1_000L,
                note = note
            )
            stepTraces.add(trace)

            if (!allowed) break
        }

        synchronized(lock) {
            for (trace in stepTraces) {
                traceHistory.addFirst(trace)
                while (traceHistory.size > maxTraceHistory) {
                    traceHistory.removeLast()
                }
            }
        }

        return HookDispatchOutcome(
            allowed = allowed,
            finalInput = currentInput.toMap(),
            rejectionReason = rejectionReason,
            traces = stepTraces
        )
    }

    fun listHooks(query: HookInventoryQuery = HookInventoryQuery()): List<HookInventoryItem> {
        return synchronized(lock) {
            registeredHooks
                .asSequence()
                .filter { hook ->
                    (query.phase == null || hook.phase == query.phase) &&
                        (!query.activeOnly || hook.isActive)
                }
                .map { hook ->
                    HookInventoryItem(
                        id = hook.id,
                        name = hook.name,
                        phase = hook.phase,
                        matcherDescription = hook.matcherDescription,
                        declaredEffects = hook.declaredEffects,
                        isActive = hook.isActive,
                        hitCount = hook.hitCount.get()
                    )
                }
                .toList()
        }
    }

    fun listHookDispatchTraces(
        query: HookDispatchTraceQuery = HookDispatchTraceQuery()
    ): List<HookDispatchTrace> {
        val safeLimit = query.limit.coerceAtLeast(0)
        return synchronized(lock) {
            traceHistory
                .asSequence()
                .filter { trace ->
                    (query.phase == null || trace.phase == query.phase) &&
                        (query.toolName == null || trace.toolName == query.toolName)
                }
                .take(safeLimit)
                .toList()
        }
    }

    fun clearTraces() {
        synchronized(lock) {
            traceHistory.clear()
        }
    }
}
