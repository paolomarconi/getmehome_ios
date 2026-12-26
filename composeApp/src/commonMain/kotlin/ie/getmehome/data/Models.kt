package ie.getmehome.data

/** Shapes of the data the Get Me Home! server returns. Times are epoch seconds unless noted. */

data class LatLon(val lat: Double, val lon: Double)

data class RouteInfo(
    val gtfsId: String,
    val shortName: String,
    val longName: String,
    val agency: String,
    /** ARGB colour from the timetable, if it gives one. */
    val color: Long?,
    val textColor: Long?,
    val type: Int = 3,
    /** Other operators the timetable lists this same route under (England). */
    val alsoAgencies: List<String> = emptyList(),
    /** A different route has the same number and operator, as with Birmingham's and Wolverhampton's 1. */
    val sharesNumber: Boolean = false,
) {
    val mode: TransitMode get() = TransitMode.of(type)
}

data class StopInfo(val gtfsId: String, val code: String, val name: String, val lat: Double, val lon: Double)

data class Direction(val direction: Int, val headsign: String)

/** A departure with the server's live prediction already applied. */
data class LiveDeparture(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val headsign: String,
    val scheduled: Long,
    val predicted: Long,
    val isRealtime: Boolean,
    val canceled: Boolean,
    val skipped: Boolean,
    val delaySec: Int?,
)

data class VehicleInfo(
    val id: String,
    val label: String,
    val tripId: String?,
    val routeId: String?,
    val lat: Double,
    val lon: Double,
    val bearing: Float?,
    val timestamp: Long,
    val headsign: String,
)

data class VehicleSnapshot(val vehicles: List<VehicleInfo>, val fetchedAt: Long?)

data class ServerMeta(
    val timetableVersion: String,
    val importedAt: Long,
    val agencies: String,
    val dates: List<String>,
    val vehiclesAt: Long?,
)

/** Journey plans from the server's /plan. */
data class PlanResult(
    val options: List<JourneyOption>,
    val alreadyHome: Boolean = false,
    val message: String? = null,
)

data class JourneyOption(
    val id: String,
    val labels: List<String>,
    val leaveEpoch: Long,
    val arriveEpoch: Long,
    val durationMin: Int,
    val walkSeconds: Int,
    val transfers: Int,
    val rides: Int,
    val fare: FareEstimate,
    val legs: List<LegView>,
)

data class FareEstimate(val amount: Double, val approximate: Boolean, val text: String)

sealed interface LegView {
    data class Walk(
        val minutes: Int,
        val meters: Int,
        val toName: String,
        val from: LatLon? = null,
        val to: LatLon? = null,
    ) : LegView

    data class Ride(
        val route: RouteInfo?,
        val headsign: String,
        val from: StopInfo?,
        val to: StopInfo?,
        val depEpoch: Long,
        val arrEpoch: Long,
        val stops: Int,
        /** False for a line the app can plan with but has no route or stop pages for (e.g. London's DLR). */
        val hasPages: Boolean = true,
        /** Announcements that came with the plan itself (London, from TfL's journey planner). */
        val announcements: List<Announcement> = emptyList(),
    ) : LegView
}

/** Turn-by-turn walking directions from the server's /v1/walk. */
data class WalkDirections(
    val available: Boolean,
    val message: String? = null,
    val distanceM: Int = 0,
    val minutes: Int = 0,
    val steps: List<WalkStep> = emptyList(),
)

data class WalkStep(val text: String, val distanceM: Int, val maneuver: String)

/** A place found by the phone's map search (an address, a shop, a landmark). */
data class Place(val label: String, val lat: Double, val lon: Double)

/** One way a route runs: its line on the map. */
data class RouteLine(val direction: Int, val points: List<LatLon>)

/** The visible part of the map, for loading the stops in view. [centre] is the point in the very middle of the view. */
data class MapBox(
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
    val centre: LatLon = LatLon((south + north) / 2, (west + east) / 2),
) {
    val latSpan: Double get() = north - south

    fun contains(lat: Double, lon: Double): Boolean = lat in south..north && lon in west..east

    companion object {
        /** The smallest box around [points], or null if there are none. */
        fun around(points: List<LatLon>): MapBox? =
            if (points.isEmpty()) null
            else MapBox(points.minOf { it.lat }, points.minOf { it.lon }, points.maxOf { it.lat }, points.maxOf { it.lon })
    }
}

/** A live Irish Rail train (DART, commuter or Intercity), from Irish Rail's realtime service. */
data class RailTrain(
    val code: String,
    val lat: Double,
    val lon: Double,
    /** "running" or "not_started" (waiting at its first station). */
    val status: String,
    val direction: String,
    /** "dart" or "train". */
    val kind: String,
    /** Irish Rail's own message, e.g. ["P511", "Cobh to Cork", "Expected Departure 09:30"]. */
    val lines: List<String>,
) {
    val running: Boolean get() = status == "running"
    val isDart: Boolean get() = kind == "dart"
    /** "Cobh to Cork" when the message has it. */
    val route: String get() = lines.getOrNull(1) ?: direction
}

data class RailSnapshot(val trains: List<RailTrain>, val fetchedAt: Long?)

data class BikeSnapshot(val stations: List<BikeStation>, val fetchedAt: Long?, val scheme: String)
