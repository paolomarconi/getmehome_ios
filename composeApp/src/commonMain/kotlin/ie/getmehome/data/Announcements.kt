package ie.getmehome.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** One service announcement: a disruption, diversion, closed stop or holiday change. */
data class Announcement(
    val title: String,
    val text: String,
    val url: String? = null,
    /** When it applies: start and end in epoch seconds, null = open-ended. No periods = until further notice. */
    val periods: List<Pair<Long?, Long?>> = emptyList(),
) {
    /** Whether it applies at any moment between [from] and [to] (epoch seconds). */
    fun appliesBetween(from: Long, to: Long): Boolean =
        periods.isEmpty() || periods.any { (start, end) -> (start == null || start <= to) && (end == null || end >= from) }

    /** "Until Wed 30 Dec, 18:00", or null when there are no dates to give. */
    fun datesText(now: Long): String? {
        val (start, end) = periods.filter { (_, end) -> end == null || end >= now }.minByOrNull { it.first ?: 0L } ?: return null
        val from = start?.takeIf { it > now }?.let(::format)
        val until = end?.let(::format)
        return when {
            from != null && until != null -> "$from to $until"
            from != null -> "From $from"
            until != null -> "Until $until"
            else -> null
        }
    }

    private fun format(epoch: Long): String = "${Time.dateText(Time.local(epoch).date)}, ${Time.clock(epoch)}"
}

/** An announcement as listed in the pop-up, with the routes or stops it is [about] where that isn't obvious. */
data class ListedAnnouncement(val announcement: Announcement, val about: List<String> = emptyList())

/** Every current announcement for the active city, by route and stop. */
class Announcements(
    private val all: List<Announcement> = emptyList(),
    private val routes: Map<String, List<Int>> = emptyMap(),
    private val stops: Map<String, List<Int>> = emptyMap(),
) {
    /** What applies to a route now or within a day, so tomorrow's changes are seen today. */
    fun forRoute(routeId: String, now: Long): List<ListedAnnouncement> =
        find(routes, routeId, now, now + SOON).map { ListedAnnouncement(it) }

    fun forStop(stopId: String, now: Long): List<ListedAnnouncement> =
        find(stops, stopId, now, now + SOON).map { ListedAnnouncement(it) }

    /** What applies to a planned journey's routes, and the stops where you get on and off, while you'd be on board. */
    fun forJourney(option: JourneyOption): List<ListedAnnouncement> {
        val found = LinkedHashMap<String, Pair<Announcement, MutableSet<String>>>()
        fun add(a: Announcement, about: String?) {
            // London's journey planner repeats notices that are in the list too, under a different title.
            val entry = found.getOrPut(a.text.ifEmpty { a.title }) { a to linkedSetOf() }
            if (!about.isNullOrEmpty()) entry.second += about
        }
        option.legs.filterIsInstance<LegView.Ride>().forEach { ride ->
            val route = ride.route
            val name = route?.shortName?.let { if (it.firstOrNull()?.isDigit() == true) "Route $it" else it }
            if (route != null) find(routes, route.gtfsId, ride.depEpoch, ride.arrEpoch).forEach { add(it, name) }
            ride.announcements.forEach { add(it, name) }
            for (stop in listOfNotNull(ride.from, ride.to)) {
                find(stops, stop.gtfsId, ride.depEpoch, ride.arrEpoch).forEach { add(it, stop.name) }
            }
        }
        return found.values.map { (a, about) -> ListedAnnouncement(a, about.toList()) }
    }

    private fun find(index: Map<String, List<Int>>, id: String, from: Long, to: Long): List<Announcement> =
        index[id].orEmpty().mapNotNull { all.getOrNull(it) }.filter { it.appliesBetween(from, to) }

    companion object {
        private const val SOON = 24 * 3600L
        val NONE = Announcements()

        fun parse(o: JsonObject) = Announcements(
            all = o.arr("announcements").objects().map(::announcement),
            routes = o.obj("routes").positions(),
            stops = o.obj("stops").positions(),
        )

        fun announcement(o: JsonObject) = Announcement(
            title = o.str("title"),
            text = o.str("text"),
            url = o.strOrNull("url")?.takeIf { it.isNotBlank() },
            periods = o.arr("periods").filterIsInstance<JsonArray>().map { p -> p.epochAt(0) to p.epochAt(1) },
        )

        private fun JsonArray.epochAt(i: Int): Long? = (getOrNull(i) as? JsonPrimitive)?.longOrNull

        private fun JsonObject?.positions(): Map<String, List<Int>> = this.orEmpty().mapValues { (_, v) ->
            (v as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        }
    }
}
