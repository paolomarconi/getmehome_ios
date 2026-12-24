package ie.getmehome.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import ie.getmehome.data.LatLon
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKPolyline
import platform.MapKit.MKPolylineRenderer
import platform.MapKit.addOverlay
import platform.MapKit.overlays
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.darwin.NSObject

/** Draws the line: a map asks its delegate how each overlay looks. */
private class LineDrawer : NSObject(), MKMapViewDelegateProtocol {
    override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer =
        MKPolylineRenderer(overlay = rendererForOverlay).apply {
            strokeColor = UIColor(red = 0.0, green = 0.475, blue = 0.420, alpha = 1.0) // #00796B, the theme's teal
            lineWidth = 5.0
        }
}

/** A map that fits its line each time its size changes, since it is created before its size is known. */
@OptIn(ExperimentalForeignApi::class)
private class LineMap(points: List<LatLon>) : MKMapView(frame = CGRectMake(0.0, 0.0, 320.0, 180.0)) {
    private val drawer = LineDrawer() // kept here because the map only holds its delegate weakly
    private val line = memScoped {
        val coords = allocArray<CLLocationCoordinate2D>(points.size)
        points.forEachIndexed { i, p -> coords[i].latitude = p.lat; coords[i].longitude = p.lon }
        MKPolyline.polylineWithCoordinates(coords, points.size.toULong())
    }
    private var fitted = 0.0 to 0.0
    private var ready = false // still false if UIKit lays the map out before this class has finished being created

    init {
        delegate = drawer
        setUserInteractionEnabled(false)
        addOverlay(line)
        listOf("Start" to points.first(), "End" to points.last()).forEach { (name, p) ->
            addAnnotation(MKPointAnnotation().apply {
                setCoordinate(CLLocationCoordinate2DMake(p.lat, p.lon))
                setTitle(name)
            })
        }
        ready = true
        setNeedsLayout()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        if (!ready) return
        val size = bounds.useContents { size.width to size.height }
        if (size == fitted || size.first < 100 || size.second < 100) return
        fitted = size
        // More room at the top, where the pins stand above their points.
        setVisibleMapRect(line.boundingMapRect, edgePadding = UIEdgeInsetsMake(44.0, 28.0, 24.0, 28.0), animated = false)
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun RouteMap(line: List<LatLon>, modifier: Modifier) {
    key(line) { // a new route gets a new map
        UIKitView(
            factory = { LineMap(line) },
            modifier = modifier.semantics { contentDescription = "Map of the cycling route" },
            properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
        )
    }
}
