package ie.getmehome.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import ie.getmehome.data.BikeStation
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.RailTrain
import ie.getmehome.data.StopInfo
import ie.getmehome.data.VehicleInfo
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSString
import platform.Foundation.create
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCoordinateRegionMake
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKCoordinateSpanMake
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKUserLocation
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes
import platform.darwin.NSObject

/** A bus or tram stop on the map; tapping it opens the stop. */
private class StopPin(val stop: StopInfo) : MKPointAnnotation()

/** A live vehicle. */
private class VehiclePin(val vehicleId: String, val text: String) : MKPointAnnotation()

/** An Irish Rail train. */
private class TrainPin(var train: RailTrain) : MKPointAnnotation()

/** A bike share dock. */
private class DockPin(var dock: BikeStation) : MKPointAnnotation()

/** A destination or other marked place. */
private class PlacePin : MKPointAnnotation()

private const val BADGE = 30.0  // the tap area of a train or dock; what is drawn in it is smaller

private fun rgb(hex: Int) = UIColor(
    red = (hex shr 16 and 0xFF) / 255.0, green = (hex shr 8 and 0xFF) / 255.0, blue = (hex and 0xFF) / 255.0, alpha = 1.0,
)

/**
 * The small pictures for trains and docks, drawn as the Android app does: a coloured dot with a white edge, with
 * text inside it (bikes at a dock) or beside it (a train's code).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private object Badges {
    private val made = mutableMapOf<String, UIImage>()

    fun dock(d: BikeStation): UIImage {
        val color = if (!d.open || d.bikes == 0) 0x757575 else if (d.bikes < 3) 0xB56A00 else 0x1E8E3E
        return dot(color, radius = 11.0, inside = if (d.open) "${d.bikes}" else "–")
    }

    fun train(t: RailTrain, withCode: Boolean): UIImage =
        dot(if (!t.running) 0x9E9E9E else if (t.isDart) 0x2E9E3E else 0x00665E, radius = 7.0, beside = if (withCode) t.code else "")

    private fun dot(color: Int, radius: Double, inside: String = "", beside: String = ""): UIImage =
        made.getOrPut("$color $radius $inside $beside") {
            val besideAt = BADGE / 2 + radius + 3
            val width = if (beside.isEmpty()) BADGE else besideAt + size(beside).first + 2
            UIGraphicsImageRenderer(size = CGSizeMake(width, BADGE)).imageWithActions { _ ->
                val circle = UIBezierPath.bezierPathWithOvalInRect(
                    CGRectMake(BADGE / 2 - radius, BADGE / 2 - radius, radius * 2, radius * 2))
                rgb(color).setFill()
                circle.fill()
                UIColor.whiteColor.setStroke()
                circle.lineWidth = 1.5
                circle.stroke()
                if (inside.isNotEmpty()) {
                    val (w, h) = size(inside)
                    draw(inside, (BADGE - w) / 2, (BADGE - h) / 2, UIColor.whiteColor)
                }
                if (beside.isNotEmpty()) {
                    val y = (BADGE - size(beside).second) / 2
                    for (dx in listOf(-1.0, 1.0)) for (dy in listOf(-1.0, 1.0)) draw(beside, besideAt + dx, y + dy, UIColor.whiteColor)
                    draw(beside, besideAt, y, rgb(0x1B1B1B))
                }
            }
        }

    private fun style(color: UIColor): Map<Any?, *> =
        mapOf(NSFontAttributeName to UIFont.boldSystemFontOfSize(11.0), NSForegroundColorAttributeName to color)

    private fun size(text: String): Pair<Double, Double> =
        NSString.create(string = text).sizeWithAttributes(style(UIColor.whiteColor)).useContents { width to height }

    private fun draw(text: String, x: Double, y: Double, color: UIColor) =
        NSString.create(string = text).drawAtPoint(CGPointMake(x, y), withAttributes = style(color))
}

/** Zoomed in at least this far (degrees of latitude on screen), trains show their codes. */
private const val TRAIN_CODES_MAX_SPAN = 0.165

