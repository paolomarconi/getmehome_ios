package ie.getmehome.data

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot

/** A bike share docking station (dublinbikes, Santander Cycles). */
data class BikeStation(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val bikes: Int,
    val spaces: Int,
    val open: Boolean,
    val ebikes: Int = 0,
)

/** Picks docks and works out rough times for "Cycle there". No network: see [Stadia.cycle] for the real route. */
object Cycling {
    private const val MIN_M = 500.0
    private const val MAX_M = 15_000.0
    private const val MAX_DOCK_WALK_M = 800.0
    private const val DETOUR = 1.25          // the journey planner's allowance for streets not being straight
    private const val WALK_M_PER_S = 1.3     // and its walking speed

    /** A dock to take a bike from and one to leave it at. */
    data class Docks(val start: BikeStation, val end: BikeStation, val walkStartMin: Int, val walkEndMin: Int)

    /** Straight-line metres; accurate enough within a city. */
    fun metres(a: LatLon, b: LatLon): Double =
        hypot((b.lat - a.lat) * 110_540.0, (b.lon - a.lon) * 111_320.0 * cos((a.lat + b.lat) / 2 * PI / 180.0))

    /** Too short to bother with, or too far for most people: the card isn't shown. */
    fun isSensible(from: LatLon, to: LatLon): Boolean = metres(from, to) in MIN_M..MAX_M

    /** Rough minutes, shown before the route has been asked for. */
    fun roughMinutes(from: LatLon, to: LatLon): Int =
        ceil(metres(from, to) * DETOUR / (Stadia.CYCLE_KMH / 3.6) / 60).toInt().coerceAtLeast(1)

    private fun walkMinutes(m: Double): Int = ceil(m * DETOUR / WALK_M_PER_S / 60).toInt().coerceAtLeast(1)

    /** The nearest dock with a bike and the nearest to the destination with a space, or null if either is a long walk. */
    fun docks(stations: List<BikeStation>, from: LatLon, to: LatLon): Docks? {
        fun nearest(p: LatLon, ok: (BikeStation) -> Boolean) = stations.filter { it.open && ok(it) }
            .map { it to metres(p, LatLon(it.lat, it.lon)) }.minByOrNull { it.second }?.takeIf { it.second <= MAX_DOCK_WALK_M }
        val (start, a) = nearest(from) { it.bikes > 0 } ?: return null
        val (end, b) = nearest(to) { it.spaces > 0 } ?: return null
        if (start.id == end.id) return null
        return Docks(start, end, walkMinutes(a), walkMinutes(b))
    }
}
