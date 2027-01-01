package ie.getmehome.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * All transit data, from the Get Me Home! server (the same endpoints the Android app uses). Every call is safe:
 * on a network or server problem it returns an empty result and publishes the message on [error].
 */
class TransitRepository(private val api: ApiClient = ApiClient()) {

    private val _error = MutableStateFlow<String?>(null)
    /** Last network/server problem, or null once a call succeeds again. */
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _version = MutableStateFlow(0)
    /** Bumped when the city changes or the user retries, so screens reload. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun retry() { _version.value = _version.value + 1 }

    /** Pull to refresh: checks the server (updating [error]), then has every screen reload. */
    suspend fun refresh() { meta(); retry() }

    var city: City = City.DUBLIN
        private set

    fun setCity(c: City) {
        if (c == city) return
        city = c
        routeCache = null
        stopCache.clear()
        _error.value = null
        _announcements.value = Announcements.NONE
        retry()
    }

    private val _announcements = MutableStateFlow(Announcements.NONE)
    /** Service announcements for the active city, kept fresh by [loadAnnouncements]. */
    val announcements: StateFlow<Announcements> = _announcements.asStateFlow()

    /** An extra, so a failure is silent: the last answer stays, and each announcement still ends when it's over. */
    suspend fun loadAnnouncements() {
        val forCity = city
        try {
            val latest = Announcements.parse(api.get(path("announcements")))
            if (forCity == city) _announcements.value = latest
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Endpoint path for the active city, e.g. v1/routes (Dublin) or v1/london/routes. */
    private fun path(vararg segments: String): List<String> = city.apiPrefix + segments

    private suspend fun <T> call(default: T, block: suspend () -> T): T = try {
        block().also { _error.value = null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _error.value = e.message ?: "Can't reach the Get Me Home! server"
        default
    }

    // ---- routes and stops ------------------------------------------------------------------------------
    private var routeCache: Pair<Long, Map<String, RouteInfo>>? = null
    private var routeCacheCity: City? = null

    /** Called with a city's full route list each time it is downloaded. */
    var onRoutesLoaded: ((City, Collection<RouteInfo>) -> Unit)? = null

    @OptIn(ExperimentalTime::class)
    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    suspend fun routesById(): Map<String, RouteInfo> {
        val forCity = city
        routeCache?.let { (at, map) -> if (routeCacheCity == forCity && nowMs() - at < 30 * 60_000L) return map }
        val map = call(emptyMap()) {
            api.get(path("routes"), mapOf("all" to "true")).arr("routes").objects().map { it.toRoute() }
                .associateBy { it.gtfsId }
        }
        if (map.isNotEmpty() && forCity == city) {
            routeCache = nowMs() to map; routeCacheCity = forCity
            onRoutesLoaded?.invoke(forCity, map.values)
        }
        return map
    }

    suspend fun meta(): ServerMeta? = call(null) {
        val o = api.get(path("meta"))
        ServerMeta(
            timetableVersion = o.str("timetableVersion"),
            importedAt = o.long("importedAt"),
            agencies = o.str("agencies"),
            dates = o.arr("dates").strings(),
            vehiclesAt = o.obj("realtime")?.longOrNull("vehiclesAt"),
        )
    }

    suspend fun searchRoutes(query: String, mode: TransitMode? = null): List<RouteInfo> = call(emptyList()) {
        api.get(path("routes"), mapOf("q" to query.trim(), "mode" to mode?.name?.lowercase()))
            .arr("routes").objects().map { it.toRoute() }
    }

    suspend fun searchStops(query: String): List<StopInfo> {
        val q = query.trim()
        if (q.length < 2 && q.toIntOrNull() == null) return emptyList()
        return call(emptyList()) {
            api.get(path("stops"), mapOf("q" to q)).arr("stops").objects().map { it.toStop() }.distinctBy { it.gtfsId }
        }
    }

    suspend fun route(gtfsId: String): RouteInfo? =
        routesById()[gtfsId] ?: call(null) { api.get(path("routes", gtfsId)).obj("route")?.toRoute() }

    /** The route the user typed, e.g. "65B" or "Green": an exact name first, then the server's best match. */
    suspend fun findRoute(text: String): RouteInfo? {
        val t = text.trim()
        if (t.isEmpty()) return null
        routesById().values.firstOrNull { it.shortName.equals(t, ignoreCase = true) }?.let { return it }
        return searchRoutes(t).firstOrNull()
    }

    private val stopCache = HashMap<String, Pair<StopInfo, List<RouteInfo>>>()

    private suspend fun stopDetails(gtfsId: String): Pair<StopInfo, List<RouteInfo>>? {
        val key = "${city.id}:$gtfsId"
        stopCache[key]?.let { return it }
        val result = call(null) {
            val o = api.get(path("stops", gtfsId))
            val stop = o.obj("stop")?.toStop() ?: throw ApiException("Not found")
            stop to o.arr("routes").objects().map { it.toRoute() }
        }
        if (result != null) stopCache[key] = result
        return result
    }

    suspend fun stop(gtfsId: String): StopInfo? = stopDetails(gtfsId)?.first

    suspend fun routesAtStop(stopGtfsId: String): List<RouteInfo> = stopDetails(stopGtfsId)?.second.orEmpty()

    suspend fun stopsInBox(box: MapBox): List<StopInfo> = call(emptyList()) {
        api.get(
            path("stops", "in-box"),
            mapOf("south" to "${box.south}", "west" to "${box.west}", "north" to "${box.north}", "east" to "${box.east}"),
        ).arr("stops").objects().map { it.toStop() }
    }

    /** Routes to offer for "which one are you on?": those at the stops around here, nearest first, once each. */
    suspend fun routesNear(here: LatLon): List<RouteInfo> {
        val stops = stopsInBox(MapBox(south = here.lat - 0.0036, west = here.lon - 0.006, north = here.lat + 0.0036, east = here.lon + 0.006))  // about 400 m each way
            .sortedBy { val x = (it.lon - here.lon) * 0.6; val y = it.lat - here.lat; x * x + y * y }
            .take(8)
        return offered(coroutineScope { stops.map { async { routesAtStop(it.gtfsId) } }.awaitAll() }.flatten())
    }

    suspend fun directions(routeGtfsId: String): List<Direction> = call(emptyList()) {
        api.get(path("routes", routeGtfsId)).arr("directions").objects()
            .map { Direction(it.int("direction"), it.str("headsign")) }
    }

    suspend fun routeStops(routeGtfsId: String): List<StopInfo> = call(emptyList()) {
        api.get(path("routes", routeGtfsId, "stops")).arr("stops").objects().map { it.toStop() }
    }

    /** The route's lines on the map, the most used first; empty if the operator doesn't publish them. */
    suspend fun routeLines(routeGtfsId: String): List<RouteLine> = call(emptyList()) {
        api.get(path("routes", routeGtfsId, "shapes")).arr("shapes").objects().map { s ->
            RouteLine(s.int("direction"), s.arr("points").mapNotNull { (it as? JsonArray).latLon() })
        }.filter { it.points.size > 1 }
    }

    /** The next departures at a stop, or null if they couldn't be loaded (an empty list means there really are none). */
    suspend fun departures(stopGtfsId: String, limit: Int = 40): List<LiveDeparture>? = call(null) {
        api.get(path("stops", stopGtfsId, "departures"), mapOf("limit" to "$limit"))
            .arr("departures").objects().map { d ->
                LiveDeparture(
                    tripId = d.str("tripId"),
                    routeId = d.str("routeId"),
                    routeShortName = d.str("routeShortName"),
                    headsign = d.str("headsign"),
                    scheduled = d.long("scheduled"),
                    predicted = d.long("predicted"),
                    isRealtime = d.bool("realtime"),
                    canceled = d.bool("canceled"),
                    skipped = d.bool("skipped"),
                    delaySec = d.intOrNull("delaySec"),
                )
            }
    }

    suspend fun vehicles(routeGtfsId: String): VehicleSnapshot? = call(null) {
        val o = api.get(path("routes", routeGtfsId, "vehicles"))
        VehicleSnapshot(
            vehicles = o.arr("vehicles").objects().map { v ->
                VehicleInfo(
                    id = v.str("id"),
                    label = v.str("label"),
                    tripId = v.strOrNull("tripId"),
                    routeId = routeGtfsId,
                    lat = v.dbl("lat"),
                    lon = v.dbl("lon"),
                    bearing = v.dblOrNull("bearing")?.toFloat(),
                    timestamp = v.long("timestamp"),
                    headsign = v.str("headsign"),
                )
            },
            fetchedAt = o.longOrNull("fetchedAt"),
        )
    }

    /** Bike share docks in [c] with their live bikes and spaces; empty if there are none or they can't be loaded. */
    suspend fun bikeStations(c: City): List<BikeStation> = bikes(c)?.stations.orEmpty()

    /** The same with when they were counted, or null if they can't be loaded. */
    suspend fun bikes(c: City): BikeSnapshot? = extra {
        val o = api.get(listOf("v1", "bikes"), mapOf("city" to c.id))
        BikeSnapshot(
            stations = o.arr("stations").objects().map {
                BikeStation(it.str("id"), it.str("name"), it.dbl("lat"), it.dbl("lon"), it.int("bikes"), it.int("spaces"),
                    it.bool("open", true), it.int("ebikes"))
            },
            fetchedAt = o.longOrNull("at"),
            scheme = o.str("scheme").ifBlank { c.bikeScheme },
        )
    }

    /** Live positions of every Irish Rail train in the country, or null if they can't be loaded. */
    suspend fun irishRailTrains(): RailSnapshot? = extra {
        val o = api.get(listOf("v1", "rail", "trains"))
        RailSnapshot(
            trains = o.arr("trains").objects().map {
                RailTrain(it.str("code"), it.dbl("lat"), it.dbl("lon"), it.str("status"), it.str("direction"),
                    it.str("kind", "train"), it.arr("lines").strings())
            }.distinctBy { it.code },
            fetchedAt = o.longOrNull("fetchedAt"),
        )
    }

    /** Trains and hire bikes are extras from other operators: a failure gives null, with no error banner. */
    private suspend fun <T> extra(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ---- journey planning -------------------------------------------------------------------------------
    /**
     * Plans a journey. [timeEpoch] null = leave now; otherwise leave at that time, or arrive by it when
     * [arriveBy]. [modes] limits the kinds of transport (empty = all).
     */
    suspend fun plan(
        from: LatLon, to: LatLon, fare: FareCategory,
        timeEpoch: Long? = null, arriveBy: Boolean = false, modes: Set<TransitMode> = emptySet(),
    ): PlanResult = try {
        val body = buildJsonObject {
            putTrip(from, to, fare, modes)
            if (timeEpoch != null) { put("time", timeEpoch); put("arriveBy", arriveBy) }
        }
        val o = api.post(path("plan"), body)
        _error.value = null
        PlanResult(
            options = o.arrOrNull("options")?.objects()?.map { it.toOption() }.orEmpty(),
            alreadyHome = o.bool("alreadyHome"),
            message = o.strOrNull("message"),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlanResult(emptyList(), message = e.message ?: "Can't reach the Get Me Home! server")
    }

    private fun JsonObjectBuilder.putTrip(from: LatLon, to: LatLon, fare: FareCategory, modes: Set<TransitMode>) {
        putJsonObject("from") { put("lat", from.lat); put("lon", from.lon) }
        putJsonObject("to") { put("lat", to.lat); put("lon", to.lon) }
        put("fareCategory", fare.name)
        if (modes.isNotEmpty()) put("modes", JsonArray(modes.map { JsonPrimitive(it.serverName) }.distinct()))
    }

    /**
     * The next few journeys before [than] ([later] false: they arrive sooner) or after it, in time order. Empty when
     * there are none left. Unlike [plan], throws when the server can't be reached.
     */
    suspend fun planMore(
        from: LatLon, to: LatLon, fare: FareCategory, modes: Set<TransitMode>, later: Boolean, than: JourneyOption,
    ): List<JourneyOption> {
        val body = buildJsonObject {
            putTrip(from, to, fare, modes)
            put("later", later); put("leave", than.leaveEpoch); put("arrive", than.arriveEpoch)
        }
        return api.post(path("plan") + "more", body).arr("options").objects().map { it.toOption() }
    }

    private val walkCache = HashMap<String, WalkDirections>()

    /** Turn-by-turn walking directions for one walk; cached, since the same walk is often reopened. */
    suspend fun walkDirections(from: LatLon, to: LatLon, toName: String): WalkDirections {
        val key = "$from>$to|$toName"
        walkCache[key]?.let { return it }
        return try {
            val body = buildJsonObject {
                putJsonObject("from") { put("lat", from.lat); put("lon", from.lon) }
                putJsonObject("to") { put("lat", to.lat); put("lon", to.lon) }
                put("toName", toName.take(120))
            }
            val o = api.post(listOf("v1", "walk"), body)
            val result = WalkDirections(
                available = o.bool("available"),
                message = o.strOrNull("message"),
                distanceM = o.int("distanceM"),
                minutes = o.int("minutes"),
                steps = o.arrOrNull("steps")?.objects()?.map {
                    WalkStep(it.str("text"), it.int("distanceM"), it.str("maneuver"))
                }.orEmpty(),
            )
            if (walkCache.size > 50) walkCache.clear()
            walkCache[key] = result
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WalkDirections(false, e.message ?: "Can't reach the Get Me Home! server")
        }
    }

    // ---- JSON -------------------------------------------------------------------------------------------
    private fun JsonObject.toOption(): JourneyOption {
        val fare = obj("fare")
        return JourneyOption(
            id = str("id"),
            labels = arr("labels").strings(),
            leaveEpoch = long("leave"),
            arriveEpoch = long("arrive"),
            durationMin = int("durationMin"),
            walkSeconds = int("walkSeconds"),
            transfers = int("transfers"),
            rides = int("rides"),
            fare = FareEstimate(fare?.dbl("euro") ?: 0.0, fare?.bool("approximate") ?: true, fare?.str("text") ?: ""),
            legs = arr("legs").objects().map { l ->
                if (l.str("type") == "walk") {
                    LegView.Walk(
                        l.int("minutes"), l.int("meters"), l.str("toName"),
                        from = l.arrOrNull("from").latLon(),
                        to = l.arrOrNull("to").latLon(),
                    )
                } else {
                    LegView.Ride(
                        route = l.obj("route")?.toRoute(),
                        headsign = l.str("headsign"),
                        from = l.obj("from")?.toStop(),
                        to = l.obj("to")?.toStop(),
                        depEpoch = l.long("dep"),
                        arrEpoch = l.long("arr"),
                        stops = l.int("stops", 1),
                        hasPages = l.bool("hasPages", true),
                        announcements = l.arr("announcements").objects().map(Announcements::announcement),
                    )
                }
            },
        )
    }

    companion object {
        /** Once each by name, and at most ten buses, so a busy street doesn't hide the trams and trains. */
        fun offered(nearestFirst: List<RouteInfo>): List<RouteInfo> {
            val all = nearestFirst.distinctBy { it.mode to it.shortName }
            val buses = all.filter { it.mode == TransitMode.BUS }.take(10).toSet()
            return all.filter { it.mode != TransitMode.BUS || it in buses }
        }

        private fun parseColor(hex: String?): Long? =
            hex?.trim()?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000L or it }

        fun JsonObject.toRoute() = RouteInfo(
            gtfsId = str("id"),
            shortName = str("shortName"),
            longName = str("longName"),
            agency = str("agency"),
            color = parseColor(strOrNull("color")),
            textColor = parseColor(strOrNull("textColor")),
            type = int("type", 3),
            alsoAgencies = arr("alsoAgencies").strings(),
            sharesNumber = bool("sharesNumber"),
        )

        fun JsonObject.toStop() = StopInfo(
            gtfsId = str("id"),
            code = str("code"),
            name = str("name"),
            lat = dbl("lat"),
            lon = dbl("lon"),
        )

        /** Natural order: 1, 4, 7, 7A, 9, 13, 65B, C1, G2, N4... */
        val routeOrder: Comparator<RouteInfo> = compareBy<RouteInfo>(
            { r -> r.shortName.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
            { r -> r.shortName },
        )
    }
}
