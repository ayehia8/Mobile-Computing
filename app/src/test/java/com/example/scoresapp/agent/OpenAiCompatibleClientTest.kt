package com.example.scoresapp.agent

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(apiKey: String = "secret") = OpenAiCompatibleClient(
        baseUrl = server.url("/v1").toString().trimEnd('/'),
        model = "gemini-2.5-flash",
        apiKey = apiKey
    )

    @Test
    fun `sends the chat completions request and returns the reply`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"choices":[{"message":{"content":"You have two matches."}}]}"""
                )
        )

        val reply = client().complete(
            listOf(
                ChatTurn("system", "You are helpful."),
                ChatTurn("user", "how many matches?")
            )
        )

        assertEquals("You have two matches.", reply)

        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer secret", request.getHeader("Authorization"))

        val body = JSONObject(request.body.readUtf8())
        assertEquals("gemini-2.5-flash", body.getString("model"))
        val messages = body.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("how many matches?", messages.getJSONObject(1).getString("content"))
    }

    @Test
    fun `omits the authorization header when no key is configured`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"choices":[{"message":{"content":"ok"}}]}""")
        )

        client(apiKey = "").complete(listOf(ChatTurn("user", "hi")))

        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `http errors become a readable llm exception`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(401).setBody("invalid api key")
        )

        val error = runCatching {
            client().complete(listOf(ChatTurn("user", "hi")))
        }.exceptionOrNull()

        assertTrue(error is LlmException)
        assertTrue(error?.message.orEmpty().contains("HTTP 401"))
        assertTrue(error?.message.orEmpty().contains("invalid api key"))
    }

    @Test
    fun `an empty model reply is rejected`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"choices":[{"message":{"content":""}}]}""")
        )

        val error = runCatching {
            client().complete(listOf(ChatTurn("user", "hi")))
        }.exceptionOrNull()

        assertTrue(error is LlmException)
    }

    @Test
    fun `endpoint appends the path exactly once`() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            OpenAiCompatibleClient.endpoint("https://example.com/v1/")
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            OpenAiCompatibleClient.endpoint("https://example.com/v1/chat/completions")
        )
    }
}
