package ie.getmehome.data

/** Whose fares to show and to use for the "Cheapest" estimate, which the server works out (planner.py). */
enum class FareCategory(val label: String) {
    ADULT("Adult"),
    YOUNG_ADULT("Young adult / student"),
    CHILD("Child"),
}

object Fares {
    const val TFI90_WINDOW_SEC = 90 * 60

    /** Rough Zone 1 boundary for rail: stations more than this far from O'Connell Bridge may cost extra. */
    const val ZONE1_RADIUS_M = 16_000.0
    const val CITY_LAT = 53.3473
    const val CITY_LON = -6.2591

    /** Dublin Bus Express (e.g. 46X) and Nitelink (e.g. N4) aren't covered by TFI 90. */
    fun isExpressOrNitelink(shortName: String): Boolean =
        Regex("^\\d+[Xx]$").matches(shortName) || Regex("^[Nn]\\d+[A-Za-z]?$").matches(shortName)
}

/** One line of a city's fare table: what it's for, and the price for adult / young adult & student / child. */
data class FareRow(val label: String, val adult: String, val youngAdult: String, val child: String) {
    fun forCategory(c: FareCategory): String = when (c) {
        FareCategory.ADULT -> adult
        FareCategory.YOUNG_ADULT -> youngAdult
        FareCategory.CHILD -> child
    }
}

/** The fares shown in Settings for one city. */
data class CityFareSheet(
    val title: String,
    val rows: List<FareRow>,
    val notes: List<String>,
    val source: String,
    val sourceUrl: String,
    /** Whether the adult / young adult / child columns apply (London shows adult pay-as-you-go only). */
    val hasCategories: Boolean = true,
)

/**
 * Fare information for every city the app covers. Only the active city's sheet is shown.
 * These are the 2027 fares, checked December 2026: the app isn't released before they start, so the 2026 ones aren't kept.
 * Update them when the NTA, TfL or an operator changes fares, together with planner.py on the server.
 *
 * Irish fares are from the NTA's Fares Determination 2026 (nationaltransport.ie). It gives no start day: January 2027 is
 * the date reported in the press, and none has been given for Limerick, Galway and Waterford.
 */
object CityFares {
    private const val TFI_URL = "https://www.transportforireland.ie/fares/leap-card/tfi-90-minute-fare/"

    private val regional = CityFareSheet(
        title = "TFI Leap Card - city buses",
        rows = listOf(FareRow("Bus fare (each ride)", "€1.70", "€0.85", "€0.55")),
        notes = listOf(
            "Each bus ride is a separate fare: the 90-minute fare isn't available here yet.",
            "Trains are priced by distance - buy at the station or on the Irish Rail app.",
        ),
        source = "Transport for Ireland",
        sourceUrl = "https://www.transportforireland.ie/fares/leap-card/",
    )

    fun forCity(city: City): CityFareSheet = when (city) {
        City.DUBLIN -> CityFareSheet(
            title = "TFI Leap Card - Dublin (Zone 1)",
            rows = listOf(
                FareRow("TFI 90-minute fare", "€2.30", "€1.15", "€0.75"),
                FareRow("Express / Nitelink", "€2.75", "€1.40", "€0.90"),
                FareRow("Daily cap", "€6.90", "€3.45", "€2.25"),
                FareRow("Weekly cap (Mon-Sun)", "€27.60", "€13.80", "€9.00"),
            ),
            notes = listOf(
                "One TFI 90 fare covers Dublin Bus, Go-Ahead, Luas, DART and commuter rail in Zone 1 for 90 minutes.",
                "Tap on and off for DART, commuter rail and Luas. Trains beyond Zone 1 cost more.",
            ),
            source = "Transport for Ireland",
            sourceUrl = TFI_URL,
        )
        City.CORK -> CityFareSheet(
            title = "TFI Leap Card - Cork city",
            rows = listOf(
                FareRow("TFI 90-minute fare", "€1.70", "€0.85", "€0.55"),
                FareRow("Daily cap", "€5.10", "€2.55", "€1.65"),
                FareRow("Weekly cap (Mon-Sun)", "€20.40", "€10.20", "€6.60"),
            ),
            notes = listOf(
                "One fare covers changing between Cork city buses for 90 minutes.",
                "Not on routes 200, 226, 228, 240, 241, 245, 260 and 261, or on trains.",
            ),
            source = "Transport for Ireland",
            sourceUrl = TFI_URL,
        )
        City.LIMERICK, City.GALWAY, City.WATERFORD -> regional
        City.BELFAST -> CityFareSheet(
            title = "Contactless - Belfast Metro and Glider",
            rows = listOf(
                FareRow("First journey of the day", "£2.30", "", ""),
                FareRow("Second journey", "£1.70", "", ""),
                FareRow("Third and later journeys", "Free", "", ""),
                FareRow("Daily cap", "£4.00", "", ""),
            ),
            notes = listOf(
                "Tap your bank card or phone when you board any Metro bus or Glider.",
                "Children travel at about half fare and yLink (16-23) gets a third off - ask the driver or use mLink.",
                "NI Railways and Ulsterbus are priced by distance.",
            ),
            source = "Translink",
            sourceUrl = "https://www.translink.co.uk/contactless",
            hasCategories = false,
        )
        City.MANCHESTER -> CityFareSheet(
            title = "Bee Network buses - Greater Manchester",
            rows = listOf(
                FareRow("Single (any buses for 1 hour)", "£2.00", "£1.00 child", ""),
                FareRow("Day ticket, all Bee Network buses", "£5.00", "£2.50 child", ""),
            ),
            notes = listOf(
                "Pay by contactless or cash on any Bee Network bus; a single is a hopper for an hour.",
                "Metrolink trams are priced by zone - buy before you board or tap in and out.",
                "Bus fares are frozen for 2027.",
            ),
            source = "Bee Network",
            sourceUrl = "https://tfgm.com/tickets-and-passes",
            hasCategories = false,
        )
        City.BIRMINGHAM -> CityFareSheet(
            title = "National Express West Midlands buses",
            rows = listOf(
                FareRow("Adult single", "£2.00", "", ""),
                FareRow("Under 19 single", "£1.50", "", ""),
            ),
            notes = listOf(
                "Tap your card or phone on National Express buses; other operators set their own fares.",
                "nBus and Metro day and week tickets cover every bus and the West Midlands Metro.",
                "West Midlands Metro trams are priced separately.",
            ),
            source = "National Express West Midlands",
            sourceUrl = "https://nxbus.co.uk/west-midlands/tickets-prices/single-trips-day-tickets",
            hasCategories = false,
        )
        City.LONDON -> CityFareSheet(
            title = "Pay as you go - London buses and trams",
            rows = listOf(
                FareRow("Bus or tram (Hopper fare)", "£1.85", "", ""),
                FareRow("Daily bus and tram cap", "£5.55", "", ""),
            ),
            notes = listOf(
                "With contactless or Oyster, unlimited bus and tram journeys within one hour of the first touch in.",
                "Tube and Overground fares depend on zones and time of day.",
            ),
            source = "Transport for London",
            sourceUrl = "https://tfl.gov.uk/fares/find-fares/bus-and-tram-fares",
            hasCategories = false,
        )
    }
}
