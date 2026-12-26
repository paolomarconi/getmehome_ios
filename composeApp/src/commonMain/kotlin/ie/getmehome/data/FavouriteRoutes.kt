package ie.getmehome.data

/**
 * How a favourite route is saved: its public number and its operator, e.g. "120<tab>Go-Ahead Ireland".
 *
 * The number alone isn't enough: Dublin Bus and Go-Ahead Ireland each run a 120, to different places. The
 * route_id isn't used because it can change between timetable releases.
 */
object FavouriteRoutes {
    private const val SEPARATOR = '\t'

    /** Where one operator runs two different routes with the same number, where the route goes is added. */
    fun key(route: RouteInfo): String {
        val key = "${route.shortName}$SEPARATOR${route.agency}"
        return if (route.sharesNumber) "$key$SEPARATOR${route.longName}" else key
    }

    /** The route number in a saved favourite. */
    fun number(saved: String): String = saved.substringBefore(SEPARATOR)

    /** The operator in a saved favourite. */
    fun operator(saved: String): String = saved.substringAfter(SEPARATOR, "").substringBefore(SEPARATOR)

    /**
     * Brings saved favourites in line with [routes]:
     * - One saved under an operator whose copy of the route has been joined to another's follows it there.
     * - One whose number and operator turn out to stand for several routes becomes each of them: which one was meant
     *   isn't known, and those are the ones that were starred until now.
     * Favourites that match nothing in [routes] are left alone, in case they come back.
     */
    fun upgrade(saved: List<String>, routes: Collection<RouteInfo>): List<String> {
        val current = routes.mapTo(HashSet(), ::key)
        return saved.flatMap { s ->
            if (s in current) return@flatMap listOf(s)
            val sameNumber = routes.filter { it.shortName.equals(number(s), ignoreCase = true) }
            val operator = operator(s)
            val matches = sameNumber.filter { it.agency == operator }
                .ifEmpty { sameNumber.filter { operator in it.alsoAgencies } }
                .map(::key).distinct()
            // One that says where it goes was a choice between several routes, so don't guess among them.
            if (matches.isEmpty() || (matches.size > 1 && s.count { it == SEPARATOR } > 1)) listOf(s) else matches
        }.distinct()
    }
}
