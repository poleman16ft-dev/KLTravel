package com.kl.travel.planner.net

import java.net.HttpURLConnection
import java.net.URL

data class HttpResult(val code: Int, val body: String)

interface Transport {
    fun send(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): HttpResult
}

class NetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Plain HttpURLConnection transport (follows the Apps Script 302 hop automatically). */
object UrlTransport : Transport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
        // 5.9.0: a dropped or slow connection is tried again (reads always; a POST only when it never reached the
        // server, so nothing is ever sent twice).
        val host = runCatching { URL(url).host }.getOrDefault("the server")
        return try {
            NetRetry.run("$method $host", retryIf = { if (method == "GET") NetRetry.isBlip(it) else NetRetry.neverConnected(it) }) {
                once(method, url, headers, body)
            }
        } catch (e: java.io.IOException) {
            throw NetworkException(NetRetry.explain(e, host), e)
        }
    }

    private fun once(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpResult(code, text)
        } finally {
            conn.disconnect()
        }
    }
}
