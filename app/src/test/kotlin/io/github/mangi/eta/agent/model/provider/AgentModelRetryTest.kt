package io.github.mangi.eta.agent.model.provider

import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.ipc.AgentEvent
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class AgentModelRetryTest {
    @Test
    fun retriesAreBoundedAndBackoffCapsAtEightSeconds() {
        val delays = mutableListOf<Long>()
        val retry = AgentModelRetry { _, delay -> delays += delay }
        var calls = 0
        val failure = assertThrows(AgentModelFailure::class.java) {
            complete(retry, provider { _, _ -> calls++; throw SocketTimeoutException("timeout") })
        }
        assertEquals(101, calls)
        assertEquals(100, delays.size)
        assertEquals(listOf(2_000L, 4_000L, 8_000L), delays.take(3))
        assertTrue(delays.drop(2).all { it == 8_000L })
        assertTrue(failure.message.orEmpty().contains("已重试 100 次"))
        delays.clear()
        calls = 0
        val result = complete(retry, provider { _, _ ->
            if (calls++ == 0) throw IOException("connection reset")
            response()
        })
        assertEquals(2, result.round)
        assertEquals(listOf(2_000L), delays)
    }

    @Test
    fun retriesEmptySuccessfulResponsesAsTransientFailures() {
        val delays = mutableListOf<Long>()
        val retry = AgentModelRetry { _, delay -> delays += delay }
        var calls = 0
        val result = complete(
            retry,
            provider { _, _ ->
                if (calls++ == 0) {
                    ProviderResponse(JSONObject().put("content", "").put("finish_reason", "stop"))
                } else response()
            },
            validateResponse = { response ->
                if (response.assistantMessage.optString("content").isBlank()) {
                    throw AgentModelFailure("MODEL_EMPTY_RESPONSE", true, "空回复")
                }
            },
        )
        assertEquals(2, calls)
        assertEquals(2, result.round)
        assertEquals(listOf(2_000L), delays)
    }

    @Test
    fun retryNoticeIncludesRedactedProviderDiagnostic() {
        val events = mutableListOf<AgentEvent>()
        var calls = 0
        complete(
            AgentModelRetry { _, _ -> },
            provider { _, _ ->
                if (calls++ == 0) {
                    throw AgentModelFailure.http(
                        503,
                        """{"error":{"message":"upstream temporarily unavailable"}}""",
                    )
                }
                response()
            },
            onEvent = { events += it },
        )
        val retry = events.filterIsInstance<AgentEvent.ModelRetryScheduled>().single()
        assertTrue(retry.displayMessage.contains("upstream temporarily unavailable"))
        assertTrue(retry.displayMessage.contains("(server response:"))
    }

    @Test
    fun retriesEveryHttp429IncludingQuotaTaggedResponses() {
        val delays = mutableListOf<Long>()
        val retry = AgentModelRetry { _, delay -> delays += delay }
        var calls = 0
        val result = complete(retry, provider { _, _ ->
            if (calls++ == 0) {
                throw AgentModelFailure.http(
                    429,
                    """{"error":{"code":"insufficient_quota","message":"temporary overload"}}""",
                )
            }
            response()
        })

        assertEquals(2, calls)
        assertEquals(2, result.round)
        assertEquals(listOf(2_000L), delays)
    }

    @Test
    fun cancellationDuringBackoffStopsBeforeAnotherRequest() {
        val controller = AgentRunController()
        var calls = 0
        assertThrows(AgentRunCancelledException::class.java) {
            complete(
                AgentModelRetry { control, _ -> control.cancel() },
                provider { _, _ -> calls++; throw SocketTimeoutException() },
                controller,
            )
        }
        assertEquals(1, calls)
    }

    @Test
    fun callbackFailuresDoNotReplayButTransientHostedToolFailuresRetry() {
        val noRetry = AgentModelRetry { _, _ -> fail("不应重试") }
        val callbackFailure = IOException("checkpoint write failed")
        val thrown = assertThrows(IOException::class.java) {
            complete(noRetry, provider { _, emit ->
                emit(ProviderEvent.RequestStarted)
                response()
            }, onProviderEvent = { _, _ -> throw callbackFailure })
        }
        assertSame(callbackFailure, thrown)
        var hostedCalls = 0
        val retriedHostedTool = complete(AgentModelRetry { _, _ -> }, provider { _, emit ->
            if (hostedCalls++ == 0) {
                emit(ProviderEvent.HostedToolStarted("search-1", "web_search"))
                throw SocketTimeoutException()
            }
            response()
        })
        assertEquals(2, hostedCalls)
        assertEquals(2, retriedHostedTool.round)
    }

    @Test
    fun classifiesTransientFailuresWithoutRetryingPermanentFailures() {
        for (status in listOf(408, 429, 500, 502, 503, 504, 529)) {
            assertTrue(AgentModelFailure.http(status, "").retryable)
        }
        for (status in listOf(400, 401, 403, 404)) {
            assertFalse(AgentModelFailure.http(status, "").retryable)
        }
        val quota429 = AgentModelFailure.http(
            429,
            """{"error":{"code":"insufficient_quota","message":"slow down","api_key":"sk-test-secret"}}""",
        )
        assertTrue(quota429.retryable)
        assertTrue(quota429.message.orEmpty().endsWith(")") || quota429.message.orEmpty().endsWith("）"))
        assertTrue(quota429.message.orEmpty().contains("insufficient_quota"))
        assertFalse(quota429.message.orEmpty().contains("sk-test-secret"))
        assertNull(AgentModelFailure.transport(SSLHandshakeException("certificate")))
        assertNull(AgentModelFailure.transport(org.json.JSONException("invalid JSON")))
        assertTrue(AgentModelFailure.stream(JSONObject().put("type", "overloaded_error"), "过载").retryable)
        val stream429 = AgentModelFailure.stream(
            JSONObject().put("status", "429").put("message", "rate limit hit"),
            "流错误",
        )
        assertTrue(stream429.retryable)
        assertTrue(stream429.message.orEmpty().contains("rate limit hit"))
        assertFalse(AgentModelFailure.stream(JSONObject().put("type", "authentication_error"), "认证失败").retryable)
        assertFalse(AgentModelFailure.http(503, "secret request text").message.orEmpty().contains("secret"))
    }

    private fun complete(
        retry: AgentModelRetry,
        provider: AgentProviderClient,
        controller: AgentRunController = AgentRunController(),
        onProviderEvent: (Int, ProviderEvent) -> Unit = { _, _ -> },
        validateResponse: (ProviderResponse) -> Unit = {},
        onEvent: (AgentEvent) -> Unit = {},
    ) = retry.complete(
        initialRound = 1,
        request = ProviderRequest(
            AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""),
            JSONArray(), JSONArray(),
        ),
        provider = provider,
        controller = controller,
        onEvent = onEvent,
        onProviderEvent = onProviderEvent,
        discardAttemptReasoning = {},
        validateResponse = validateResponse,
    )

    private fun response() = ProviderResponse(JSONObject().put("content", "完成").put("finish_reason", "stop"))

    private fun provider(action: (ProviderRequest, (ProviderEvent) -> Unit) -> ProviderResponse) =
        object : AgentProviderClient {
            override val id = "test"
            override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS, true, true, true, false, false, false)
            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ) = action(request, onEvent)
        }
}
