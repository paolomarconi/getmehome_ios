package ie.getmehome.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ie.getmehome.data.BikeStation
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.Place
import ie.getmehome.data.RailTrain
import ie.getmehome.data.StopInfo
import ie.getmehome.data.VehicleInfo

/** What each platform provides itself: iPhone (Core Location, MapKit, Safari) or the desktop test window. */

/** "iPhone" or "desktop", for wording. */
expect val platformName: String

/** Device and system version, for feedback emails, e.g. "iPhone · iOS 26.1 · build 1004". */
expect val deviceDetails: String

/** The phone's position, asking for permission the first time; null if refused or not found within ~15 s. */
expect suspend fun currentLocation(): LatLon?

/** Addresses, landmarks and shops matching [query], near [near] (Apple Maps search on iPhone). */
expect suspend fun searchPlaces(query: String, near: LatLon): List<Place>

/** The street address at a point, e.g. "12 Pearse Street, Dublin", or null if none could be found. */
expect suspend fun describePlace(at: LatLon): String?

/** Opens a web page in the browser. */
expect fun openUrl(url: String)

/** A pin to show on the map, besides stops and vehicles (e.g. the destination). */
data class MapPin(val lat: Double, val lon: Double, val title: String)

/**
 * The map: Apple Maps on iPhone. Shows [stops], Irish Rail [trains] and bike share [docks] (tap one to choose it),
 * live [vehicles], and the user's position. Holding a finger on the map reports the spot to [onLongPress].
 * [onVisibleBoxChanged] reports the visible area after the user moves the map, so the stops in view can load.
 * When [centreKey] changes the map moves to [centre]. It opens on [startBox] if there is one, otherwise on [centre].
 */
@Composable
expect fun TransitMap(
    modifier: Modifier,
    centre: LatLon,
    centreKey: Int,
    stops: List<StopInfo>,
    vehicles: List<VehicleInfo>,
    vehicleLabel: String,
    pins: List<MapPin>,
    onStopClick: (StopInfo) -> Unit,
    onVisibleBoxChanged: (MapBox) -> Unit,
    trains: List<RailTrain> = emptyList(),
    docks: List<BikeStation> = emptyList(),
    onTrainClick: (RailTrain) -> Unit = {},
    onDockClick: (BikeStation) -> Unit = {},
    onLongPress: (LatLon) -> Unit = {},
    startBox: MapBox? = null,
)

/** A still picture of a route on the map, fitted to its line. It ignores touches, so the page scrolls past it. */
@Composable
expect fun RouteMap(line: List<LatLon>, modifier: Modifier)
