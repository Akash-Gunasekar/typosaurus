package com.example.aikeyboard.core.provider

import kotlinx.coroutines.flow.Flow

/**
 * The little HTTP the adapters need. OkHttp backs it on Android/JVM and NSURLSession (via Ktor's
 * Darwin engine) on iOS. Implementations throw [LlmException] for network errors and non-2xx replies
 * (use [httpError]), and stop the request when the calling coroutine is cancelled.
 */
interface HttpEngine {
    /** GET when [body] is null, otherwise a JSON POST. Returns the response body. */
    suspend fun send(url: String, headers: Map<String, String>, body: String? = null): String

    /** JSON POST that emits the payload of each server-sent-event `data:` line. */
    fun sse(url: String, headers: Map<String, String>, body: String): Flow<String>

    /**
     * multipart/form-data POST of text [fields] plus one file; returns the response body. Used for speech
     * transcription. Not every platform implements it (iOS keyboards cannot record audio), hence the default.
     */
    suspend fun upload(url: String, headers: Map<String, String>, fields: Map<String, String>, file: FilePart): String =
        throw LlmException(LlmException.Kind.Config, "Voice upload isn't available on this platform")
}

/** One file in a multipart upload. The bytes stay in memory; nothing is written to disk. */
class FilePart(val field: String, val filename: String, val contentType: String, val bytes: ByteArray)

/** Platform default (OkHttp / Darwin) with the keyboard's timeouts. */
expect fun defaultHttpEngine(): HttpEngine

/** Error text never includes request content; only a short slice of the provider's error body. */
fun httpError(code: Int, body: String, retryAfter: String? = null): LlmException {
    val kind = when (code) {
        401, 403 -> LlmException.Kind.Auth
        408 -> LlmException.Kind.Timeout
        429 -> LlmException.Kind.RateLimit
        in 400..499 -> LlmException.Kind.BadRequest
        else -> LlmException.Kind.Server
    }
    val message = providerMessage(body) ?: body.take(200)
    return LlmException(kind, message, code, retryAfter?.trim()?.toLongOrNull())
}

private val messageRegex = Regex(""""message"\s*:\s*"((?:[^"\\]|\\.)*)"""")
private fun providerMessage(body: String): String? =
    messageRegex.find(body)?.groupValues?.get(1)?.replace("\\n", " ")?.replace("\\\"", "\"")?.take(200)
