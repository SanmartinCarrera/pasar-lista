package com.pasarlista.app.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpException(val code: Int, body: String) : Exception("Error $code de Google: ${body.take(200)}")

fun urlEncode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** Una petición con token. Si Google lo rechaza (401), se borra y se reintenta una vez con uno nuevo. */
suspend fun <T> withFreshToken(tokens: TokenProvider, interactive: Boolean, block: suspend (String) -> T): T {
    val token = tokens.token(interactive)
    return try {
        block(token)
    } catch (e: HttpException) {
        if (e.code != 401) throw e
        tokens.invalidate(token)
        block(tokens.token(interactive))
    }
}

/** `interactive = false`: si falta permiso no se muestra nada (lanza AuthRequiredException). */
class GoogleHttp(private val tokens: TokenProvider, private val interactive: Boolean = true) {
    suspend fun request(
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String = "application/json",
        headers: Map<String, String> = emptyMap(),
    ): ByteArray = withFreshToken(tokens, interactive) { httpRequest(it, method, url, body, contentType, headers) }
}

suspend fun httpRequest(
    token: String,
    method: String,
    url: String,
    body: ByteArray? = null,
    contentType: String = "application/json",
    headers: Map<String, String> = emptyMap(),
): ByteArray = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("Authorization", "Bearer $token")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", contentType)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        if (code !in 200..299) throw HttpException(code, String(bytes))
        bytes
    } finally {
        c.disconnect()
    }
}
