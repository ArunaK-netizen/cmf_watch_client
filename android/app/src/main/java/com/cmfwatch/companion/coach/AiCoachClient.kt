package com.cmfwatch.companion.coach

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class AiConnectionResult(
    val ok: Boolean,
    val latencyMs: Long,
    val detail: String
)

/**
 * Executes multi-provider LLM requests over HttpURLConnection on Dispatchers.IO.
 * Works with OpenAI-compatible APIs (OpenAI, OpenRouter, Groq, DeepSeek, Ollama, Custom),
 * Google Gemini, and Anthropic Claude without additional third-party HTTP dependencies.
 */
object AiCoachClient {

    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 60_000

    suspend fun testConnection(
        config: AiCoachConfig,
        apiKey: String
    ): AiConnectionResult {
        val start = System.currentTimeMillis()
        val res = complete(
            config = config,
            apiKey = apiKey,
            systemPrompt = "You are a health assistant.",
            messages = listOf(AiChatMessage(AiChatRole.USER, "Reply with OK")),
            jsonMode = false,
            maxTokens = 16
        )
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return res.fold(
            onSuccess = { AiConnectionResult(ok = true, latencyMs = elapsed, detail = it.take(40)) },
            onFailure = { AiConnectionResult(ok = false, latencyMs = elapsed, detail = it.message ?: "Request failed") }
        )
    }

    suspend fun generatePlan(
        config: AiCoachConfig,
        apiKey: String,
        contextJson: String,
        languageTag: String
    ): Result<StructuredAiPlan> {
        val sys = AiCoachProtocol.buildCoachSystemPrompt(contextJson, languageTag)
        val usr = AiCoachProtocol.buildPlanUserPrompt(languageTag)
        return complete(
            config = config,
            apiKey = apiKey,
            systemPrompt = sys,
            messages = listOf(AiChatMessage(AiChatRole.USER, usr)),
            jsonMode = true,
            maxTokens = 1600
        ).map { AiCoachProtocol.parseStructuredPlan(it) }
    }

    suspend fun chat(
        config: AiCoachConfig,
        apiKey: String,
        contextJson: String,
        languageTag: String,
        history: List<AiChatMessage>
    ): Result<ParsedCoachReply> {
        val sys = AiCoachProtocol.buildCoachSystemPrompt(contextJson, languageTag)
        return complete(
            config = config,
            apiKey = apiKey,
            systemPrompt = sys,
            messages = history.takeLast(12),
            jsonMode = false,
            maxTokens = 1400
        ).map { AiCoachProtocol.parseCoachReply(it) }
    }

    private suspend fun complete(
        config: AiCoachConfig,
        apiKey: String,
        systemPrompt: String,
        messages: List<AiChatMessage>,
        jsonMode: Boolean,
        maxTokens: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        if (config.provider == AiProvider.OFFLINE) {
            return@withContext Result.failure(IllegalStateException("Provider is set to Built-in Offline"))
        }
        val model = config.effectiveModel()
        if (model.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Model name is required"))
        }
        if (config.provider.requiresApiKey && apiKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("API key is required for ${config.provider.name}"))
        }
        val endpoint = AiCoachProtocol.resolveEndpointUrl(config.provider, config.effectiveBaseUrl(), model)
        if (!endpoint.startsWith("https://", ignoreCase = true) && !isLoopbackHttp(endpoint)) {
            return@withContext Result.failure(IllegalArgumentException("Use HTTPS endpoint (HTTP allowed only for localhost/127.0.0.1)"))
        }

        val payload = AiCoachProtocol.buildChatPayload(
            provider = config.provider,
            model = model,
            systemPrompt = systemPrompt,
            messages = messages,
            jsonMode = jsonMode,
            maxTokens = maxTokens
        )
        val headers = AiCoachProtocol.buildRequestHeaders(config.provider, apiKey)

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val body = runCatching {
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()

            if (code !in 200..299) {
                return@withContext Result.failure(
                    IOException(AiCoachProtocol.extractHttpErrorMessage(code, body))
                )
            }
            if (body.isNullOrBlank()) {
                return@withContext Result.failure(IOException("Empty HTTP response"))
            }
            AiCoachProtocol.extractText(config.provider.wireFormat, body)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun isLoopbackHttp(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://127.0.0.1") ||
            lower.startsWith("http://localhost") ||
            lower.startsWith("http://10.0.2.2")
    }
}
