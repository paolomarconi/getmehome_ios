package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.City
import ie.getmehome.data.FavouriteRoutes
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.StopInfo
import ie.getmehome.data.Time
import ie.getmehome.data.TransitMode
import ie.getmehome.data.VehicleInfo
import ie.getmehome.platform.TransitMap
import ie.getmehome.platform.currentLocation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Zoomed in at least this far (degrees of latitude on screen) before stops are shown. */
private const val STOPS_MAX_SPAN = 0.035

/** The live map: stops in view (tap for departures), and the live vehicles of one route. */
@OptIn(ExperimentalLayoutApi::class)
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
    var found by remember { mutableStateOf<String?>(null) }  // a one-off message, such as "no location"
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

    var showRoutePicker by remember { mutableStateOf(false) }
    var selectedStop by remember(city) { mutableStateOf<StopInfo?>(null) }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            modifier = Modifier.fillMaxSize(),
            centre = centre,
            centreKey = centreKey * 100 + city.ordinal, // a new city also moves the map
            stops = stops,
            vehicles = vehicles,
            vehicleLabel = route?.shortName.orEmpty(),
            pins = emptyList(),
            onStopClick = { selectedStop = it },
            onVisibleBoxChanged = { box = it },
        )

        // Status strip at the top, as on Android: chips, then one line saying what the map shows.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ElevatedAssistChip(
                    onClick = { showRoutePicker = true },
                    leadingIcon = { if (route != null) RouteBadge(route.shortName, route) },
                    label = { Text(if (route == null) "Choose a route" else "Change route") },
                )
                if (route != null) {
                    ElevatedAssistChip(
                        onClick = { nav.mapRoute = null; found = null },
                        label = { Text("Hide buses") },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear route") },
                    )
                }
            }
            Surface(shape = MaterialTheme.shapes.small, tonalElevation = 3.dp, shadowElevation = 2.dp) {
                val text = found ?: status ?: when {
                    box != null && box!!.latSpan > STOPS_MAX_SPAN -> "Zoom in to see stops"
                    !city.hasLiveBuses -> "Live bus positions aren't published in ${city.label} yet - timetables only"
                    route != null -> "Loading live buses for ${route.shortName}…"
                    else -> "Choose a route to see its live buses"
                }
                Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }

        if (showRoutePicker) {
            RoutePickerDialog(
                city = city,
                onDismiss = { showRoutePicker = false },
                onPick = { showRoutePicker = false; found = null; nav.mapRoute = it },
            )
        }

        FloatingActionButton(
            onClick = {
                scope.launch {
                    currentLocation()?.let { centre = it; centreKey++; found = null }
                        ?: run { found = "Location isn't available - allow it in Settings > Privacy > Location Services" }
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 28.dp),
        ) { Icon(MyLocationIcon, contentDescription = "My location") }

        // Bottom card for a tapped stop
        selectedStop?.let { stop ->
            Card(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 88.dp, bottom = 28.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stop.name, style = MaterialTheme.typography.titleSmall)
                        if (stop.code.isNotEmpty()) Text("Stop ${stop.code}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { nav.open(Screen.Stop(stop.gtfsId)) }) { Text("Departures") }
                    IconButton(onClick = { selectedStop = null }) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }
            }
        }
    }
}

/** Pick the route whose live buses the map shows: favourites first, or search by number. */
@Composable
private fun RoutePickerDialog(city: City, onDismiss: () -> Unit, onPick: (RouteInfo) -> Unit) {
    val favourites by AppState.prefs.favRoutes.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<RouteInfo>>(emptyList()) }
    LaunchedEffect(query, favourites) {
        // Irish cities: buses (the only vehicles with live positions). London: every line and route.
        val all = AppState.repo.searchRoutes(query, if (city.hasTimetables) TransitMode.BUS else null)
        results = if (query.isBlank()) all.sortedBy { r -> if (FavouriteRoutes.key(r) in favourites) 0 else 1 } else all
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (city.hasTimetables) "Show buses on route" else "Show live trains or buses") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (city.hasTimetables) "Route number, e.g. ${city.routeExample}" else city.routeHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(results, key = { it.gtfsId }) { r ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(r) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RouteBadge(r.shortName, r)
                            Spacer(Modifier.width(10.dp))
                            Text(r.longName.ifEmpty { r.agency }, Modifier.weight(1f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            if (FavouriteRoutes.key(r) in favourites) Text("  ★", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
