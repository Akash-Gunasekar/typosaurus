package com.example.aikeyboard.core.provider

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Speech to text. The audio is a complete WAV file held in memory. */
interface Transcriber {
    /** [language] is an ISO code or null for auto-detect; [prompt] is a vocabulary hint. Returns the spoken text. */
    suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String
}

/** OpenAI, Groq and any OpenAI-compatible Whisper endpoint: `POST {base}/audio/transcriptions`. */
class OpenAiTranscriber(
    baseUrl: String,
    private val apiKey: suspend () -> String?,
    private val model: String,
    private val http: HttpEngine,
    private val extraHeaders: Map<String, String> = emptyMap(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) : Transcriber {

    private val base = baseUrl.trimEnd('/')

    override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
        val headers = buildMap {
            apiKey()?.takeIf { it.isNotBlank() }?.let { put("Authorization", "Bearer $it") }
            putAll(extraHeaders)
        }
        val fields = buildMap {
            put("model", model)
            put("response_format", "json")
            put("temperature", "0")
            language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
            prompt?.takeIf { it.isNotBlank() }?.let { put("prompt", it) }
        }
        val body = http.upload("$base/audio/transcriptions", headers, fields, FilePart("file", "speech.wav", "audio/wav", audio))
        return try {
            json.parseToJsonElement(body).jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        } catch (e: SerializationException) {
            throw LlmException(LlmException.Kind.Server, "Unreadable response from provider", cause = e)
        } catch (e: IllegalArgumentException) {
            throw LlmException(LlmException.Kind.Server, "Unreadable response from provider", cause = e)
        }
    }
}
