package io.github.mangi.eta.agent.runtime.ipc

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AgentRuntimeAndroid12BundleCompatTest {
    @Test
    fun completedRunBundlesRoundTripOnAndroid12() {
        val completedRuns = listOf(
            AgentRuntimeWire.CompletedRun(
                handoff = AgentRuntimeWire.EntryHandoff(
                    id = "android12-run",
                    source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                    payload = "conversation",
                ),
                result = AgentRuntimeWire.RunResult(
                    runId = "android12-run",
                    ok = true,
                    content = "completed",
                ),
                createdAt = 123L,
            ),
        )

        val restored = AgentRuntimeWire.completedRunsFromBundle(
            AgentRuntimeWire.completedRunsToBundle(completedRuns),
        )

        assertEquals("android12-run", restored.single().handoff.id)
        assertEquals("android12-run", restored.single().result.runId)
        assertEquals("completed", restored.single().result.content)
    }
}
