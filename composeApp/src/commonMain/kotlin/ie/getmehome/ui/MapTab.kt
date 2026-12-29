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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.ElevatedFilterChip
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.BikeSnapshot
import ie.getmehome.data.BikeStation
import ie.getmehome.data.City
import ie.getmehome.data.FavouriteRoutes
import ie.getmehome.data.HomePlace
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.RailSnapshot
import ie.getmehome.data.RailTrain
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.RouteLine
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.StopInfo
import ie.getmehome.data.Time
import ie.getmehome.data.TransitMode
import ie.getmehome.data.TripAbout
import ie.getmehome.data.VehicleInfo
import ie.getmehome.platform.MapFit
import ie.getmehome.platform.MapLine
import ie.getmehome.platform.MapPin
import ie.getmehome.platform.TransitMap
import ie.getmehome.platform.currentLocation
import ie.getmehome.platform.describePlace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Zoomed in at least this far (degrees of latitude on screen) before stops are shown. */
private const val STOPS_MAX_SPAN = 0.035
/** And this far before bike docks are. */
private const val BIKES_MAX_SPAN = 0.06

/** What was tapped (or pressed) on the map, shown in the card at the bottom. */
private sealed interface Chosen {
    data class Stop(val stop: StopInfo) : Chosen
    data class Vehicle(val id: String) : Chosen
    data class Train(val code: String) : Chosen
    data class Dock(val id: String) : Chosen
    data class Spot(val at: LatLon) : Chosen
}

/** A route as drawn on the map. */
private class DrawnRoute(val routeId: String, val lines: List<RouteLine>, val stops: List<StopInfo>)

