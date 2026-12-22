package ie.getmehome.platform

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.Place
import ie.getmehome.data.StopInfo
import ie.getmehome.data.VehicleInfo
import java.awt.Desktop
import java.net.URI

actual val platformName: String = "desktop"

/** No GPS on the desktop: plans start from the city centre instead (set in AppState). */
actual suspend fun currentLocation(): LatLon? = null

/** Apple Maps search only exists on the iPhone. */
actual suspend fun searchPlaces(query: String, near: LatLon): List<Place> = emptyList()

actual fun openUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
}

/** A stand-in for Apple Maps: lists the stops around the city centre so the rest of the app can be tried. */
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
    LaunchedEffect(centreKey) {
        val d = 0.01 // about 1 km: close enough in for stops to load
        onVisibleBoxChanged(MapBox(centre.lat - d, centre.lon - d * 1.6, centre.lat + d, centre.lon + d * 1.6))
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LazyColumn(Modifier.padding(top = 150.dp)) {
            item {
                Text(
                    "Desktop test: Apple Maps shows here on iPhone. ${vehicles.size} live vehicles in view.",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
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
