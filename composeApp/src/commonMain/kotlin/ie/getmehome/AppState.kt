package ie.getmehome

import ie.getmehome.data.City
import ie.getmehome.data.Prefs
import ie.getmehome.data.Stadia
import ie.getmehome.data.TipJar
import ie.getmehome.data.TransitRepository
import ie.getmehome.data.TripSharing
import ie.getmehome.platform.currentLocation

/** The app's long-lived objects (one of each), like DubTrackApp on Android. */
object AppState {
    val prefs = Prefs()
    val repo = TransitRepository()
    /** Cycling routes and walks with preferences. */
    val stadia = Stadia()
    /** "Share my trip": lets someone follow this phone for 30 or 60 minutes. */
    val tripSharing = TripSharing()
    val tipJar = TipJar()

    init {
        repo.onRoutesLoaded = prefs::upgradeFavRoutes
        repo.setCity(prefs.activeCity.value)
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
