package ie.getmehome.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put

/** What one city has saved. */
data class CityItems(
    val home: HomePlace? = null,
    val stops: List<String> = emptyList(),
    val routes: List<String> = emptyList(),
    val places: List<SavedPlace> = emptyList(),
    val journeys: List<SavedJourney> = emptyList(),
) {
    val isEmpty: Boolean get() = this == CityItems()
}

/** Everything a backup covers, by city id. */
data class SavedItems(val cities: Map<String, CityItems>) {
    val isEmpty: Boolean get() = cities.values.all { it.isEmpty }

    /**
     * These items with [backup] restored over them. Where both have the same thing (a city's home, or a destination
     * or journey with the same id) the backup's is used; anything only on this phone stays.
     */
    fun restoring(backup: SavedItems) = SavedItems(
        cities + backup.cities.mapValues { (id, b) ->
            val phone = cities[id] ?: CityItems()
            CityItems(
                home = b.home ?: phone.home,
                stops = (b.stops + phone.stops).distinct(),
                routes = (b.routes + phone.routes).distinct(),
                places = (b.places + phone.places).distinctBy { it.id },
                journeys = (b.journeys + phone.journeys).distinctBy { it.id },
            )
        }
    )

    /** "2 journeys, 3 destinations, 5 stops and routes" */
    fun summary(): String {
        fun count(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"
        val all = cities.values
        return listOfNotNull(
            count(all.sumOf { it.journeys.size }, "journey", "journeys"),
            count(all.sumOf { it.places.size }, "destination", "destinations"),
            count(all.sumOf { it.stops.size }, "stop", "stops"),
            count(all.sumOf { it.routes.size }, "route", "routes"),
            count(all.count { it.home != null }, "home", "homes"),
        ).joinToString(", ")
    }

    fun toJson(): JsonObject = buildJsonObject {
        cities.forEach { (id, c) ->
            put(id, buildJsonObject {
                c.home?.let { h -> put("home", buildJsonObject { put("lat", h.lat); put("lon", h.lon); put("label", h.label) }) }
                put("stops", JsonArray(c.stops.map { JsonPrimitive(it) }))
                put("routes", JsonArray(c.routes.map { JsonPrimitive(it) }))
                put("places", SavedPlace.listToJson(c.places))
                put("journeys", Json.parseToJsonElement(SavedJourney.listToJson(c.journeys)).jsonArray)
            })
        }
    }

    companion object {
        fun fromJson(o: JsonObject): SavedItems = SavedItems(
            o.keys.mapNotNull { id ->
                val c = o.obj(id) ?: return@mapNotNull null
                val home = c.obj("home")?.let { h ->
                    val lat = h.dblOrNull("lat"); val lon = h.dblOrNull("lon")
                    if (lat == null || lon == null) null else HomePlace(lat, lon, h.str("label", "Home"))
                }
                id to CityItems(
                    home, c.arr("stops").strings(), c.arr("routes").strings(),
                    SavedPlace.listFromJson(c.arr("places")),
                    SavedJourney.listFromJson(c.arr("journeys").toString()),
                )
            }.toMap()
        )
    }
}

/** A backup file. The Android app writes the same format. */
data class BackupFile(val savedAt: Long, val device: String, val deviceName: String, val items: SavedItems) {
    fun toText(): String = buildJsonObject {
        put("version", VERSION); put("savedAt", savedAt); put("device", device); put("deviceName", deviceName)
        put("cities", items.toJson())
    }.toString()

