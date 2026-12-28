package ie.getmehome

import com.russhwolf.settings.MapSettings
import ie.getmehome.data.Backup
import ie.getmehome.data.BackupFile
import ie.getmehome.data.BackupProblem
import ie.getmehome.data.BackupStore
import ie.getmehome.data.City
import ie.getmehome.data.CityItems
import ie.getmehome.data.HomePlace
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.Prefs
import ie.getmehome.data.SavedItems
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.SavedPlace
import ie.getmehome.data.TimeMode
import ie.getmehome.data.TransitMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupTest {
    private val work = SavedPlace("w", "Work", 53.34, -6.25, "Dublin 2")
    private val gran = SavedPlace("g", "Gran's \"house\"", 51.9, -8.47, "")
    private val commute = SavedJourney(
        "j", "To work", JourneyPoint.HOME, JourneyPoint(JourneyPoint.Kind.PLACE, "Work, Dublin 2", 53.34, -6.25),
        TimeMode.ARRIVE, 1_798_000_000, setOf(TransitMode.LUAS),
    )
    private val dublin = CityItems(HomePlace(53.3, -6.2, "Home"), listOf("8220DB000418"), listOf("120\tGo-Ahead Ireland"), listOf(work), listOf(commute))
    private val saved = SavedItems(mapOf("dublin" to dublin, "cork" to CityItems(places = listOf(gran))))

    /** iCloud, in memory. */
    private class FakeStore(var text: String? = null) : BackupStore {
        var broken = false
        override suspend fun read(): String? { check(); return text }
        override suspend fun write(text: String) { check(); this.text = text }
        override suspend fun delete() { check(); text = null }
        private fun check() { if (broken) throw BackupProblem("No connection") }
    }

    // Unconfined, so each step has finished when the call returns.
    private fun backup(prefs: Prefs, store: FakeStore) =
        Backup(prefs, store, "iPhone", CoroutineScope(Dispatchers.Unconfined)) { 1_798_000_000 }

    @Test fun aBackupReadsBackTheSame() {
        val file = BackupFile(1_798_000_000, "phone-1", "iPhone", saved)
        assertEquals(file, BackupFile.parse(file.toText()))
    }

    /** The Android app's tests read this same text. */
    @Test fun readsTheSharedFormat() = assertEquals(SavedItems(mapOf("dublin" to dublin)), BackupFile.parse(SHARED)!!.items)

    @Test fun damagedAndNewerBackups() {
        assertNull(BackupFile.parse("not a backup"))
        assertNull(BackupFile.parse("{}"))
        assertFailsWith<BackupProblem> { BackupFile.parse("""{"version":2,"cities":{}}""") }
    }

    @Test fun restoringKeepsWhatIsOnlyOnThePhone() {
        val phone = SavedItems(mapOf(
            "dublin" to CityItems(HomePlace(1.0, 1.0, "Wrong"), listOf("new", "8220DB000418"), places = listOf(work.copy(name = "Office"), gran)),
            "london" to CityItems(stops = listOf("940G")),
        ))
        val merged = phone.restoring(saved)
        assertEquals(dublin.copy(stops = listOf("8220DB000418", "new"), places = listOf(work, gran)), merged.cities["dublin"])
        assertEquals(listOf("940G"), merged.cities["london"]!!.stops)
        assertEquals(listOf(gran), merged.cities["cork"]!!.places)
    }

    @Test fun aNewPhoneGetsTheBackupBack() {
        val store = FakeStore()
        backup(Prefs(MapSettings()).apply { putSavedItems(saved) }, store).apply {
            turnOn()
            assertTrue(state.value.on)
        }
        val before = store.text

        val settings = MapSettings()
        val phone = Prefs(settings)
        val backup = backup(phone, store)
        backup.turnOn()
        assertNotNull(backup.state.value.found)
        assertFalse(backup.state.value.on)
        assertEquals(before, store.text)

        backup.restoreFound()
        assertTrue(backup.state.value.on)
        assertEquals(listOf(commute), phone.journeys.value)
        assertEquals(dublin.home, phone.home.value)
        phone.setActiveCity(City.CORK)
        assertEquals(listOf(gran), phone.places.value)
        assertEquals(saved, Prefs(settings).savedItems())
        assertEquals(phone.backupDevice, BackupFile.parse(store.text!!)!!.device)
    }

    @Test fun anotherPhonesBackupIsNeverOverwrittenUnasked() {
        val store = FakeStore(BackupFile(1, "another", "iPhone", saved).toText())
        val before = store.text
        val phone = Prefs(MapSettings()).apply { toggleFavStop("S1") }
        val backup = backup(phone, store)
        backup.turnOn()
        backup.leaveFound()
        assertFalse(backup.state.value.on)
        assertEquals(before, store.text)

        backup.turnOn()
        backup.replaceFound()
        assertEquals(listOf("S1"), BackupFile.parse(store.text!!)!!.items.cities["dublin"]!!.stops)

        backup.turnOff(deleteBackup = true)
        assertNull(store.text)
        assertFalse(backup.state.value.on)
    }

    @Test fun aFailedBackupSaysSo() {
        val store = FakeStore().apply { broken = true }
        val backup = backup(Prefs(MapSettings()).apply { putSavedItems(saved) }, store)
        backup.turnOn()
        assertFalse(backup.state.value.on)
        assertTrue(backup.state.value.isError)
        assertEquals("No connection", backup.state.value.message)
    }

    private companion object {
        const val SHARED = """{"version":1,"savedAt":1798000000,"device":"phone-1","deviceName":"Google Pixel 8","cities":{"dublin":{""" +
            """"home":{"lat":53.3,"lon":-6.2,"label":"Home"},"stops":["8220DB000418"],"routes":["120\tGo-Ahead Ireland"],""" +
            """"places":[{"id":"w","name":"Work","lat":53.34,"lon":-6.25,"address":"Dublin 2"}],""" +
            """"journeys":[{"id":"j","name":"To work","from":{"kind":"HOME","label":"","lat":0,"lon":0},""" +
            """"to":{"kind":"PLACE","label":"Work, Dublin 2","lat":53.34,"lon":-6.25},"timeMode":"ARRIVE","time":1798000000,"modes":["LUAS"]}]}}}"""
    }
}
