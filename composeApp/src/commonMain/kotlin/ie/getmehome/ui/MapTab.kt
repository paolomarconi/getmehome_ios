package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.StopInfo
import ie.getmehome.data.Time
import ie.getmehome.data.VehicleInfo
import ie.getmehome.platform.TransitMap
import ie.getmehome.platform.currentLocation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Zoomed in at least this far (degrees of latitude on screen) before stops are shown. */
private const val STOPS_MAX_SPAN = 0.035

/** The live map: stops in view (tap for departures), and the live vehicles of one route. */
@Composable
fun MapTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val version by AppState.repo.version.collectAsState()
    val scope = rememberCoroutineScope()

    var centre by remember(city) { mutableStateOf(LatLon(city.lat, city.lon)) }
    var centreKey by remember { mutableIntStateOf(0) }
    var box by remember { mutableStateOf<MapBox?>(null) }
    var stops by remember(city) { mutableStateOf<List<StopInfo>>(emptyList()) }
    var vehicles by remember { mutableStateOf<List<VehicleInfo>>(emptyList()) }
    var routeText by remember(nav.mapRoute) { mutableStateOf(nav.mapRoute?.shortName.orEmpty()) }
    var status by remember { mutableStateOf<String?>(null) }

    // Stops in view, once zoomed in far enough (a whole city of stops would bury the map).
    LaunchedEffect(box, version) {
        val b = box ?: return@LaunchedEffect
        delay(300) // wait for the map to settle
        stops = if (b.latSpan <= STOPS_MAX_SPAN) AppState.repo.stopsInBox(b) else emptyList()
    }

    // Live vehicles on the chosen route, refreshed every 15 seconds.
    val route = nav.mapRoute
    LaunchedEffect(route, version) {
        vehicles = emptyList()
        if (route == null) { status = null; return@LaunchedEffect }
        if (!city.hasLiveBuses) {
            status = "Live positions aren't published in ${city.label} yet - see the timetable"
            return@LaunchedEffect
        }
        while (true) {
            val snap = AppState.repo.vehicles(route.gtfsId)
            vehicles = snap?.vehicles.orEmpty()
            status = when {
                snap == null -> null
                vehicles.isEmpty() -> "Nothing live on route ${route.shortName} right now"
                else -> "${vehicles.size} on route ${route.shortName}" +
                    (snap.fetchedAt?.let { " · updated ${Time.clock(it)}" } ?: "")
            }
            delay(15_000)
        }
    }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            modifier = Modifier.fillMaxSize(),
            centre = centre,
            centreKey = centreKey * 100 + city.ordinal, // a new city also moves the map
            stops = stops,
            vehicles = vehicles,
            vehicleLabel = route?.shortName.orEmpty(),
            pins = emptyList(),
            onStopClick = { nav.open(Screen.Stop(it.gtfsId)) },
            onVisibleBoxChanged = { box = it },
        )
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = routeText,
                        onValueChange = { routeText = it },
                        singleLine = true,
                        placeholder = { Text("Show live on route, e.g. ${city.routeExample}") },
                        modifier = Modifier.weight(1f).padding(4.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            scope.launch {
                                val found = AppState.repo.findRoute(routeText)
                                if (found == null) status = "No route called \"${routeText.trim()}\" in ${city.label}"
                                nav.mapRoute = found
                            }
                        }),
                    )
                    if (route != null || routeText.isNotEmpty()) {
                        IconButton(onClick = { routeText = ""; nav.mapRoute = null }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear route")
                        }
                    }
                }
            }
            status?.let { Card { Text(it, Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium) } }
            if (box != null && box!!.latSpan > STOPS_MAX_SPAN) {
                Card { Text("Zoom in to see stops", Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall) }
            }
            ErrorBanner()
        }
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    currentLocation()?.let { centre = it; centreKey++ }
                        ?: run { status = "Location isn't available - allow it in Settings > Privacy > Location Services" }
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.LocationOn, contentDescription = "My location") }
    }
}