/**
 * The live map: stops in view (tap for departures), the line and live vehicles of one route, and, when switched on, Irish Rail
 * trains and bike share docks. Holding a finger on it offers to plan a trip to or from that spot, or to save it.
 */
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

    // The chosen route's line and stops. The map moves to show all of it when it is chosen, not on coming back later.
    val route = nav.mapRoute
    var drawn by remember { mutableStateOf<DrawnRoute?>(null) }
    LaunchedEffect(route, city, version) {
        if (drawn?.routeId != route?.gtfsId) drawn = null
        if (route != null) drawn = DrawnRoute(route.gtfsId, AppState.repo.routeLines(route.gtfsId), AppState.repo.routeStops(route.gtfsId))
    }
    var fit by remember { mutableStateOf<MapFit?>(null) }
    LaunchedEffect(drawn, nav.fitMapRoute) {
        val d = drawn?.takeIf { nav.fitMapRoute && it.routeId == nav.mapRoute?.gtfsId } ?: return@LaunchedEffect
        nav.fitMapRoute = false
        MapBox.around(d.lines.flatMap { it.points }.ifEmpty { d.stops.map { LatLon(it.lat, it.lon) } })?.let { fit = MapFit(it) }
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val lineBackColor = MaterialTheme.colorScheme.tertiary
    val lines = remember(drawn, lineColor, lineBackColor) {
        drawn?.lines.orEmpty().map { MapLine(it.points, if (it.direction == 0) lineColor else lineBackColor) }
    }

    // Stops in view, once zoomed in far enough (a whole city of stops would bury the map); until then, the route's.
    LaunchedEffect(box, version, drawn) {
        val b = box ?: return@LaunchedEffect
        delay(300) // wait for the map to settle
        stops = if (b.latSpan <= STOPS_MAX_SPAN) AppState.repo.stopsInBox(b) else drawn?.stops.orEmpty()
    }

    // Live vehicles on the chosen route, refreshed every 15 seconds.
    // London trains' positions are estimated from arrival predictions.
    val look = remember(route, city) { route?.let { VehicleLook.of(it, city) } }
    val trainRoute = look?.kind == VehicleLook.Kind.TRAIN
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
                else -> "${vehicles.size} on route ${route.shortName}" + (if (trainRoute) " (approx. positions)" else "") +
                    (snap.fetchedAt?.let { " · updated ${Time.clock(it)}" } ?: "")
            }
            delay(15_000)
        }
    }

    var showRoutePicker by remember { mutableStateOf(false) }
    var chosen by remember(city) { mutableStateOf<Chosen?>(null) }
    var savingSpot by remember { mutableStateOf<LatLon?>(null) }

    // Irish Rail trains and bike docks, each refreshed every 30 seconds while shown. If a refresh fails, the last ones stay.
    var showTrains by remember { mutableStateOf(AppState.prefs.showTrains) }
    var rail by remember { mutableStateOf<RailSnapshot?>(null) }
    var railFailed by remember { mutableStateOf(false) }
    val trainsOn = showTrains && city.hasTimetables
    LaunchedEffect(trainsOn) {
        while (trainsOn) {
            val latest = AppState.repo.irishRailTrains()
            railFailed = latest == null
            if (latest != null) rail = latest
            delay(30_000)
        }
        rail = null
        railFailed = false
    }
    var showBikes by remember { mutableStateOf(AppState.prefs.showBikes) }
    var bikes by remember(city) { mutableStateOf<BikeSnapshot?>(null) }
    var bikesFailed by remember(city) { mutableStateOf(false) }
    LaunchedEffect(showBikes, city) {
        while (showBikes) {
            val latest = AppState.repo.bikes(city)
            bikesFailed = latest == null
            if (latest != null) bikes = latest
            delay(30_000)
        }
        bikes = null
        bikesFailed = false
    }
    val trains = rail?.trains.orEmpty()
    val docks = remember(bikes, box) {
        val b = box?.takeIf { it.latSpan <= BIKES_MAX_SPAN }
        bikes?.stations.orEmpty().filter { b != null && b.contains(it.lat, it.lon) }
    }
    val spot = (chosen as? Chosen.Spot)?.at
    val pins = remember(spot) { listOfNotNull(spot?.let { MapPin(it.lat, it.lon, "This spot") }) }

    // Home gets its street address as its name when one is found, unless it has been changed again by then.
    fun setHome(at: LatLon) {
        val home = HomePlace(at.lat, at.lon, "Home (set on map)")
        AppState.prefs.setHome(home)
        found = "Home is now this spot"
        scope.launch {
            val address = describePlace(at)
            if (address != null && AppState.prefs.home.value == home) AppState.prefs.setHome(home.copy(label = address))
            delay(4_000)
            if (found == "Home is now this spot") found = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            modifier = Modifier.fillMaxSize(),
            centre = centre,
            centreKey = centreKey * 100 + city.ordinal, // a new city also moves the map
            stops = stops,
            vehicles = vehicles,
            vehicleLook = look,
            pins = pins,
            onStopClick = { chosen = Chosen.Stop(it) },
            onVisibleBoxChanged = { box = it; nav.mapView = city to it },
            trains = trains,
            docks = docks,
            onTrainClick = { chosen = Chosen.Train(it.code) },
            onDockClick = { chosen = Chosen.Dock(it.id) },
            onLongPress = { if (city.hasJourneyPlanner) chosen = Chosen.Spot(it) },
            startBox = remember { nav.lastMapBox(city) },
            onVehicleClick = { chosen = Chosen.Vehicle(it.id) },
            lines = lines,
            fit = fit,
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
                    RouteAnnouncementIcon(route.gtfsId, size = 40.dp, onMap = true)
                    ElevatedAssistChip(
                        onClick = { nav.chooseMapRoute(null); found = null },
                        label = { Text(if (trainRoute) "Hide trains" else "Hide buses") },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear route") },
                    )
                }
                if (city.hasTimetables) {
                    ElevatedFilterChip(
                        selected = showTrains,
                        onClick = { showTrains = !showTrains; AppState.prefs.showTrains = showTrains },
                        label = { Text("Trains") },
                        leadingIcon = { Icon(TrainIcon, contentDescription = null, Modifier.size(18.dp)) },
                    )
                }
                ElevatedFilterChip(
                    selected = showBikes,
                    onClick = { showBikes = !showBikes; AppState.prefs.showBikes = showBikes },
                    label = { Text("Bikes") },
                    leadingIcon = { Icon(BikeIcon, contentDescription = null, Modifier.size(18.dp)) },
                )
            }
            Surface(shape = MaterialTheme.shapes.small, tonalElevation = 3.dp, shadowElevation = 2.dp) {
                val b = box
                val text = found ?: status ?: when {
                    trainsOn && railFailed && rail == null -> "Live trains aren't available right now"
                    showBikes && bikesFailed && bikes == null -> "Live bikes aren't available right now"
                    showBikes && b != null && b.latSpan > BIKES_MAX_SPAN -> "Zoom in to see bikes"
                    trainsOn && rail != null && b != null && trains.none { b.contains(it.lat, it.lon) } -> "No trains just here - zoom out to see more"
                    box != null && box!!.latSpan > STOPS_MAX_SPAN -> "Zoom in to see stops"
                    !city.hasLiveBuses -> "Live bus positions aren't published in ${city.label} yet - timetables only"
                    route != null -> "Loading live ${if (trainRoute) "trains" else "buses"} for ${route.shortName}…"
                    else -> "Choose a route to see its live buses"
                }
                Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }

        if (showRoutePicker) {
            RoutePickerDialog(
                city = city,
                onDismiss = { showRoutePicker = false },
                onPick = { showRoutePicker = false; found = null; nav.chooseMapRoute(it) },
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
        // Names the bus only if one was tapped: the route on the map may not be the one they're on.
        val tapped = (chosen as? Chosen.Vehicle)?.let { c -> vehicles.firstOrNull { it.id == c.id } }
        ShareTripMapButton(
            about = if (route != null && tapped != null) TripAbout.of(route, tapped.headsign) else TripAbout(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 96.dp),
        )

        // Bottom card for whatever was tapped or pressed
        val close = { chosen = null }
        val card = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 88.dp, bottom = 28.dp)
        when (val c = chosen) {
            null -> Unit
            is Chosen.Stop -> Card(card) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.stop.name, style = MaterialTheme.typography.titleSmall)
                        if (c.stop.code.isNotEmpty()) Text("Stop ${c.stop.code}", style = MaterialTheme.typography.bodySmall)
                    }
                    StopAnnouncementIcon(c.stop.gtfsId, size = 40.dp)
                    TextButton(onClick = { nav.open(Screen.Stop(c.stop.gtfsId)) }) { Text("Departures") }
                    IconButton(onClick = close) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }
            }
            is Chosen.Vehicle -> vehicles.firstOrNull { it.id == c.id }?.let { v ->
                if (route != null) VehicleCard(v, route, trainRoute, onOpen = { nav.open(Screen.Route(route.gtfsId)) }, close, card)
            }
            is Chosen.Train -> trains.firstOrNull { it.code == c.code }?.let { TrainCard(it, rail?.fetchedAt, close, card) }
            is Chosen.Dock -> bikes?.let { b ->
                b.stations.firstOrNull { it.id == c.id }?.let { DockCard(it, b.scheme, b.fetchedAt, close, card) }
            }
            is Chosen.Spot -> SpotCard(
                onGo = { close(); nav.open(Screen.Plan(c.at, JourneyPoint.MAP_SPOT, mapSpot = true)) },
                onPlan = { asStart -> close(); nav.open(Screen.EditJourney(SavedJourney.fromMap(c.at, asStart))) },
                onHome = { close(); setHome(c.at) },
                onSave = { close(); savingSpot = c.at },
                onClose = close,
                modifier = card,
            )
        }
    }
    savingSpot?.let { AddDestinationDialog(onDismiss = { savingSpot = null }, spot = it) }
}

