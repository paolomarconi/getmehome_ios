package ie.getmehome.data

/** Simplified GTFS route_type (handles both basic and extended route type codes). */
enum class TransitMode(val label: String) {
    BUS("Bus"),
    LUAS("Luas"),
    TUBE("Tube"),
    RAIL("Rail");

    /** The journey planner's name for this kind of transport. */
    val serverName: String get() = when (this) { BUS -> "bus"; LUAS -> "luas"; TUBE -> "tube"; RAIL -> "rail" }

    companion object {
        fun of(routeType: Int): TransitMode = when (routeType) {
            0, 5, in 900..999 -> LUAS          // tram / light rail
            401 -> TUBE                        // metro (the London Underground, as sent by the server)
            1, 2, in 100..199, in 400..499 -> RAIL
            else -> BUS
        }
    }
}
