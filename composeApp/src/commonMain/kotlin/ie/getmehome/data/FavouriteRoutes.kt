package ie.getmehome.data

/**
 * How a favourite route is saved: its public number and its operator, e.g. "120<tab>Go-Ahead Ireland".
 *
 * The number alone isn't enough: Dublin Bus and Go-Ahead Ireland each run a 120, to different places. The
 * route_id isn't used because it can change between timetable releases.
 */
object FavouriteRoutes {
    private const val SEPARATOR = '\t'

    fun key(route: RouteInfo): String = "${route.shortName}$SEPARATOR${route.agency}"

    /** The route number in a saved favourite. */
    fun number(saved: String): String = saved.substringBefore(SEPARATOR)

    /** The operator in a saved favourite. */
    fun operator(saved: String): String = saved.substringAfter(SEPARATOR, "")
}
