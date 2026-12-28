package ie.getmehome.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put

data class HomePlace(val lat: Double, val lon: Double, val label: String)

/** A saved destination ("Work", "Gran's"), per city. */
data class SavedPlace(val id: String, val name: String, val lat: Double, val lon: Double, val address: String) {
    companion object {
        fun listToJson(list: List<SavedPlace>): JsonArray = JsonArray(list.map { p ->
            buildJsonObject {
                put("id", p.id); put("name", p.name); put("lat", p.lat); put("lon", p.lon); put("address", p.address)
            }
        })

        fun listFromJson(items: JsonArray): List<SavedPlace> = items.objects().map {
            SavedPlace(it.str("id"), it.str("name"), it.dbl("lat"), it.dbl("lon"), it.str("address"))
        }
    }
}

/**
 * Everything the app remembers on this phone (iOS: UserDefaults), the same choices as the Android app: the city,
 * home per city, fare type, favourite stops and routes and saved places per city, and walking and cycling choices.
 */
class Prefs(private val s: Settings = Settings()) {

    private fun key(base: String, city: City) = if (city == City.DUBLIN) base else "${base}_${city.id}"

    // ---- city ---------------------------------------------------------------------------------------------
    private val _cityPreference = MutableStateFlow(s.getString(KEY_CITY_PREF, CITY_AUTO))
    /** "auto" = nearest city each time the app opens; otherwise a city id. */
    val cityPreference: StateFlow<String> = _cityPreference.asStateFlow()

    fun setCityPreference(value: String) {
        _cityPreference.value = value
        s.putString(KEY_CITY_PREF, value)
    }

    private val _activeCity = MutableStateFlow(City.byId(s.getStringOrNull(KEY_LAST_CITY)) ?: City.DUBLIN)
    val activeCity: StateFlow<City> = _activeCity.asStateFlow()

    fun setActiveCity(city: City) {
        _activeCity.value = city
        s.putString(KEY_LAST_CITY, city.id)
        showSaved(city)
    }

    /** Puts what's stored for [city] on screen. */
    private fun showSaved(city: City) {
        _home.value = readHome(city)
        _favStops.value = readList(key(KEY_FAV_STOPS, city))
        _favRoutes.value = readList(key(KEY_FAV_ROUTES, city))
        _places.value = readPlaces(city)
        _journeys.value = readJourneys(city)
    }

    // ---- home ---------------------------------------------------------------------------------------------
    private val _home = MutableStateFlow(readHome(_activeCity.value))
    /** Home in the active city. */
    val home: StateFlow<HomePlace?> = _home.asStateFlow()

    fun setHome(place: HomePlace?) {
        _home.value = place
        writeHome(_activeCity.value, place)
    }

    private fun writeHome(c: City, place: HomePlace?) {
        if (place == null) {
            listOf(KEY_HOME_LAT, KEY_HOME_LON, KEY_HOME_LABEL).forEach { s.remove(key(it, c)) }
        } else {
            s.putString(key(KEY_HOME_LAT, c), place.lat.toString())
            s.putString(key(KEY_HOME_LON, c), place.lon.toString())
            s.putString(key(KEY_HOME_LABEL, c), place.label)
        }
    }

    private fun readHome(city: City): HomePlace? {
        val lat = s.getStringOrNull(key(KEY_HOME_LAT, city))?.toDoubleOrNull() ?: return null
        val lon = s.getStringOrNull(key(KEY_HOME_LON, city))?.toDoubleOrNull() ?: return null
        return HomePlace(lat, lon, s.getString(key(KEY_HOME_LABEL, city), "Home"))
    }

    // ---- fare type ----------------------------------------------------------------------------------------
    private val _fareCategory = MutableStateFlow(
        FareCategory.entries.firstOrNull { it.name == s.getStringOrNull(KEY_FARE) } ?: FareCategory.ADULT
    )
    val fareCategory: StateFlow<FareCategory> = _fareCategory.asStateFlow()

    fun setFareCategory(c: FareCategory) {
        _fareCategory.value = c
        s.putString(KEY_FARE, c.name)
    }

    // ---- favourite stops ----------------------------------------------------------------------------------
    private val _favStops = MutableStateFlow(readList(key(KEY_FAV_STOPS, _activeCity.value)))
    /** Favourite stop ids in the active city. */
    val favStops: StateFlow<List<String>> = _favStops.asStateFlow()

