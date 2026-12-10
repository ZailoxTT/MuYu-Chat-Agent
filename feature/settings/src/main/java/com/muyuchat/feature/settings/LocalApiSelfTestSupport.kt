package com.muyuchat.feature.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

internal suspend fun runLocalApiModelsSelfTest(baseUrl: String, apiKey: String): String =
    withContext(Dispatchers.IO) {
        val url = "${baseUrl.normalizedApiBase()}/models"
        runCatching {
            val response = httpRequest(
                method = "GET",
                url = url,
                apiKey = apiKey
            )
            response.toSelfTestMessage(
                successPrefix = "Model List Request Successful",
                knownFailureHint = "Please confirm that this call is active and Base URL is filled to /v1, API Key correctly."
            )
        }.getOrElse { error ->
            "Request failed: ${error.message ?: error.javaClass.simpleName}\n$url"
        }
    }

internal suspend fun runLocalApiChatSelfTest(
    baseUrl: String,
    apiKey: String,
    loadedModelId: String?
): String =
    withContext(Dispatchers.IO) {
        val url = "${baseUrl.normalizedApiBase()}/chat/completions"
        val modelField = localApiSelfTestModelField(loadedModelId)
        val body = """
            {$modelField"messages":[{"role":"user","content":"ping"}],"max_tokens":8,"temperature":0,"stream":true}
        """.trimIndent()
        runCatching {
            val response = httpRequest(
                method = "POST",
                url = url,
                apiKey = apiKey,
                contentType = "application/json; charset=utf-8",
                body = body,
                accept = "text/event-stream"
            )
            if (response.code in 200..299 && !response.body.contains("data: [DONE]")) {
                return@runCatching "Chat interface is connected, but the flow response lacks [DONE] frame termination, check the local API service status."
            }
            response.toSelfTestMessage(
                successPrefix = "Stream chat interface requested successful",
                knownFailureHint = "If you return 503, indicate that the interface is connected but the local chat model is not loaded."
            )
        }.getOrElse { error ->
            "Request failed: ${error.message ?: error.javaClass.simpleName}\n$url"
        }
    }

internal suspend fun runLocalApiVisionSelfTest(
    baseUrl: String,
    apiKey: String,
    loadedModelId: String?
): String =
    withContext(Dispatchers.IO) {
        val url = "${baseUrl.normalizedApiBase()}/chat/completions"
        val modelField = localApiSelfTestModelField(loadedModelId)
        val body = """
            {
              $modelField
              "messages": [
                {
                  "role": "user",
                  "content": [
                    {"type": "text", "text": "Describe this test image in one sentence."},
                    {
                      "type": "image_url",
                      "image_url": {
                        "url": "data:image/png;base64,$LOCAL_API_VISION_SELF_TEST_PNG_BASE64",
                        "detail": "auto"
                      }
                    }
                  ]
                }
              ],
              "max_tokens": 48,
              "temperature": 0,
              "stream": false
            }
        """.trimIndent()
        runCatching {
            val response = httpRequest(
                method = "POST",
                url = url,
                apiKey = apiKey,
                contentType = "application/json; charset=utf-8",
                body = body,
                readTimeoutMillis = 120_000
            )
            response.toSelfTestMessage(
                successPrefix = "Map interface requested success",
                knownFailureHint = "If the hint is not enabled, load the MNN polymodular package, or load the multimodular GGUF and bind to match mmproj."
            )
        }.getOrElse { error ->
            "Request failed: ${error.message ?: error.javaClass.simpleName}\n$url"
        }
    }

internal fun localApiSelfTestModelField(loadedModelId: String?): String = loadedModelId
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?.let { "\"model\":${it.asJsonString()}," }
    .orEmpty()

private fun String.asJsonString(): String = buildString(length + 2) {
    append('\"')
    this@asJsonString.forEach { character ->
        when (character) {
            '\"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (character.code < 0x20) {
                append("\\u")
                append(character.code.toString(16).padStart(4, '0'))
            } else {
                append(character)
            }
        }
    }
    append('\"')
}

private data class ApiHttpResponse(
    val code: Int,
    val body: String
)

private fun httpRequest(
    method: String,
    url: String,
    apiKey: String,
    contentType: String? = null,
    body: String? = null,
    accept: String = "application/json",
    readTimeoutMillis: Int = 20_000
): ApiHttpResponse {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method.uppercase()
        connectTimeout = 5_000
        readTimeout = readTimeoutMillis
        setRequestProperty("Accept", accept)
        if (apiKey.isNotBlank()) {
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        if (contentType != null) {
            setRequestProperty("Content-Type", contentType)
        }
        if (body != null) {
            doOutput = true
        }
    }
    return connection.useConnection {
        if (body != null) {
            outputStream.use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
            }
        }
        val code = responseCode
        val stream = if (code in 200..299) inputStream else errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        ApiHttpResponse(code, text)
    }
}

private inline fun <T> HttpURLConnection.useConnection(block: HttpURLConnection.() -> T): T =
    try {
        block()
    } finally {
        disconnect()
    }

private fun ApiHttpResponse.toSelfTestMessage(successPrefix: String, knownFailureHint: String): String {
    val shortBody = body
        .lineSequence()
        .joinToString(" ")
        .replace(Regex("\\s+"), " ")
        .let { if (it.length > 220) it.take(217) + "..." else it }
        .ifBlank { "No Response Body" }
    return if (code in 200..299) {
        "$successPrefix: HTTP $code\n$shortBody"
    } else {
        "Request to return HTTP $code\n$shortBody\n$knownFailureHint"
    }
}

internal fun String.normalizedApiBase(): String {
    var base = trim().trimEnd('/')
    listOf("/chat/completions", "/completions", "/models").forEach { suffix ->
        if (base.endsWith(suffix)) {
            base = base.removeSuffix(suffix).trimEnd('/')
        }
    }
    base = base.removeSuffix("/v1").trimEnd('/')
    return "$base/v1"
}
