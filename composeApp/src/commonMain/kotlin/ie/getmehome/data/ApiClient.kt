package ie.getmehome.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** [code]: the HTTP status, or 0 if the request never got that far. */
class ApiException(message: String, val code: Int = 0) : Exception(message)

/** The same server as the Android app. */
object AppConfig {
    const val API_URL = "https://dubtrack-api-n3bcjrk2za-ew.a.run.app"
    const val PRIVACY_URL = "$API_URL/privacy"
    const val WEBSITE_URL = API_URL
    const val VERSION = "1.0"
    const val FEEDBACK_EMAIL = "plinketyplonkdev@gmail.com"  // also on the privacy page
}

/** Thin JSON client for the Get Me Home! server. */
class ApiClient(val baseUrl: String = AppConfig.API_URL) {
    private val http = HttpClient {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 30_000
        }
    }

    suspend fun get(segments: List<String>, query: Map<String, String?> = emptyMap()): JsonObject = execute {
        http.get {
            url {
                takeFrom(baseUrl)
                appendPathSegments(segments) // encodes ids safely
                query.forEach { (k, v) -> if (v != null) parameters.append(k, v) }
            }
        }
    }

    suspend fun post(segments: List<String>, body: JsonObject): JsonObject = execute {
        http.post {
            url {
                takeFrom(baseUrl)
                appendPathSegments(segments)
            }
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
    }

    private suspend fun execute(request: suspend () -> HttpResponse): JsonObject {
        val resp = try {
            request()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw ApiException("Can't reach the Get Me Home! server - check your connection")
        }
        val text = resp.bodyAsText()
        val code = resp.status.value
        if (!resp.status.isSuccess()) {
            // The server explains what it refused (e.g. "You are too far from Dublin..."): show that.
            val reason = runCatching { Json.parseToJsonElement(text).jsonObject.strOrNull("detail") }.getOrNull()
                ?.takeIf { it.isNotBlank() && !it.startsWith("[") && (code == 400 || code == 422) }
            throw ApiException(
                reason ?: when (code) {
                    404 -> "Not found"
                    429 -> "Server is busy - try again in a moment"
                    503 -> "The server is loading the timetable - try again shortly"
                    else -> "Server error (HTTP $code)"
                },
                code,
            )
        }
        return Json.parseToJsonElement(text).jsonObject
    }
}
