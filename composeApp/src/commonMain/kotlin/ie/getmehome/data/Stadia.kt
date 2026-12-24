package ie.getmehome.data

import ie.getmehome.StadiaKey
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A walking or cycling route: its line on the map and its steps. */
data class StreetRoute(
    val distanceM: Int,
    val seconds: Int,
    val steps: List<WalkStep>,
    val line: List<LatLon>,
    /** True when the route still goes up or down steps. */
    val hasSteps: Boolean,
) {
    val minutes: Int get() = ceil(seconds / 60.0).toInt().coerceAtLeast(1)
}

/**
 * Stadia Maps' routing, asked straight from the phone (their terms don't allow going through our server). The two ends
 * of a route go to their EU address, and only when a cycling route, a walk with preferences or a walk in London is
 * opened. Every call returns null if it fails. Without a key (see README) none of it is offered.
 *
 * Android also uses Stadia for address suggestions and map images; here Apple Maps does both.
 * Docs: https://docs.stadiamaps.com/routing/standard-routing/
 */
class Stadia(private val key: String = StadiaKey.VALUE, private val baseUrl: String = "https://api-eu.stadiamaps.com") {
    val isAvailable: Boolean get() = key.isNotBlank()

    private val http by lazy {
        HttpClient {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 30_000
            }
        }
    }

    // Kept only while the app is open, so reopening a card doesn't ask again.
    private val routes = LinkedHashMap<String, StreetRoute>()

    suspend fun walk(from: LatLon, to: LatLon, wellLit: Boolean, avoidSteps: Boolean): StreetRoute? =
        route("pedestrian", from, to, buildJsonObject {
            put("walking_speed", 4.7)  // the journey planner's walking speed
            if (wellLit) put("use_lit", 1.0)
            if (avoidSteps) put("step_penalty", 900)  // worth a detour of up to 15 minutes
        })

    suspend fun cycle(from: LatLon, to: LatLon): StreetRoute? = route("bicycle", from, to, buildJsonObject {
        put("bicycle_type", "Hybrid"); put("cycling_speed", CYCLE_KMH); put("use_roads", 0.25)
    })

    private suspend fun route(costing: String, from: LatLon, to: LatLon, options: JsonObject): StreetRoute? {
        if (!isAvailable) return null
        val body = buildJsonObject {
            putJsonArray("locations") {
                listOf(from, to).forEach { p -> addJsonObject { put("lat", p.lat); put("lon", p.lon) } }
            }
            put("costing", costing)
            putJsonObject("costing_options") { put(costing, options) }
            put("units", "km")
            put("language", "en-GB")
        }.toString()
        routes[body]?.let { return it }
        return try {
            val resp = http.post("$baseUrl/route/v1") {
                header("Authorization", "Stadia-Auth $key")  // in a header, so the key never appears in an address
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (!resp.status.isSuccess()) null
            else parseRoute(Json.parseToJsonElement(resp.bodyAsText()).jsonObject)?.also { r ->
                routes[body] = r
                if (routes.size > MAX_ROUTES) routes.remove(routes.keys.first())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val MAX_ROUTES = 30
        /** A relaxed city pace, stops at lights not included. */
        const val CYCLE_KMH = 16

        fun parseRoute(o: JsonObject): StreetRoute? {
            val trip = o.obj("trip") ?: return null
            if (trip.int("status") != 0) return null
            val summary = trip.obj("summary") ?: return null
            val steps = ArrayList<WalkStep>()
            val line = ArrayList<LatLon>()
            var hasSteps = false
            trip.arr("legs").objects().forEach { leg ->
                line += decodeLine(leg.str("shape"))
                leg.arr("maneuvers").objects().forEach { m ->
                    val type = m.int("type")
                    if (type == ENTER_STAIRS) hasSteps = true
                    steps += WalkStep(plainer(m.str("instruction")), (m.dbl("length") * 1000).roundToInt(), maneuver(type))
                }
            }
            return StreetRoute((summary.dbl("length") * 1000).roundToInt(), summary.dbl("time").roundToInt(), steps, line, hasSteps)
        }

        private const val ENTER_STAIRS = 40

        private val ROAD_NUMBER = Regex("/[RLNMAB]\\d+(\\(M\\))?")
        private val CONTINUE_ON_NUMBER = Regex("\\. Continue on [RLNMAB]\\d+[^.]*(?=\\.|$)")

        /** Their wording in the words used here: street names without road numbers, and no American terms. */
        fun plainer(instruction: String): String = instruction
            .replace(CONTINUE_ON_NUMBER, "").replace(ROAD_NUMBER, "")
            .replace("crosswalk", "crossing").replace("walkway", "path")
            .replace(Regex("^Bike "), "Cycle ")
            .removeSuffix(".")

        /** Stadia's maneuver codes as the names used by [WalkStep]. */
        private fun maneuver(type: Int): String = when (type) {
            in 1..3 -> "depart"
            in 4..6 -> "arrive"
            7, 8, 17, 22 -> "straight"
            9, 18, 20, 23, 37 -> "slight_right"
            10 -> "right"
            11, 12 -> "sharp_right"
            13, 14 -> "sharp_left"
            15 -> "left"
            16, 19, 21, 24, 38 -> "slight_left"
            ENTER_STAIRS -> "steps"
            else -> "other"
        }

        /** Google's encoded polyline format, with Stadia's six decimal places. */
        fun decodeLine(text: String): List<LatLon> {
            val out = ArrayList<LatLon>()
            var i = 0; var lat = 0; var lon = 0
            fun next(): Int {
                var shift = 0; var value = 0
                while (true) {
                    val b = text[i++].code - 63
                    value = value or ((b and 0x1f) shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                return if (value and 1 != 0) (value shr 1).inv() else value shr 1
            }
            while (i < text.length) {
                lat += next(); lon += next()
                out += LatLon(lat / 1e6, lon / 1e6)
            }
            return out
        }
    }
}
