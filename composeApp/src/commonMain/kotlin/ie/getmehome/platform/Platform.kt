package ie.getmehome.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import ie.getmehome.data.BikeStation
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.Place
import ie.getmehome.data.RailTrain
import ie.getmehome.data.StopInfo
import ie.getmehome.data.TipJar
import ie.getmehome.data.VehicleInfo
import ie.getmehome.ui.VehicleLook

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

/** Whether the phone is set to avoid animations (Settings > Accessibility > Motion). */
expect fun reduceMotion(): Boolean

/** Opens a web page in the browser. */
expect fun openUrl(url: String)

/** Offers [text] to the phone's own share sheet (Messages, WhatsApp, Mail...), with [subject] as its title. False if it couldn't be opened. */
expect fun shareText(text: String, subject: String): Boolean

/** Where the phone is. [ageSeconds]: how long ago it was there. */
data class Fix(val at: LatLon, val accuracyM: Int, val ageSeconds: Long)

/**
 * Reports the phone's position every few seconds until [stopFollowing], also with the screen off or in another app
 * (iOS shows its blue location sign meanwhile). Call it with the app on screen and location already allowed.
 * [onRefused]: location was switched off for the app.
 */
expect fun followLocation(onFix: (Fix) -> Unit, onRefused: () -> Unit)
expect fun stopFollowing()

/** The phone's own cryptography, for TripCrypto. */
expect fun randomBytes(count: Int): ByteArray
/** AES-256-CBC with PKCS#7 padding. */
expect fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, message: ByteArray): ByteArray
expect fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray

/** A pin to show on the map, besides stops and vehicles (e.g. the destination). */
data class MapPin(val lat: Double, val lon: Double, val title: String)

/** A line to draw on the map, under everything else. */
data class MapLine(val points: List<LatLon>, val color: Color)

/** Asks the map to show all of [box]. Each new one moves the map once, even to the same place. */
class MapFit(val box: MapBox)

/**
 * The map: Apple Maps on iPhone. Shows [stops], Irish Rail [trains] and bike share [docks] (tap one to choose it),
 * live [vehicles] drawn as [vehicleLook] says, a route's [lines], and the user's position. Holding a finger on the map reports the spot to [onLongPress].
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
    vehicleLook: VehicleLook?,
    pins: List<MapPin>,
    onStopClick: (StopInfo) -> Unit,
    onVisibleBoxChanged: (MapBox) -> Unit,
    trains: List<RailTrain> = emptyList(),
    docks: List<BikeStation> = emptyList(),
    onTrainClick: (RailTrain) -> Unit = {},
    onDockClick: (BikeStation) -> Unit = {},
    onLongPress: (LatLon) -> Unit = {},
    startBox: MapBox? = null,
    onVehicleClick: (VehicleInfo) -> Unit = {},
    lines: List<MapLine> = emptyList(),
    fit: MapFit? = null,
)

/** A still picture of a route on the map, fitted to its line. It ignores touches, so the page scrolls past it. */
@Composable
expect fun RouteMap(line: List<LatLon>, modifier: Modifier)

/** The shop that sells the tips (the App Store on iPhone). It reports back to the [TipJar] it was made with. */
expect class TipStore(jar: TipJar) {
    /** Looks up the products' names and prices. */
    fun load(productIds: List<String>)

    /** Opens the payment sheet for a product that [load] found. */
    fun buy(productId: String)
}
