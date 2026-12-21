package com.jarvis.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class ApiResponse(
    val status: Int,
    val statusText: String,
    val headers: List<Pair<String, String>>,
    val body: String,
    val durationMs: Long,
    val error: String? = null,
)

/**
 * The REST testing utility. This is the only part of JARVIS that uses the network, and only
 * when the user presses Send. Header values that look like credentials are masked before
 * anything is stored or logged.
 */
object ApiClient {
    val METHODS = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
    private val SENSITIVE = Regex("(?i)^(authorization|proxy-authorization|cookie|set-cookie|x-api-key|api-key|x-auth-token|x-access-token|.*secret.*|.*token.*|.*password.*)$")
    private const val MAX_BODY = 512 * 1024

    fun parseHeaders(text: String): List<Pair<String, String>> = text.lines()
        .map { it.trim() }.filter { it.isNotEmpty() && it.contains(':') && !it.startsWith("#") }
        .map { it.substringBefore(':').trim() to it.substringAfter(':').trim() }

    fun isSensitive(name: String) = SENSITIVE.matches(name.trim())

    /** Header text safe to store in history: credential values replaced by ••••. */
    fun maskHeaders(text: String): String = parseHeaders(text).joinToString("\n") { (k, v) ->
        "$k: " + if (isSensitive(k)) "••••" else v
    }

    /** Pretty-prints JSON bodies; other bodies are returned unchanged. */
    fun prettyBody(body: String, contentType: String?): String {
        val looksJson = contentType?.contains("json", true) == true || body.trimStart().let { it.startsWith("{") || it.startsWith("[") }
        if (looksJson) runCatching { return Json.format(Json.parse(body)) }
        if (contentType?.contains("xml", true) == true || body.trimStart().startsWith("<?xml")) runCatching { return Xml.format(body) }
        return body
    }

    suspend fun send(method: String, url: String, headersText: String, body: String, timeoutMs: Int = 30_000): ApiResponse =
        withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            fun elapsed() = (System.nanoTime() - started) / 1_000_000
            val conn = try {
                val u = URL(url.trim())
                require(u.protocol == "http" || u.protocol == "https") { "Only http and https URLs are supported" }
                u.openConnection() as HttpURLConnection
            } catch (e: Exception) {
                return@withContext ApiResponse(0, "", emptyList(), "", 0, e.message ?: "Invalid URL")
            }
            try {
                conn.requestMethod = method
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.instanceFollowRedirects = true
                conn.useCaches = false
                parseHeaders(headersText).forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (body.isNotEmpty() && method in setOf("POST", "PUT", "PATCH", "DELETE")) {
                    conn.doOutput = true
                    if (conn.getRequestProperty("Content-Type") == null) {
                        conn.setRequestProperty("Content-Type", if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) "application/json" else "text/plain")
                    }
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val status = conn.responseCode
                val stream = if (status >= 400) conn.errorStream else conn.inputStream
                val raw = stream?.use { s ->
                    val bytes = s.readNBytesCompat(MAX_BODY + 1)
                    val text = String(bytes.copyOf(minOf(bytes.size, MAX_BODY)), Charsets.UTF_8)
                    if (bytes.size > MAX_BODY) "$text\n… (truncated at 512 KB)" else text
                }.orEmpty()
                val headers = conn.headerFields.filterKeys { it != null }.flatMap { (k, vs) -> vs.map { k!! to it } }
                ApiResponse(status, conn.responseMessage.orEmpty(), headers, prettyBody(raw, conn.contentType), elapsed())
            } catch (e: Exception) {
                ApiResponse(0, "", emptyList(), "", elapsed(), e.javaClass.simpleName + ": " + (e.message ?: "request failed"))
            } finally {
                conn.disconnect()
            }
        }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