    fun toggleFavStop(stopId: String) {
        val now = _favStops.value.let { if (stopId in it) it - stopId else it + stopId }
        _favStops.value = now
        writeList(key(KEY_FAV_STOPS, _activeCity.value), now)
    }

    // ---- favourite routes ---------------------------------------------------------------------------------
    private val _favRoutes = MutableStateFlow(readList(key(KEY_FAV_ROUTES, _activeCity.value)))
    /** Favourite routes in the active city, as number and operator: see [FavouriteRoutes]. */
    val favRoutes: StateFlow<List<String>> = _favRoutes.asStateFlow()

    fun toggleFavRoute(route: RouteInfo) {
        val saved = FavouriteRoutes.key(route)
        val now = _favRoutes.value.let { if (saved in it) it - saved else it + saved }
        _favRoutes.value = now
        writeList(key(KEY_FAV_ROUTES, _activeCity.value), now)
    }

    /** Keeps favourites pointing at the right routes when a new timetable joins or splits them. */
    fun upgradeFavRoutes(city: City, routes: Collection<RouteInfo>) {
        if (city != _activeCity.value) return
        val upgraded = FavouriteRoutes.upgrade(_favRoutes.value, routes)
        if (upgraded == _favRoutes.value) return
        _favRoutes.value = upgraded
        writeList(key(KEY_FAV_ROUTES, city), upgraded)
    }

    private fun readList(k: String): List<String> =
        runCatching { Json.parseToJsonElement(s.getString(k, "[]")).jsonArray.strings() }.getOrDefault(emptyList())

    private fun writeList(k: String, items: List<String>) =
        s.putString(k, JsonArray(items.map { JsonPrimitive(it) }).toString())

    // ---- walking and cycling ------------------------------------------------------------------------------
    private val _walkWellLit = MutableStateFlow(s.getBoolean(KEY_WALK_WELL_LIT, false))
    /** Walking directions: prefer streets with lighting. */
    val walkWellLit: StateFlow<Boolean> = _walkWellLit.asStateFlow()

    fun setWalkWellLit(on: Boolean) {
        _walkWellLit.value = on
        s.putBoolean(KEY_WALK_WELL_LIT, on)
    }

    private val _walkAvoidSteps = MutableStateFlow(s.getBoolean(KEY_WALK_AVOID_STEPS, false))
    /** Walking directions: go around steps where possible. */
    val walkAvoidSteps: StateFlow<Boolean> = _walkAvoidSteps.asStateFlow()

    fun setWalkAvoidSteps(on: Boolean) {
        _walkAvoidSteps.value = on
        s.putBoolean(KEY_WALK_AVOID_STEPS, on)
    }

    /** "Cycle there": the city's hire bikes rather than your own. */
    var cycleHireBike: Boolean
        get() = s.getBoolean(KEY_CYCLE_HIRE, false)
        set(v) = s.putBoolean(KEY_CYCLE_HIRE, v)

    // ---- saved places -------------------------------------------------------------------------------------
    private val _places = MutableStateFlow(readPlaces(_activeCity.value))
    val places: StateFlow<List<SavedPlace>> = _places.asStateFlow()

    fun addPlace(place: SavedPlace) {
        val now = _places.value.filterNot { it.id == place.id } + place
        _places.value = now
        writePlaces(now)
    }

    fun removePlace(id: String) {
        val now = _places.value.filterNot { it.id == id }
        _places.value = now
        writePlaces(now)
    }

    private fun readPlaces(city: City): List<SavedPlace> = runCatching {
        SavedPlace.listFromJson(Json.parseToJsonElement(s.getString(key(KEY_PLACES, city), "[]")).jsonArray)
    }.getOrDefault(emptyList())

    private fun writePlaces(items: List<SavedPlace>) =
        s.putString(key(KEY_PLACES, _activeCity.value), SavedPlace.listToJson(items).toString())

    // ---- saved journeys -----------------------------------------------------------------------------------
    private val _journeys = MutableStateFlow(readJourneys(_activeCity.value))
    /** Planned journeys kept in the active city. */
    val journeys: StateFlow<List<SavedJourney>> = _journeys.asStateFlow()

    /** Adds [j], or replaces the saved journey with the same id. */
    fun saveJourney(j: SavedJourney) {
        val list = _journeys.value
        writeJourneys(if (list.any { it.id == j.id }) list.map { if (it.id == j.id) j else it } else list + j)
    }

