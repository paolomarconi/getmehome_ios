package ie.getmehome.data

import ie.getmehome.resources.Res
import ie.getmehome.resources.city_belfast
import ie.getmehome.resources.city_birmingham
import ie.getmehome.resources.city_cork
import ie.getmehome.resources.city_dublin
import ie.getmehome.resources.city_galway
import ie.getmehome.resources.city_limerick
import ie.getmehome.resources.city_london
import ie.getmehome.resources.city_manchester
import ie.getmehome.resources.city_waterford
import org.jetbrains.compose.resources.DrawableResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

private const val NTA_AS_IS = "The National Transport Authority provides its data \"as is\" and isn't responsible for any errors or inaccuracies."
private val NTA_LINK = "National Transport Authority" to "https://www.nationaltransport.ie/"

/**
 * Cities the app covers. Dublin, Cork, Limerick, Galway and Waterford have full timetables and journey planning
 * (all from the national TFI feed); Belfast has timetables and planning from Translink (no live bus positions yet);
 * Manchester and Birmingham have timetables, planning and live buses from England's Bus Open Data Service;
 * London has live data instead of timetables, and its journeys are planned by Transport for London.
 */
enum class City(
    val id: String,
    val label: String,
    val lat: Double,
    val lon: Double,
    /** Path prefix of this city's endpoints on the Get Me Home! server. */
    val apiPrefix: List<String>,
    /** Route filters on the Search tab, in order. */
    val modes: List<TransitMode>,
    val hasTimetables: Boolean,
    val hasJourneyPlanner: Boolean,
    val bikeScheme: String,
    /** Shown in Settings. The wording TfL and the National Transport Authority ask for is part of their licences. */
    val dataCredit: String,
    /** Landmark illustration shown faintly behind the Saved page (the app's own artwork). */
    val backdrop: DrawableResource,
    val landmark: String,
    /** Credit for the backdrop image, if it isn't the app's own artwork (empty = none). */
    val photoCredit: String,
    /** Example shown in the route search box. */
    val routeHint: String,
    /** A route number to suggest in the "show buses on route" box. */
    val routeExample: String = "65B",
    /** True where one fare covers changes between buses for 90 minutes (TFI 90): Dublin and Cork so far. */
    val hasTfi90: Boolean = true,
    /** False where the operator publishes no live bus positions (Belfast): the map shows timetables only. */
    val hasLiveBuses: Boolean = true,
    /** How fares are paid, as shown with journey results ("Adult Leap fares"). */
    val fareName: String = "Leap",
    /** Explains the fare estimates under journey results; null = the TFI Leap Card wording. */
    val fareNote: String? = null,
    /** False where journey plans always show adult fares, whatever fare type is chosen (London). */
    val hasFareCategories: Boolean = true,
    /** A link the data licence asks for: its label and address, or null. */
    val dataLink: Pair<String, String>? = null,
) {
    DUBLIN(
        "dublin", "Dublin", 53.3498, -6.2603, listOf("v1"),
        listOf(TransitMode.BUS, TransitMode.LUAS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "dublinbikes",
        dataCredit = "Timetables and live data: National Transport Authority / Transport for Ireland, CC BY 4.0. " +
            "Live train positions: Irish Rail. Bikes: dublinbikes (Dublin City Council / JCDecaux), CC BY 4.0. " + NTA_AS_IS,
        backdrop = Res.drawable.city_dublin, landmark = "O'Connell Street: the O'Connell Monument, the Spire and the GPO",
        photoCredit = "", dataLink = NTA_LINK,
        routeHint = "Route, e.g. 65B, Green, DART",
    ),
    CORK(
        "cork", "Cork", 51.8985, -8.4756, listOf("v1", "cork"),
        listOf(TransitMode.BUS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "TFI Bikes",
        dataCredit = "Timetables and live data: National Transport Authority / Transport for Ireland, CC BY 4.0 " +
            "(Bus Éireann city and suburban buses, Irish Rail commuter and Intercity trains). " +
            "Live train positions: Irish Rail. Bikes: TFI Bikes. " + NTA_AS_IS,
        backdrop = Res.drawable.city_cork, landmark = "the River Lee, Shandon and St Fin Barre's",
        photoCredit = "", dataLink = NTA_LINK,
        routeHint = "Route, e.g. 208, 220, Cobh", routeExample = "208",
    ),
    LIMERICK(
        "limerick", "Limerick", 52.6638, -8.6267, listOf("v1", "limerick"),
        listOf(TransitMode.BUS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "TFI Bikes",
        dataCredit = "Timetables and live data: National Transport Authority / Transport for Ireland, CC BY 4.0 " +
            "(Bus Éireann city and suburban buses, Irish Rail trains). Live train positions: Irish Rail. Bikes: TFI Bikes. " + NTA_AS_IS,
        backdrop = Res.drawable.city_limerick, landmark = "King John's Castle and the Shannon",
        photoCredit = "", dataLink = NTA_LINK,
        routeHint = "Route, e.g. 301, 304", routeExample = "301", hasTfi90 = false,
    ),
    GALWAY(
        "galway", "Galway", 53.2707, -9.0568, listOf("v1", "galway"),
        listOf(TransitMode.BUS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "TFI Bikes",
        dataCredit = "Timetables and live data: National Transport Authority / Transport for Ireland, CC BY 4.0 " +
            "(city and suburban buses, Irish Rail trains). Live train positions: Irish Rail. Bikes: TFI Bikes. " + NTA_AS_IS,
        backdrop = Res.drawable.city_galway, landmark = "the Long Walk and the Spanish Arch",
        photoCredit = "", dataLink = NTA_LINK,
        routeHint = "Route, e.g. 401, 404", routeExample = "401", hasTfi90 = false,
    ),
    WATERFORD(
        "waterford", "Waterford", 52.2593, -7.1101, listOf("v1", "waterford"),
        listOf(TransitMode.BUS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "TFI Bikes",
        dataCredit = "Timetables and live data: National Transport Authority / Transport for Ireland, CC BY 4.0 " +
            "(city and suburban buses, Irish Rail trains). Live train positions: Irish Rail. Bikes: TFI Bikes. " + NTA_AS_IS,
        backdrop = Res.drawable.city_waterford, landmark = "Reginald's Tower and the Quay",
        photoCredit = "", dataLink = NTA_LINK,
        routeHint = "Route, e.g. 601, 602", routeExample = "601", hasTfi90 = false,
    ),
    BELFAST(
        "belfast", "Belfast", 54.5973, -5.9301, listOf("v1", "belfast"),
        listOf(TransitMode.BUS, TransitMode.RAIL),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "Belfast Bikes",
        dataCredit = "Timetables: Translink (Metro, Glider, NI Railways, Enterprise and Ulsterbus), via OpenDataNI, " +
            "Open Government Licence v3.0. Translink doesn't publish live bus positions yet, so times are timetabled.",
        backdrop = Res.drawable.city_belfast, landmark = "Samson and Goliath, the Harland & Wolff cranes",
        photoCredit = "",
        routeHint = "Route, e.g. G1, 9A, Bangor", routeExample = "G1", hasTfi90 = false, hasLiveBuses = false,
        fareName = "contactless",
        fareNote = "Fares are estimates for contactless on Metro and Glider (£2.30, then £1.70, capped at £4 a day); " +
            "\"+\" means part of the trip (a train or Ulsterbus) may cost more.",
    ),
    MANCHESTER(
        "manchester", "Manchester", 53.4794, -2.2453, listOf("v1", "manchester"),
        listOf(TransitMode.BUS, TransitMode.LUAS),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "Bike hire",
        dataCredit = "Timetables and live bus positions: Bus Open Data Service (Department for Transport), " +
            "Open Government Licence v3.0 (Bee Network buses and Metrolink trams). Live positions aren't published " +
            "for trams.",
        backdrop = Res.drawable.city_manchester, landmark = "Castlefield's viaducts and the Beetham Tower",
        photoCredit = "",
        routeHint = "Route, e.g. 86, 192, V1", routeExample = "86", hasTfi90 = false,
        fareName = "Bee Network",
        fareNote = "Fares are estimates: a £2 Bee Network single covers any buses for an hour, and a day's travel " +
            "is capped at £5; \"+\" means a Metrolink tram (priced by zone) is extra.",
    ),
    BIRMINGHAM(
        "birmingham", "Birmingham", 52.4797, -1.9027, listOf("v1", "birmingham"),
        listOf(TransitMode.BUS, TransitMode.LUAS),
        hasTimetables = true, hasJourneyPlanner = true, bikeScheme = "Bike hire",
        dataCredit = "Timetables and live bus positions: Bus Open Data Service (Department for Transport), " +
            "Open Government Licence v3.0 (West Midlands buses and Metro trams). Live positions aren't published " +
            "for trams.",
        backdrop = Res.drawable.city_birmingham, landmark = "the Rotunda and the Bull Ring",
        photoCredit = "",
        routeHint = "Route, e.g. 9, 50, X51", routeExample = "50", hasTfi90 = false,
        fareName = "bus",
        fareNote = "Fares are estimates: £2 for each bus (£1.50 if you're under 19); \"+\" means a West Midlands " +
            "Metro tram is extra.",
    ),
    LONDON(
        "london", "London", 51.5072, -0.1276, listOf("v1", "london"),
        listOf(TransitMode.BUS, TransitMode.TUBE, TransitMode.RAIL),
        hasTimetables = false, hasJourneyPlanner = true, bikeScheme = "Santander Cycles",
        dataCredit = "Powered by TfL Open Data. Contains OS data © Crown copyright and database rights 2016. " +
            "Geomni UK Map data © and database rights 2019. Journey plans by Transport for London. Bus positions: Bus Open Data Service " +
            "(contains public sector information licensed under the Open Government Licence v3.0). " +
            "Underground and Overground train positions are estimates.",
        backdrop = Res.drawable.city_london, landmark = "the Houses of Parliament",
        photoCredit = "",
        routeHint = "Line or route, e.g. Victoria, 25", hasTfi90 = false,
        fareName = "pay as you go",
        fareNote = "Fares are adult pay as you go: £1.85 covers any buses and trams for an hour, and Tube and train " +
            "prices come from TfL. \"+\" or \"Fare varies\" means TfL gave no price for part of the trip.",
        hasFareCategories = false,
    );

    /** "Rail" reads as "Overground" in London, and the Luas is a tram in England. */
    fun modeLabel(m: TransitMode): String = when {
        this == LONDON && m == TransitMode.RAIL -> "Overground"
        (this == MANCHESTER || this == BIRMINGHAM) && m == TransitMode.LUAS -> "Tram"
        else -> m.label
    }

    /** The kinds of transport to choose from when planning a journey. */
    fun planModeLabel(m: TransitMode): String = when {
        this == DUBLIN && m == TransitMode.RAIL -> "Train / DART"
        this == LONDON && m == TransitMode.BUS -> "Bus / tram"
        this == LONDON && m == TransitMode.TUBE -> "Tube / DLR"
        this == LONDON && m == TransitMode.RAIL -> "Overground / train"
        else -> modeLabel(m)
    }

    /** Whose fares journey plans show, e.g. "Adult Leap fares". */
    fun fareLabel(c: FareCategory): String = "${(if (hasFareCategories) c else FareCategory.ADULT).label} $fareName fares"

    /** Rough distance in km from a point to the city centre. */
    fun distanceKm(lat: Double, lon: Double): Double =
        hypot((lat - this.lat) * 111.32, (lon - this.lon) * 111.32 * cos(this.lat * PI / 180.0))

    companion object {
        fun byId(id: String?): City? = entries.firstOrNull { it.id == id }
        fun nearest(lat: Double, lon: Double): City = entries.minBy { it.distanceKm(lat, lon) }

        /** "Dublin, Cork and Limerick": the cities with journey planning, for help text. */
        fun plannerCities(conjunction: String = "and"): String = joinLabels(entries.filter { it.hasJourneyPlanner }, conjunction)

        /** "Dublin, Cork, Limerick, Galway, Waterford or London": every city, for help text. */
        fun allCities(conjunction: String = "and"): String = joinLabels(entries, conjunction)

        private fun joinLabels(cities: List<City>, conjunction: String): String {
            val labels = cities.map { it.label }
            return if (labels.size < 2) labels.joinToString() else labels.dropLast(1).joinToString(", ") + " $conjunction " + labels.last()
        }
    }
}
