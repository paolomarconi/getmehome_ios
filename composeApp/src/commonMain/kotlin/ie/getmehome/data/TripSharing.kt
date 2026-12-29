package ie.getmehome.data

import com.russhwolf.settings.Settings
import ie.getmehome.platform.Fix
import ie.getmehome.platform.followLocation
import ie.getmehome.platform.stopFollowing
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** What the follower is told besides the position: "the 46A to Dún Laoghaire", where to, and when it's due there. */
data class TripAbout(val title: String? = null, val to: String? = null, val due: Long? = null) {
    internal fun addTo(json: JsonObjectBuilder) {
        title?.let { json.put("title", it) }
        to?.let { json.put("to", it) }
        due?.let { json.put("due", it) }
    }

    /** With what the user put in the panel before sharing. The due time stands only while both are as planned. */
    fun with(title: String?, destination: String): TripAbout {
        val to = destination.trim().ifEmpty { null }?.let { if (it.equals("home", ignoreCase = true)) "home" else it }
        return TripAbout(title, to, due.takeIf { title == this.title && to == this.to })
    }

    /** The message the link goes out with, e.g. "I'm going home, taking the 46A. Follow me on a map until 16:39: https://…" */
    fun invitation(link: String, until: String): String {
        val going = to?.let { if (it == "home") "I'm going home" else "I'm going to $it" }
        val taking = title?.let { if (going == null) "I'm taking $it" else "taking $it" }
        val said = listOfNotNull(going, taking).joinToString(", ")
        return (if (said.isEmpty()) "Follow my trip" else "$said. Follow me") + " on a map until $until: $link"
    }

    companion object {
        /** From a planned journey, e.g. "the 46A to Dún Laoghaire, then the 7". */
        fun of(option: JourneyOption, destination: String): TripAbout {
            val rides = option.legs.filterIsInstance<LegView.Ride>()
            val title = rides.mapIndexedNotNull { i, ride ->
                val name = ride.route?.let(::rideName) ?: return@mapIndexedNotNull null
                if (i == 0 && ride.headsign.isNotBlank()) "$name to ${ride.headsign}" else name
            }.joinToString(", then ").ifEmpty { null }
            return TripAbout(title, destination.takeUnless { it == "this spot" || it == "your destination" }, option.arriveEpoch)
        }

        fun of(route: RouteInfo, headsign: String) =
            TripAbout(rideName(route) + if (headsign.isBlank()) "" else " to $headsign")

        /** "the 46A", "the Green tram". */
        fun rideName(r: RouteInfo): String = when (r.mode) {
            TransitMode.TUBE -> "the ${r.shortName} line"
            TransitMode.LUAS -> "the ${r.shortName} tram"
            TransitMode.RAIL -> if (r.shortName.equals("rail", ignoreCase = true)) "the train" else "the ${r.shortName}"
            TransitMode.BUS -> "the ${r.shortName}"
        }
    }
}

/** A trip being shared now. [clockOffset]: how far the server's clock is ahead of this phone's, in seconds. */
data class SharedTrip(
    val id: String, val token: String, val key: String, val link: String,
    val endsAt: Long, val clockOffset: Long, val about: TripAbout,
) {
    /** When it ends by this phone's own clock. */
    val endsAtHere: Long get() = endsAt - clockOffset
    val isOver: Boolean get() = Time.nowEpoch() >= endsAtHere

    fun toJson(): String = buildJsonObject {
        put("id", id); put("token", token); put("key", key); put("link", link)
        put("endsAt", endsAt); put("clockOffset", clockOffset)
        about.addTo(this)
    }.toString()

    companion object {
        fun fromJson(text: String?): SharedTrip? {
            val o = runCatching { Json.parseToJsonElement(text ?: return null).jsonObject }.getOrNull() ?: return null
            return SharedTrip(
                o.strOrNull("id") ?: return null, o.strOrNull("token") ?: return null, o.strOrNull("key") ?: return null,
                o.strOrNull("link") ?: return null, o.longOrNull("endsAt") ?: return null, o.long("clockOffset"),
                TripAbout(o.strOrNull("title"), o.strOrNull("to"), o.longOrNull("due")),
            )
        }

        /** What gets encrypted and sent. [at]: when the phone was there, by the server's clock. */
        fun message(where: LatLon, accuracyM: Int, at: Long, about: TripAbout): String = buildJsonObject {
            put("lat", (where.lat * 1e5).roundToInt() / 1e5); put("lon", (where.lon * 1e5).roundToInt() / 1e5)  // to about a metre
            put("acc", accuracyM); put("at", at)
            about.addTo(this)
        }.toString()
    }
}

/**
 * "Share my trip": sends this phone's position to one private link for 30 or 60 minutes, also with the screen off.
 * The same as the Android app's TripSharing.
 */