    fun deleteJourney(id: String) = writeJourneys(_journeys.value.filterNot { it.id == id })

    private fun readJourneys(city: City) = SavedJourney.listFromJson(s.getStringOrNull(key(KEY_JOURNEYS, city)))

    private fun writeJourneys(list: List<SavedJourney>) {
        _journeys.value = list
        s.putString(key(KEY_JOURNEYS, _activeCity.value), SavedJourney.listToJson(list))
    }

    // ---- backup (see Backup) ------------------------------------------------------------------------------
    /** Home, destinations, journeys and favourites, for every city that has any. */
    fun savedItems(): SavedItems = SavedItems(
        City.entries.associate { c ->
            c.id to CityItems(
                readHome(c), readList(key(KEY_FAV_STOPS, c)), readList(key(KEY_FAV_ROUTES, c)), readPlaces(c), readJourneys(c),
            )
        }.filterValues { !it.isEmpty }
    )

    /** Replaces home, destinations, journeys and favourites in the cities [items] has. */
    fun putSavedItems(items: SavedItems) {
        items.cities.forEach { (id, saved) ->
            val c = City.byId(id) ?: return@forEach
            writeHome(c, saved.home)
            writeList(key(KEY_FAV_STOPS, c), saved.stops)
            writeList(key(KEY_FAV_ROUTES, c), saved.routes)
            s.putString(key(KEY_PLACES, c), SavedPlace.listToJson(saved.places).toString())
            s.putString(key(KEY_JOURNEYS, c), SavedJourney.listToJson(saved.journeys))
        }
        showSaved(_activeCity.value)
    }

    var backupOn: Boolean
        get() = s.getBoolean(KEY_BACKUP_ON, false)
        set(v) = s.putBoolean(KEY_BACKUP_ON, v)

    /** When this phone last saved a backup (epoch seconds), or 0. */
    var backupSavedAt: Long
        get() = s.getLong(KEY_BACKUP_SAVED_AT, 0L)
        set(v) = s.putLong(KEY_BACKUP_SAVED_AT, v)

    /** What this phone last saved, to tell whether anything has changed since. */
    var backupContent: String
        get() = s.getString(KEY_BACKUP_CONTENT, "")
        set(v) = s.putString(KEY_BACKUP_CONTENT, v)

    /** Tells this installation's backups from another phone's. Only ever stored in the user's own backup. */
    val backupDevice: String
        get() = s.getStringOrNull(KEY_BACKUP_DEVICE) ?: newId().also { s.putString(KEY_BACKUP_DEVICE, it) }

    // ---- map ----------------------------------------------------------------------------------------------
    /** The map also shows live Irish Rail trains. */
    var showTrains: Boolean
        get() = s.getBoolean(KEY_SHOW_TRAINS, false)
        set(v) = s.putBoolean(KEY_SHOW_TRAINS, v)

    /** The map also shows bike share docks. */
    var showBikes: Boolean
        get() = s.getBoolean(KEY_SHOW_BIKES, false)
        set(v) = s.putBoolean(KEY_SHOW_BIKES, v)

    companion object {
        const val CITY_AUTO = "auto"
        private const val KEY_CITY_PREF = "city_preference"
        private const val KEY_LAST_CITY = "last_city"
        private const val KEY_HOME_LAT = "home_lat"
        private const val KEY_HOME_LON = "home_lon"
        private const val KEY_HOME_LABEL = "home_label"
        private const val KEY_FARE = "fare_category"
        private const val KEY_FAV_STOPS = "fav_stops"
        private const val KEY_FAV_ROUTES = "fav_routes"
        private const val KEY_WALK_WELL_LIT = "walk_well_lit"
        private const val KEY_WALK_AVOID_STEPS = "walk_avoid_steps"
        private const val KEY_CYCLE_HIRE = "cycle_hire_bike"
        private const val KEY_PLACES = "saved_places"
        private const val KEY_JOURNEYS = "journeys"
        private const val KEY_BACKUP_ON = "backup_on"
        private const val KEY_BACKUP_SAVED_AT = "backup_saved_at"
        private const val KEY_BACKUP_CONTENT = "backup_content"
        private const val KEY_BACKUP_DEVICE = "backup_device"
        private const val KEY_SHOW_TRAINS = "show_trains"
        private const val KEY_SHOW_BIKES = "show_bikes"
    }
}