/** Keeps what the map shows in step with Compose, and passes taps and moves back. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class MapController : NSObject(), MKMapViewDelegateProtocol {
    var onStopClick: (StopInfo) -> Unit = {}
    var onVisibleBoxChanged: (MapBox) -> Unit = {}
    var onTrainClick: (RailTrain) -> Unit = {}
    var onDockClick: (BikeStation) -> Unit = {}
    var onLongPress: (LatLon) -> Unit = {}
    var vehicleLabel: String = ""
    private val stopPins = mutableMapOf<String, StopPin>()
    private val vehiclePins = mutableMapOf<String, VehiclePin>()
    private val trainPins = mutableMapOf<String, TrainPin>()
    private val dockPins = mutableMapOf<String, DockPin>()
    private var trainCodes = false
    private val placePins = mutableListOf<PlacePin>()
    var lastCentreKey = Int.MIN_VALUE

    fun moveTo(map: MKMapView, centre: LatLon, animated: Boolean) {
        val region = MKCoordinateRegionMakeWithDistance(CLLocationCoordinate2DMake(centre.lat, centre.lon), 1_500.0, 1_500.0)
        map.setRegion(region, animated)
    }

    /** Opens the map on an area it showed before. */
    fun open(map: MKMapView, box: MapBox) {
        val middle = CLLocationCoordinate2DMake((box.south + box.north) / 2, (box.west + box.east) / 2)
        map.setRegion(MKCoordinateRegionMake(middle, MKCoordinateSpanMake(box.latSpan, box.east - box.west)), animated = false)
    }

    @ObjCAction
    fun longPressed(press: UILongPressGestureRecognizer) {
        if (press.state != UIGestureRecognizerStateBegan) return
        val map = press.view as? MKMapView ?: return
        map.convertPoint(press.locationInView(map), toCoordinateFromView = map).useContents { onLongPress(LatLon(latitude, longitude)) }
    }

    fun showTrains(map: MKMapView, trains: List<RailTrain>) {
        val wanted = trains.associateBy { it.code }
        (trainPins.keys - wanted.keys).forEach { code -> trainPins.remove(code)?.let { map.removeAnnotation(it) } }
        wanted.values.forEach { t ->
            val at = CLLocationCoordinate2DMake(t.lat, t.lon)
            val old = trainPins[t.code]
            if (old != null) {
                old.train = t
                old.setCoordinate(at)
                map.viewForAnnotation(old)?.let { drawTrain(it, t) }
            } else {
                val pin = TrainPin(t)
                pin.setCoordinate(at)
                pin.setTitle("Train ${t.code}, ${t.route}") // read out by VoiceOver
                trainPins[t.code] = pin
                map.addAnnotation(pin)
            }
        }
    }

    /** The picture is wider on the right when it has a code, so it is shifted to keep the dot on the spot. */
    private fun drawTrain(view: MKAnnotationView, train: RailTrain) {
        val image = Badges.train(train, trainCodes)
        view.image = image
        view.centerOffset = CGPointMake((image.size.useContents { width } - BADGE) / 2, 0.0)
    }

    fun showDocks(map: MKMapView, docks: List<BikeStation>) {
        val wanted = docks.associateBy { it.id }
        (dockPins.keys - wanted.keys).forEach { id -> dockPins.remove(id)?.let { map.removeAnnotation(it) } }
        wanted.values.forEach { d ->
            val old = dockPins[d.id]
            if (old != null) {
                old.dock = d
                old.setTitle(dockTitle(d))
                map.viewForAnnotation(old)?.image = Badges.dock(d)
            } else {
                val pin = DockPin(d)
                pin.setCoordinate(CLLocationCoordinate2DMake(d.lat, d.lon))
                pin.setTitle(dockTitle(d))
                dockPins[d.id] = pin
                map.addAnnotation(pin)
            }
        }
    }

    private fun dockTitle(d: BikeStation) = "${d.name}, ${if (d.open) "${d.bikes} bikes" else "closed"}"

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
        val middle = mapView.bounds.useContents { CGPointMake(size.width / 2, size.height / 2) }
        val centre = mapView.convertPoint(middle, toCoordinateFromView = mapView).useContents { LatLon(latitude, longitude) }
        mapView.region.useContents {
            val codes = span.latitudeDelta <= TRAIN_CODES_MAX_SPAN
            if (codes != trainCodes) {
                trainCodes = codes
                trainPins.values.forEach { pin -> mapView.viewForAnnotation(pin)?.let { drawTrain(it, pin.train) } }
            }
            val halfLat = span.latitudeDelta / 2
            val halfLon = span.longitudeDelta / 2
            onVisibleBoxChanged(
                MapBox(
                    south = center.latitude - halfLat,
                    west = center.longitude - halfLon,
                    north = center.latitude + halfLat,
                    east = center.longitude + halfLon,
                    centre = centre,
                )
            )
        }
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
        val pin = didSelectAnnotationView.annotation
        if (pin !is StopPin && pin !is TrainPin && pin !is DockPin) return
        mapView.deselectAnnotation(pin, animated = false) // so it can be tapped again
        when (pin) {
            is StopPin -> onStopClick(pin.stop)
            is TrainPin -> onTrainClick(pin.train)
            is DockPin -> onDockClick(pin.dock)
        }
    }

    override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
        if (viewForAnnotation is MKUserLocation) return null // the standard blue dot
        if (viewForAnnotation is TrainPin || viewForAnnotation is DockPin) {
            val view = mapView.dequeueReusableAnnotationViewWithIdentifier("badge")
                ?: MKAnnotationView(annotation = viewForAnnotation, reuseIdentifier = "badge")
            view.annotation = viewForAnnotation
            view.canShowCallout = false
            if (viewForAnnotation is TrainPin) drawTrain(view, viewForAnnotation.train)
            if (viewForAnnotation is DockPin) {
                view.image = Badges.dock(viewForAnnotation.dock)
                view.centerOffset = CGPointMake(0.0, 0.0)
            }
            return view
        }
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
    trains: List<RailTrain>,
    docks: List<BikeStation>,
    onTrainClick: (RailTrain) -> Unit,
    onDockClick: (BikeStation) -> Unit,
    onLongPress: (LatLon) -> Unit,
    startBox: MapBox?,
) {
    val controller = remember { MapController() }
    val map = remember {
        MKMapView().apply {
            delegate = controller
            showsUserLocation = locationAllowed()
            showsCompass = true
            showsScale = true
            addGestureRecognizer(UILongPressGestureRecognizer(target = controller, action = NSSelectorFromString("longPressed:")))
        }
    }
    controller.onStopClick = onStopClick
    controller.onVisibleBoxChanged = onVisibleBoxChanged
    controller.onTrainClick = onTrainClick
    controller.onDockClick = onDockClick
    controller.onLongPress = onLongPress
    controller.vehicleLabel = vehicleLabel

    LaunchedEffect(centreKey) {
        val opening = controller.lastCentreKey == Int.MIN_VALUE
        if (opening && startBox != null) controller.open(map, startBox) else controller.moveTo(map, centre, animated = !opening)
        controller.lastCentreKey = centreKey
        map.showsUserLocation = locationAllowed()
    }
    LaunchedEffect(stops) { controller.showStops(map, stops) }
    LaunchedEffect(vehicles) { controller.showVehicles(map, vehicles) }
    LaunchedEffect(trains) { controller.showTrains(map, trains) }
    LaunchedEffect(docks) { controller.showDocks(map, docks) }
    LaunchedEffect(pins) { controller.showPins(map, pins) }
    DisposableEffect(Unit) { onDispose { map.delegate = null } }

    UIKitView(
        factory = { map },
        modifier = modifier,
        properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
    )
}
