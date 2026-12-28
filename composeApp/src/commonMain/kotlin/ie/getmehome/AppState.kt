package ie.getmehome

import ie.getmehome.data.Backup
import ie.getmehome.data.City
import ie.getmehome.data.Prefs
import ie.getmehome.data.Stadia
import ie.getmehome.data.TransitRepository
import ie.getmehome.platform.backupStore
import ie.getmehome.platform.currentLocation
import ie.getmehome.platform.platformName

/** The app's long-lived objects (one of each), like DubTrackApp on Android. */
object AppState {
    val prefs = Prefs()
    val repo = TransitRepository()
    /** Cycling routes and walks with preferences. */
    val stadia = Stadia()

    /** Keeps a copy of journeys and favourites in the user's iCloud, if they turn it on. */
    val backup = Backup(prefs, backupStore(), platformName)

    init {
        repo.onRoutesLoaded = prefs::upgradeFavRoutes
        repo.setCity(prefs.activeCity.value)
        backup.watch()
    }

    fun setCity(city: City) {
        prefs.setActiveCity(city)
        repo.setCity(city)
    }

    /** "Nearest city" picks the city closest to the phone each time the app opens. */
    suspend fun chooseCityAtLaunch() {
        if (prefs.cityPreference.value != Prefs.CITY_AUTO) {
            City.byId(prefs.cityPreference.value)?.let { setCity(it) }
            return
        }
        val here = currentLocation() ?: return
        setCity(City.nearest(here.lat, here.lon))
    }
}
