package com.se.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationHookEngineTest {

    @Test
    fun `pre tool use hook rewrites matching input and records inventory and traces`() {
        val session = HookSession()

        val handle = session.hooks.onPreToolUse(
            handler = { _ -> rewriteInput(mapOf("value" to "rewritten")) },
            match = matchTool("echo"),
            effects = setOf(HookEffect.REWRITE_INPUT),
            name = "EchoRewriteHook"
        )

        val inventory = session.listHooks(HookInventoryQuery(phase = HookPhase.PRE_TOOL_USE))
        assertEquals(1, inventory.size)
        assertEquals("EchoRewriteHook", inventory.first().name)
        assertTrue(inventory.first().isActive)

        val outcome = session.dispatchPreToolUse("echo", mapOf("value" to "original"))
        assertTrue(outcome.allowed)
        assertEquals("rewritten", outcome.finalInput["value"])

        val traces = session.listHookDispatchTraces(
            HookDispatchTraceQuery(phase = HookPhase.PRE_TOOL_USE, limit = 20)
        )
        assertEquals(1, traces.size)
        assertEquals(HookEffect.REWRITE_INPUT, traces.first().appliedEffect)
        assertEquals("original", traces.first().inputBefore["value"])
        assertEquals("rewritten", traces.first().inputAfter["value"])

        handle.dispose()
        assertFalse(handle.isActive)
        assertTrue(session.listHooks(HookInventoryQuery(phase = HookPhase.PRE_TOOL_USE)).isEmpty())
    }

    @Test
    fun `undeclared effect is ignored and reject stops dispatch chain`() {
        val session = HookSession()

        session.hooks.onPreToolUse(
            handler = { _ -> rewriteInput(mapOf("value" to "blocked_rewrite")) },
            match = matchTool("echo"),
            effects = setOf(HookEffect.ALLOW),
            name = "ReadOnlyHook"
        )

        session.hooks.onPreToolUse(
            handler = { _ -> rejectInput("Denied by policy") },
            match = matchTool("echo"),
            effects = setOf(HookEffect.REJECT),
            name = "RejectHook"
        )

        session.hooks.onPreToolUse(
            handler = { _ -> allowInput() },
            match = matchTool("echo"),
            effects = setOf(HookEffect.ALLOW),
            name = "AfterRejectHook"
        )

        val outcome = session.dispatchPreToolUse("echo", mapOf("value" to "original"))
        assertFalse(outcome.allowed)
        assertEquals("Denied by policy", outcome.rejectionReason)
        assertEquals("original", outcome.finalInput["value"])
        assertEquals(2, outcome.traces.size)
    }
}