class TripSharing(private val api: ApiClient = ApiClient(), private val s: Settings = Settings()) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _trip = MutableStateFlow(SharedTrip.fromJson(s.getStringOrNull(KEY_TRIP))?.takeUnless { it.isOver })
    /** The trip being shared, or null. */
    val trip: StateFlow<SharedTrip?> = _trip.asStateFlow()

    private val _reaching = MutableStateFlow(true)
    /** False while positions can't get through to the server. */
    val reaching: StateFlow<Boolean> = _reaching.asStateFlow()

    private var ending: Job? = null
    private var clock: Job? = null
    private var sending = false
    private var nextSend: TimeMark? = null

    /** Starts sharing. Throws an [ApiException] to show if the server can't be reached. Call with location allowed. */
    suspend fun start(minutes: Int, about: TripAbout, here: LatLon?): SharedTrip {
        _trip.value?.let { return it }
        val o = api.post(listOf("v1", "trips"), buildJsonObject { put("minutes", minutes) })
        val id = o.str("id")
        val endsAt = o.long("endsAt")
        val key = TripCrypto.text(TripCrypto.newKey())
        val trip = SharedTrip(id, o.str("token"), key, "${api.baseUrl}/trip/$id#$key", endsAt,
            clockOffset = endsAt - minutes * 60 - Time.nowEpoch(), about)
        s.putString(KEY_TRIP, trip.toJson())
        nextSend = null
        _reaching.value = true
        _trip.value = trip
        follow(trip)
        if (here != null) onFix(Fix(here, 100, 0))  // something to show straight away
        return trip
    }

    /** When the app opens: carries on a trip that was cut short, and repeats a "stop" that didn't get through. */
    fun resume() {
        _trip.value?.let(::follow)
        SharedTrip.fromJson(s.getStringOrNull(KEY_ENDING))?.let { sendEnd(it, s.getBoolean(KEY_ARRIVED, false)) }
    }

    private fun follow(trip: SharedTrip) {
        followLocation(onFix = { scope.launch { onFix(it) } }, onRefused = { scope.launch { end(arrived = false) } })
        clock?.cancel()
        clock = scope.launch {
            while (!trip.isOver) delay((trip.endsAtHere - Time.nowEpoch()).coerceAtLeast(1).seconds)
            if (_trip.value?.id == trip.id) finish()
        }
    }

    /** A new position. They come every second or so; one goes out about every 15. */
    private fun onFix(fix: Fix) {
        val trip = _trip.value ?: return
        if (trip.isOver) { finish(); return }
        if (sending || nextSend?.hasPassedNow() == false) return
        sending = true
        scope.launch {
            try {
                val message = SharedTrip.message(fix.at, fix.accuracyM, Time.nowEpoch() - fix.ageSeconds + trip.clockOffset, trip.about)
                api.post(listOf("v1", "trips", trip.id, "position"), buildJsonObject {
                    put("token", trip.token)
                    put("data", TripCrypto.encrypt(TripCrypto.bytes(trip.key), trip.id, message))
                })
                nextSend = TimeSource.Monotonic.markNow() + SEND_EVERY
                _reaching.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                nextSend = TimeSource.Monotonic.markNow() + RETRY
                val code = (e as? ApiException)?.code
                if (code == 404 || code == 410) { if (_trip.value?.id == trip.id) finish() } else _reaching.value = false
            } finally {
                sending = false
            }
        }
    }

    /** The user stopped it, or said they've arrived. Nothing more is sent from this moment, connection or not. */
    fun end(arrived: Boolean) {
        val trip = _trip.value ?: return
        s.putString(KEY_ENDING, trip.toJson())
        s.putBoolean(KEY_ARRIVED, arrived)
        finish()
        sendEnd(trip, arrived)
    }

    private fun finish() {
        _trip.value = null
        s.remove(KEY_TRIP)
        stopFollowing()
        clock?.cancel()
    }

    /** Tells the server, trying again for a while: until it hears, the link shows the last position (or the time runs out). */
    private fun sendEnd(trip: SharedTrip, arrived: Boolean) {
        ending?.cancel()
        ending = scope.launch {
            for (wait in listOf(0, 2, 5, 15, 30, 60)) {
                delay(wait.seconds)
                val done = try {
                    api.post(listOf("v1", "trips", trip.id, "end"), buildJsonObject { put("token", trip.token); put("arrived", arrived) })
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    (e as? ApiException)?.code == 404 || trip.isOver
                }
                if (done) {
                    if (SharedTrip.fromJson(s.getStringOrNull(KEY_ENDING))?.id == trip.id) s.remove(KEY_ENDING)
                    return@launch
                }
            }
        }
    }

    companion object {
        val MINUTES = listOf(30, 60)
        private const val KEY_TRIP = "trip"
        private const val KEY_ENDING = "trip_ending"
        private const val KEY_ARRIVED = "trip_ending_arrived"
        private val SEND_EVERY = 14.seconds
        private val RETRY = 5.seconds

        /** The title of the email or post the link goes out in. The link itself is only in the message. */
        fun subject(name: String): String =
            if (name.isBlank()) "I'm sharing my journey from Get Me Home!" else "${name.trim()} is sharing their journey from Get Me Home!"

        /** 60 minutes when the journey would run past 25, otherwise 30. */
        fun suggestedMinutes(due: Long?, now: Long = Time.nowEpoch()): Int = if (due != null && due - now > 25 * 60) 60 else 30
    }
}
