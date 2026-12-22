package ie.getmehome.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.StopInfo
import ie.getmehome.data.VehicleInfo
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKUserLocation
import platform.UIKit.UIColor
import platform.darwin.NSObject

/** A bus or tram stop on the map; tapping it opens the stop. */
private class StopPin(val stop: StopInfo) : MKPointAnnotation()

/** A live vehicle. */
private class VehiclePin(val vehicleId: String, val text: String) : MKPointAnnotation()

/** A destination or other marked place. */
private class PlacePin : MKPointAnnotation()

/** Keeps what the map shows in step with Compose, and passes taps and moves back. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class MapController : NSObject(), MKMapViewDelegateProtocol {
    var onStopClick: (StopInfo) -> Unit = {}
    var onVisibleBoxChanged: (MapBox) -> Unit = {}
    var vehicleLabel: String = ""
    private val stopPins = mutableMapOf<String, StopPin>()
    private val vehiclePins = mutableMapOf<String, VehiclePin>()
    private val placePins = mutableListOf<PlacePin>()
    var lastCentreKey = Int.MIN_VALUE

    fun moveTo(map: MKMapView, centre: LatLon, animated: Boolean) {
        val region = MKCoordinateRegionMakeWithDistance(CLLocationCoordinate2DMake(centre.lat, centre.lon), 1_500.0, 1_500.0)
        map.setRegion(region, animated)
    }

    fun showStops(map: MKMapView, stops: List<StopInfo>) {
        val wanted = stops.associateBy { it.gtfsId }
        val gone = stopPins.keys - wanted.keys
        gone.forEach { id -> stopPins.remove(id)?.let { map.removeAnnotation(it) } }
        wanted.values.filter { it.gtfsId !in stopPins }.forEach { s ->
            val pin = StopPin(s)
            pin.setCoordinate(CLLocationCoordinate2DMake(s.lat, s.lon))
            pin.setTitle(s.name)
            pin.setSubtitle(if (s.code.isNotBlank()) "Stop ${s.code}" else null)
            stopPins[s.gtfsId] = pin
            map.addAnnotation(pin)
        }
    }

    fun showVehicles(map: MKMapView, vehicles: List<VehicleInfo>) {
        val wanted = vehicles.associateBy { it.id }
        (vehiclePins.keys - wanted.keys).forEach { id -> vehiclePins.remove(id)?.let { map.removeAnnotation(it) } }
        wanted.values.forEach { v ->
            val pin = vehiclePins.getOrPut(v.id) {
                VehiclePin(v.id, vehicleLabel.ifBlank { v.label }).also { p ->
                    p.setCoordinate(CLLocationCoordinate2DMake(v.lat, v.lon))
                    map.addAnnotation(p)
                }
            }
            pin.setCoordinate(CLLocationCoordinate2DMake(v.lat, v.lon)) // moves the existing marker
        }
    }

    fun showPins(map: MKMapView, pins: List<MapPin>) {
        placePins.forEach { map.removeAnnotation(it) }
        placePins.clear()
        pins.forEach { p ->
            val pin = PlacePin()
            pin.setCoordinate(CLLocationCoordinate2DMake(p.lat, p.lon))
            pin.setTitle(p.title)
            placePins += pin
            map.addAnnotation(pin)
        }
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, regionDidChangeAnimated: Boolean) {
        mapView.region.useContents {
            val halfLat = span.latitudeDelta / 2
            val halfLon = span.longitudeDelta / 2
            onVisibleBoxChanged(
                MapBox(
                    south = center.latitude - halfLat,
                    west = center.longitude - halfLon,
                    north = center.latitude + halfLat,
                    east = center.longitude + halfLon,
                )
            )
        }
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
        val pin = didSelectAnnotationView.annotation as? StopPin ?: return
        mapView.deselectAnnotation(pin, animated = false)
        onStopClick(pin.stop)
    }

    override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
        if (viewForAnnotation is MKUserLocation) return null // the standard blue dot
        val reuse = when (viewForAnnotation) {
            is StopPin -> "stop"
            is VehiclePin -> "vehicle"
            else -> "place"
        }
        val view = (mapView.dequeueReusableAnnotationViewWithIdentifier(reuse) as? MKMarkerAnnotationView)
            ?: MKMarkerAnnotationView(annotation = viewForAnnotation, reuseIdentifier = reuse)
        view.annotation = viewForAnnotation
        when (viewForAnnotation) {
            is StopPin -> {
                view.markerTintColor = UIColor(red = 0.0, green = 0.475, blue = 0.420, alpha = 1.0) // #00796B, the theme's teal
                view.glyphText = null
                view.displayPriority = 500f
                view.canShowCallout = false
            }
            is VehiclePin -> {
                view.markerTintColor = UIColor(red = 1.0, green = 0.702, blue = 0.0, alpha = 1.0) // #FFB300
                view.glyphText = viewForAnnotation.text.take(4)
                view.displayPriority = 1000f
                view.canShowCallout = false
            }
            else -> {
                view.markerTintColor = UIColor.redColor
                view.glyphText = null
                view.displayPriority = 1000f
                view.canShowCallout = true
            }
        }
        return view
    }
}

/** Shows the blue dot only once the user has allowed location (asking is done by currentLocation()). */
private fun locationAllowed(): Boolean = CLLocationManager().authorizationStatus.let {
    it == kCLAuthorizationStatusAuthorizedWhenInUse || it == kCLAuthorizationStatusAuthorizedAlways
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun TransitMap(
    modifier: Modifier,
    centre: LatLon,
    centreKey: Int,
    stops: List<StopInfo>,
    vehicles: List<VehicleInfo>,
    vehicleLabel: String,
    pins: List<MapPin>,
    onStopClick: (StopInfo) -> Unit,
    onVisibleBoxChanged: (MapBox) -> Unit,
) {
    val controller = remember { MapController() }
    val map = remember {
        MKMapView().apply {
            delegate = controller
            showsUserLocation = locationAllowed()
            showsCompass = true
            showsScale = true
        }
    }
    controller.onStopClick = onStopClick
    controller.onVisibleBoxChanged = onVisibleBoxChanged
    controller.vehicleLabel = vehicleLabel

    LaunchedEffect(centreKey) {
        controller.moveTo(map, centre, animated = controller.lastCentreKey != Int.MIN_VALUE)
        controller.lastCentreKey = centreKey
        map.showsUserLocation = locationAllowed()
    }
    LaunchedEffect(stops) { controller.showStops(map, stops) }
    LaunchedEffect(vehicles) { controller.showVehicles(map, vehicles) }
    LaunchedEffect(pins) { controller.showPins(map, pins) }
    DisposableEffect(Unit) { onDispose { map.delegate = null } }

    UIKitView(
        factory = { map },
        modifier = modifier,
        properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
    )
}