/** What to do with a spot held on the map. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotCard(
    onGo: () -> Unit, onPlan: (asStart: Boolean) -> Unit, onHome: () -> Unit, onSave: () -> Unit, onClose: () -> Unit, modifier: Modifier,
) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Button(onClick = onGo, modifier = Modifier.fillMaxWidth()) {
                Icon(DirectionsIcon, contentDescription = null)
                Text("  Get me here!")
            }
            Text("Plan a journey…", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
            FlowRow {
                TextButton(onClick = { onPlan(true) }) { Text("From here") }
                TextButton(onClick = { onPlan(false) }) { Text("To here") }
            }
            Text("Or use this spot as…", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium)
            FlowRow {
                TextButton(onClick = onHome) { Text("Home") }
                TextButton(onClick = onSave) { Text("Save as destination") }
                TextButton(onClick = onClose) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun VehicleCard(v: VehicleInfo, route: RouteInfo, train: Boolean, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    Card(modifier) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RouteBadge(route.shortName, route)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (v.headsign.isBlank()) route.longName else "To ${v.headsign}", style = MaterialTheme.typography.titleSmall)
                // A London train has no GPS: its label says how far it is from its next stop.
                Text(if (train) v.label else "Bus ${v.label.ifBlank { v.id }} · seen at ${Time.clock(v.timestamp)}",
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onOpen) { Text("Stops") }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
    }
}

@Composable
private fun TrainCard(train: RailTrain, fetchedAt: Long?, onClose: () -> Unit, modifier: Modifier) {
    LiveCard(
        TrainIcon,
        (if (train.isDart) "DART · " else "Irish Rail · ") + train.route,
        train.lines.drop(2),
        listOfNotNull(
            "Train ${train.code}", train.direction.ifBlank { null }, if (train.running) null else "not left yet",
            fetchedAt?.let { "updated ${Time.clock(it)}" },
        ).joinToString(" · "),
        onClose, modifier,
    )
}

@Composable
private fun DockCard(dock: BikeStation, scheme: String, fetchedAt: Long?, onClose: () -> Unit, modifier: Modifier) {
    val count = if (!dock.open) "Closed right now" else buildString {
        append("${dock.bikes} bike${if (dock.bikes == 1) "" else "s"}")
        if (dock.ebikes > 0) append(" (${dock.ebikes} electric)")
        append(" · ${dock.spaces} space${if (dock.spaces == 1) "" else "s"}")
    }
    LiveCard(BikeIcon, dock.name, listOf(count), scheme + fetchedAt?.let { " · updated ${Time.clock(it)}" }.orEmpty(), onClose, modifier)
}

@Composable
private fun LiveCard(icon: ImageVector, title: String, lines: List<String>, small: String, onClose: () -> Unit, modifier: Modifier) {
    Card(modifier) {
        Row(Modifier.padding(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(small, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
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
