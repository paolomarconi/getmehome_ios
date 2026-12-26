package ie.getmehome.platform

import ie.getmehome.data.LatLon
import ie.getmehome.data.Place
import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.CLPlacemark
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKLocalSearch
import platform.MapKit.MKLocalSearchRequest
import platform.MapKit.MKMapItem
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.darwin.NSObject

actual val platformName: String = "iPhone"

actual val deviceDetails: String
    get() = with(UIDevice.currentDevice) { "$model · $systemName $systemVersion" } +
        " · build ${NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") ?: "?"}"

/** One location request; it must stay referenced (see [running]) while it runs, as its manager only holds it weakly. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class OneShotLocation(private val done: (LatLon?) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
    val manager = CLLocationManager()
    private var finished = false

    fun start() {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusNotDetermined -> manager.requestWhenInUseAuthorization() // answer arrives below
            kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
            else -> finish(null) // refused or restricted
        }
    }

    private fun finish(value: LatLon?) {
        if (finished) return
        finished = true
        manager.delegate = null
        done(value)
    }

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusNotDetermined -> Unit
            kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
            else -> finish(null)
        }
    }

    @ObjCSignatureOverride
    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val loc = didUpdateLocations.lastOrNull() as? CLLocation ?: return
        loc.coordinate.useContents { finish(LatLon(latitude, longitude)) }
    }

    @ObjCSignatureOverride
    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
        finish(null)
    }
}

/** Requests in progress. Two screens can each be waiting for one. */
private val running = mutableSetOf<OneShotLocation>()

actual suspend fun currentLocation(): LatLon? = withTimeoutOrNull(15_000) {
    suspendCancellableCoroutine { cont ->
        var request: OneShotLocation? = null
        request = OneShotLocation { value ->
            request?.let { running -= it }
            if (cont.isActive) cont.resume(value)
        }
        running += request
        cont.invokeOnCancellation { running -= request }
        request.start()
    }
}

@OptIn(ExperimentalForeignApi::class)
actual suspend fun searchPlaces(query: String, near: LatLon): List<Place> = suspendCancellableCoroutine { cont ->
    val request = MKLocalSearchRequest()
    request.naturalLanguageQuery = query
    request.region = MKCoordinateRegionMakeWithDistance(CLLocationCoordinate2DMake(near.lat, near.lon), 40_000.0, 40_000.0)
    MKLocalSearch(request = request).startWithCompletionHandler { response, _ ->
        val places = response?.mapItems?.mapNotNull { it as? MKMapItem }?.map { item ->
            val (lat, lon) = item.placemark.coordinate.useContents { latitude to longitude }
            val name = item.name.orEmpty()
            val address = item.placemark.title.orEmpty()
            val label = when {
                name.isBlank() -> address
                address.isBlank() || address.startsWith(name) -> address.ifBlank { name }
                else -> "$name, $address"
            }
            Place(label, lat, lon)
        }.orEmpty()
        if (cont.isActive) cont.resume(places)
    }
}

@OptIn(ExperimentalForeignApi::class)
actual suspend fun describePlace(at: LatLon): String? = withTimeoutOrNull(10_000) {
    suspendCancellableCoroutine { cont ->
        val geocoder = CLGeocoder()
        cont.invokeOnCancellation { geocoder.cancelGeocode() }
        geocoder.reverseGeocodeLocation(CLLocation(latitude = at.lat, longitude = at.lon)) { found, _ ->
            val p = found?.firstOrNull() as? CLPlacemark
            // The name is the house number and street, or a landmark such as "Trinity College".
            val address = listOfNotNull(p?.name, p?.locality, p?.postalCode).filter { it.isNotBlank() }.distinct().joinToString(", ")
            if (cont.isActive) cont.resume(address.ifEmpty { null })
        }
    }
}

actual fun reduceMotion(): Boolean = UIAccessibilityIsReduceMotionEnabled()

actual fun openUrl(url: String) {
    val u = NSURL.URLWithString(url) ?: return
    UIApplication.sharedApplication.openURL(u, options = emptyMap<Any?, Any>(), completionHandler = null)
}
