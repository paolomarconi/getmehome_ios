package ie.getmehome.platform

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import ie.getmehome.data.BikeStation
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.Place
import ie.getmehome.data.RailTrain
import ie.getmehome.data.StopInfo
import ie.getmehome.data.VehicleInfo
import java.awt.Desktop
import java.net.URI
import kotlin.math.cos

actual val platformName: String = "desktop"

actual val deviceDetails: String get() = "Desktop test · ${System.getProperty("os.name")}"

/** No GPS on the desktop: plans start from the city centre instead (set in AppState). */
actual suspend fun currentLocation(): LatLon? = null

/** Apple Maps search only exists on the iPhone. */
actual suspend fun searchPlaces(query: String, near: LatLon): List<Place> = emptyList()

/** Addresses come from Apple on the iPhone. */
actual suspend fun describePlace(at: LatLon): String? = null

actual fun openUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
}

/** A stand-in for Apple Maps: lists the stops, trains and docks around the city centre so the rest of the app can be tried. */
@OptIn(ExperimentalFoundationApi::class)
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
    LaunchedEffect(centreKey) {
        val d = 0.01 // about 1 km: close enough in for stops to load
        onVisibleBoxChanged(MapBox(centre.lat - d, centre.lon - d * 1.6, centre.lat + d, centre.lon + d * 1.6))
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LazyColumn(Modifier.padding(top = 150.dp)) {
            item {
                Text(
                    "Desktop test: Apple Maps shows here on iPhone. ${vehicles.size} live vehicles in view. " +
                        "Hold here to press the city centre.",
                    Modifier.combinedClickable(onLongClick = { onLongPress(centre) }) {}.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(trains.take(5), key = { "train ${it.code}" }) { t ->
                Text("Train ${t.code}", Modifier.fillMaxWidth().clickable { onTrainClick(t) }.padding(16.dp, 8.dp))
            }
            items(docks.take(5), key = { "dock ${it.id}" }) { d ->
                Text("${d.name}: ${d.bikes} bikes", Modifier.fillMaxWidth().clickable { onDockClick(d) }.padding(16.dp, 8.dp))
            }
            items(stops.take(60), key = { it.gtfsId }) { s ->
                Column(Modifier.fillMaxWidth().clickable { onStopClick(s) }.padding(16.dp, 8.dp)) {
                    Text(s.name)
                    Text("Stop ${s.code}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Just the line: Apple Maps draws the streets behind it on iPhone. */
@Composable
actual fun RouteMap(line: List<LatLon>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        val shrink = cos(Math.toRadians(line.first().lat))
        val (west, east) = line.minOf { it.lon } * shrink to line.maxOf { it.lon } * shrink
        val (south, north) = line.minOf { it.lat } to line.maxOf { it.lat }
        val pad = 24.dp.toPx()
        val scale = minOf((size.width - 2 * pad) / (east - west).coerceAtLeast(1e-6), (size.height - 2 * pad) / (north - south).coerceAtLeast(1e-6))
        val points = line.map {
            Offset(
                (size.width / 2 + (it.lon * shrink - (west + east) / 2) * scale).toFloat(),
                (size.height / 2 - (it.lat - (south + north) / 2) * scale).toFloat(),
            )
        }
        drawPoints(points, PointMode.Polygon, color, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
    }
}
