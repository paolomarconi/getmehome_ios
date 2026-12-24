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

/** The visible part of the map, for loading the stops in view. */
data class MapBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    val latSpan: Double get() = north - south
}
