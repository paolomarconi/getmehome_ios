package ie.getmehome.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A new id for something saved on this phone. */
@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** Where a planned journey starts or ends. */
data class JourneyPoint(val kind: Kind, val label: String = "", val lat: Double = 0.0, val lon: Double = 0.0) {
    enum class Kind { MY_LOCATION, HOME, PLACE }

    /** Short name for lists: "My location", "Home", or the place's name. */
    val title: String
        get() = when (kind) {
            Kind.MY_LOCATION -> "My location"
            Kind.HOME -> "Home"
            Kind.PLACE -> label.substringBefore(",").ifBlank { "Chosen place" }
        }

    fun toJson(): JsonObject = buildJsonObject { put("kind", kind.name); put("label", label); put("lat", lat); put("lon", lon) }

    companion object {
        /** The name of a spot chosen on the map until its street address is known. */
        const val MAP_SPOT = "Spot on the map"
        val MY_LOCATION = JourneyPoint(Kind.MY_LOCATION)
        val HOME = JourneyPoint(Kind.HOME)

        fun fromJson(o: JsonObject?): JourneyPoint? {
            val kind = Kind.entries.firstOrNull { it.name == o?.str("kind") } ?: return null
            if (kind != Kind.PLACE) return JourneyPoint(kind)
            val lat = o?.dblOrNull("lat") ?: return null
            val lon = o.dblOrNull("lon") ?: return null
            return JourneyPoint(kind, o.str("label"), lat, lon)
        }
    }
}

/** Leave now, leave at a time, or arrive by a time. */
enum class TimeMode(val label: String) { NOW("Leave now"), DEPART("Leave at"), ARRIVE("Arrive by") }

/** A journey kept on the Saved page: from, to, when, and which kinds of transport to use. */
data class SavedJourney(
    val id: String = newId(),
    val name: String = "",
    val from: JourneyPoint = JourneyPoint.MY_LOCATION,
    val to: JourneyPoint? = null,
    val timeMode: TimeMode = TimeMode.DEPART,
    /** Epoch seconds of the chosen time (ignored for [TimeMode.NOW]). */
    val timeEpoch: Long = defaultTime(),
    /** Kinds of transport allowed; empty = all the city has. */
    val modes: Set<TransitMode> = emptySet(),
) {
    val title: String get() = name.ifBlank { "${from.title} → ${to?.title ?: "?"}" }

    /**
     * The time to plan for, as epoch seconds (null = leave now). A time already past moves on to the
     * same clock time on the next day it's still ahead, so a saved "08:15 to work" stays useful.
     */
    fun effectiveTime(now: Long = Time.nowEpoch()): Long? = when {
        timeMode == TimeMode.NOW -> null
        timeEpoch >= now - 60 -> timeEpoch
        else -> {
            val clock = Time.local(timeEpoch).time
            val today = Time.local(now).date
            Time.epoch(today, clock).takeIf { it >= now - 60 } ?: Time.epoch(Time.plusDays(today, 1), clock)
        }
    }

    /** "Leave now", "Leave at 08:15 today", "Arrive by 18:00 Tue 22 Dec". */
    fun whenText(now: Long = Time.nowEpoch()): String =
        effectiveTime(now)?.let { "${timeMode.label} ${Time.whenText(it, now)}" } ?: TimeMode.NOW.label

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("name", name)
        put("from", from.toJson())
        to?.let { put("to", it.toJson()) }
        put("timeMode", timeMode.name)
        put("time", timeEpoch)
        put("modes", JsonArray(modes.map { JsonPrimitive(it.name) }))
    }

    companion object {
        /** Next quarter hour, at least 10 minutes away: a sensible first "leave at". */
        fun defaultTime(now: Long = Time.nowEpoch()): Long = ((now + 600) / 60 + 14) / 15 * 900

        /** A new journey starting (or ending) at a spot chosen on the map; the other end is "My location". */
        fun fromMap(at: LatLon, asStart: Boolean): SavedJourney {
            val spot = JourneyPoint(JourneyPoint.Kind.PLACE, JourneyPoint.MAP_SPOT, at.lat, at.lon)
            return if (asStart) SavedJourney(from = spot) else SavedJourney(to = spot)
        }

        fun fromJson(o: JsonObject): SavedJourney? {
            val from = JourneyPoint.fromJson(o.obj("from")) ?: return null
            val to = JourneyPoint.fromJson(o.obj("to")) ?: return null
            val time = o.longOrNull("time")
            return SavedJourney(
                id = o.str("id").ifEmpty { newId() },
                name = o.str("name"),
                from = from,
                to = to,
                timeMode = TimeMode.entries.firstOrNull { it.name == o.str("timeMode") && time != null } ?: TimeMode.NOW,
                timeEpoch = time ?: defaultTime(),
                modes = o.arr("modes").strings().mapNotNull { m -> TransitMode.entries.firstOrNull { it.name == m } }.toSet(),
            )
        }

        fun listToJson(list: List<SavedJourney>): String = JsonArray(list.map { it.toJson() }).toString()

        fun listFromJson(text: String?): List<SavedJourney> = runCatching {
            Json.parseToJsonElement(text ?: "[]").jsonArray.objects().mapNotNull(::fromJson)
        }.getOrDefault(emptyList())
    }
}