    companion object {
        /** Raise it only for a change that older versions of the app can't read. */
        const val VERSION = 1

        /** Null if [text] isn't a backup. Throws [BackupProblem] for one written by a newer app. */
        fun parse(text: String): BackupFile? {
            val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return null
            if (o.int("version") > VERSION) {
                throw BackupProblem("This backup was made by a newer version of Get Me Home!. Update the app, then try again.")
            }
            val cities = o.obj("cities") ?: return null
            return BackupFile(o.long("savedAt"), o.str("device"), o.str("deviceName"), SavedItems.fromJson(cities))
        }
    }
}

/** Something that stopped a backup, in words for the user. */
class BackupProblem(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Where the backup is kept: one text file in the user's own cloud storage. */
interface BackupStore {
    /** The backup's text, or null if there isn't one. */
    suspend fun read(): String?
    suspend fun write(text: String)
    suspend fun delete()
}

/**
 * Keeps a copy of home, destinations, journeys and favourites in the user's own cloud storage.
 *
 * Off until the user turns it on. While on, every change is copied a moment later. A backup that this phone didn't
 * write is never overwritten without asking, so a new phone can't wipe out the old one's copy.
 */
class Backup(
    private val prefs: Prefs,
    private val store: BackupStore,
    private val deviceName: String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val now: () -> Long = Time::nowEpoch,
) {
    data class State(
        val on: Boolean = false,
        val busy: Boolean = false,
        /** Epoch seconds of this phone's last backup, or 0. */
        val savedAt: Long = 0,
        /** A backup that's waiting for the user to choose: restore it, or replace it. */
        val found: BackupFile? = null,
        val message: String? = null,
        val isError: Boolean = false,
    )

    private val _state = MutableStateFlow(State(on = prefs.backupOn, savedAt = prefs.backupSavedAt))
    val state: StateFlow<State> = _state.asStateFlow()

    private val mutex = Mutex()

    /** Copies changes as they happen, and on opening the app anything that didn't get through before. */
    @OptIn(FlowPreview::class)
    fun watch(): Job = scope.launch {
        combine(prefs.home, prefs.favStops, prefs.favRoutes, prefs.places, prefs.journeys) { _ -> }
            .debounce(SETTLE_MS)
            .collect { saveChanges() }
    }

    /** Saves if something changed since the last backup. Never asks the user anything. */
    suspend fun saveChanges() {
        if (!prefs.backupOn || _state.value.found != null) return
        val items = prefs.savedItems()
        // An empty phone never replaces a backup by itself: that's far more likely a mistake than a wish.
        if (items.isEmpty || items.toJson().toString() == prefs.backupContent) return
        run { saveUnlessAnothers() }
    }

    fun turnOn() = start {
        val there = store.read()?.let(BackupFile::parse)
        val phone = prefs.savedItems()
        if (there == null || there.items.isEmpty || there.items == phone) switchOnAndSave()
        else _state.update { it.copy(found = there) }
    }

    /** For someone who came for their backup: like [turnOn], but if there's none it says so and stays off. */
    fun lookForBackup() = start {
        val there = store.read()?.let(BackupFile::parse)
        if (there == null || there.items.isEmpty) say("There's no backup in your iCloud.")
        else _state.update { it.copy(found = there) }
    }

    fun saveNow() = start { saveUnlessAnothers() }

    /** Restores the backup that was found, and keeps backing up from here on. */
    fun restoreFound() {
        val found = _state.value.found ?: return
        start {
            prefs.putSavedItems(prefs.savedItems().restoring(found.items))
            _state.update { it.copy(found = null) }
            switchOnAndSave()
            if (!_state.value.isError) say("Restored ${found.items.summary()}.")
        }
    }

    /** Replaces the backup that was found with what's on this phone. */
    fun replaceFound() = start {
        _state.update { it.copy(found = null) }
        switchOnAndSave()
    }

    /** Leaves the found backup alone. Backing up stops, because going on would overwrite it. */
    fun leaveFound() {
        switchOff()
        say("Backup is off on this phone. The copy that was found is still there.")
    }

    fun turnOff(deleteBackup: Boolean) {
        if (!deleteBackup) return switchOff()
        start {
            store.delete()
            switchOff()
            say("Backup deleted.")
        }
    }

    private fun switchOff() {
        prefs.backupOn = false
        prefs.backupContent = ""
        prefs.backupSavedAt = 0
        _state.value = State()
    }

    private suspend fun switchOnAndSave() {
        prefs.backupOn = true
        _state.update { it.copy(on = true) }
        save()
    }

    private suspend fun saveUnlessAnothers() {
        val there = store.read()?.let(BackupFile::parse)
        if (there != null && !there.items.isEmpty && there.device != prefs.backupDevice) {
            // Same things saved on both phones: nothing to choose between.
            if (there.items != prefs.savedItems()) { _state.update { it.copy(found = there) }; return }
        }
        save()
    }

    private suspend fun save() {
        val items = prefs.savedItems()
        val at = now()
        store.write(BackupFile(at, prefs.backupDevice, deviceName, items).toText())
        prefs.backupContent = items.toJson().toString()
        prefs.backupSavedAt = at
        _state.update { it.copy(savedAt = at) }
    }

    private fun say(text: String) = _state.update { it.copy(message = text, isError = false) }

    private fun start(work: suspend () -> Unit): Job = scope.launch { run(work) }

    private suspend fun run(work: suspend () -> Unit) = mutex.withLock {
        _state.update { it.copy(busy = true, message = null, isError = false) }
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupProblem) {
            fail(e.message)
        } catch (e: Exception) {
            fail("The backup didn't work. Try again later.")
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    private fun fail(text: String?) = _state.update { it.copy(message = text, isError = true) }

    private companion object {
        const val SETTLE_MS = 3_000L
    }
}
