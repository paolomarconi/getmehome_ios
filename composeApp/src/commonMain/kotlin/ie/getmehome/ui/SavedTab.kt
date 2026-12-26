package ie.getmehome.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.Tab
import ie.getmehome.data.FavouriteRoutes
import ie.getmehome.data.LatLon
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.StopInfo
import org.jetbrains.compose.resources.painterResource

/** Saved destinations, journeys, stops and routes in the active city, over the city's artwork. */
@Composable
fun SavedTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val favIds by AppState.prefs.favStops.collectAsState()
    val favRoutes by AppState.prefs.favRoutes.collectAsState()
    val places by AppState.prefs.places.collectAsState()
    val journeys by AppState.prefs.journeys.collectAsState()
    var adding by remember { mutableStateOf(false) }
    if (adding) AddDestinationDialog(onDismiss = { adding = false })
    val version by AppState.repo.version.collectAsState()
    var stops by remember(favIds, city) { mutableStateOf<List<StopInfo>>(emptyList()) }
    LaunchedEffect(favIds, city, version) { stops = favIds.mapNotNull { AppState.repo.stop(it) } }
    var routes by remember(city) { mutableStateOf<Map<String, RouteInfo>>(emptyMap()) }
    LaunchedEffect(favRoutes.isEmpty(), city, version) { if (favRoutes.isNotEmpty()) routes = AppState.repo.routesById() }

    Box(Modifier.fillMaxSize()) {
        // Each city's landmark artwork, faded behind the list, with the page colour washing over the top
        // so the title stays easy to read in light and dark mode.
        val surface = MaterialTheme.colorScheme.surface
        Image(
            painterResource(city.backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (isSystemInDarkTheme()) 0.22f else 0.18f,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to surface, 0.35f to surface.copy(alpha = 0.6f), 1f to Color.Transparent)
            )
        )
        Refreshable(onRefresh = { AppState.repo.refresh() }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item { TitleBar("Saved · ${city.label}") }
                if (city.hasJourneyPlanner) {
                    item {
                        Button(
                            onClick = { nav.selectTab(Tab.HOME) },
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).height(56.dp),
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null)
                            Text("  Get Me Home!", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                item { SectionTitle("Destinations") }
                item {
                    SectionCard {
                        places.forEachIndexed { i, p ->
                            key(p.id) {
                                if (i > 0) HorizontalDivider()
                                Row(
                                    Modifier.fillMaxWidth().clickable { planTo(nav, LatLon(p.lat, p.lon), p.name) }.padding(start = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                        if (p.address.isNotBlank()) {
                                            Text(p.address, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    IconButton(onClick = { AppState.prefs.removePlace(p.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove ${p.name}")
                                    }
                                }
                            }
                        }
                        if (places.isNotEmpty()) HorizontalDivider()
                        AddRow("Add a destination") { adding = true }
                    }
                }
                if (city.hasJourneyPlanner) {
                    item { SectionTitle("Journeys") }
                    item {
                        SectionCard {
                            journeys.forEach { j ->
                                key(j.id) {
                                    JourneyRow(j, nav)
                                    HorizontalDivider()
                                }
                            }
                            AddRow("Plan a journey") { nav.open(Screen.EditJourney(SavedJourney())) }
                        }
                    }
                }
                item { SectionTitle("Stops") }
                item {
                    SectionCard {
                        if (favIds.isEmpty()) Hint("Open a stop and tap the star to keep it here, with its next departures one tap away.")
                        stops.forEachIndexed { i, s ->
                            key(s.gtfsId) {
                                if (i > 0) HorizontalDivider()
                                Row(
                                    Modifier.fillMaxWidth().clickable { nav.open(Screen.Stop(s.gtfsId)) }.padding(16.dp, 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name, style = MaterialTheme.typography.bodyLarge)
                                        if (s.code.isNotBlank()) Text("Stop ${s.code}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    StopAnnouncementIcon(s.gtfsId, size = 36.dp)
                                }
                            }
                        }
                    }
                }
                item { SectionTitle("Routes") }
                item {
                    SectionCard {
                        if (favRoutes.isEmpty()) Hint("Open a route and tap the star to keep it here.")
                        favRoutes.forEachIndexed { i, saved ->
                            key(saved) {
                                if (i > 0) HorizontalDivider()
                                FavouriteRouteRow(saved, routes) { nav.open(Screen.Route(it.gtfsId)) }
                            }
                        }
                    }
                }
                item {
                    Text(
                        "Artwork: ${city.landmark}",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** A favourite route, with its operator: two operators can run the same number. */
@Composable
private fun FavouriteRouteRow(saved: String, routes: Map<String, RouteInfo>, onOpen: (RouteInfo) -> Unit) {
    val route = routes.values.firstOrNull { FavouriteRoutes.key(it) == saved }
    val number = FavouriteRoutes.number(saved)
    Row(
        Modifier.fillMaxWidth().clickable(enabled = route != null) { route?.let(onOpen) }.padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteBadge(number, route)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    route != null -> route.longName.ifEmpty { "Route $number" }
                    routes.isEmpty() -> "Route $number"  // the route list hasn't loaded
                    else -> "Not in current timetable"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(FavouriteRoutes.operator(saved), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (route != null) RouteAnnouncementIcon(route.gtfsId, size = 36.dp)
    }
}

/** Solid card behind each list, so the city artwork never shows through the text. */
@Composable
private fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val dark = isSystemInDarkTheme()
    Card(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = with(MaterialTheme.colorScheme) { if (dark) surfaceContainer else surfaceContainerLowest },
        ),
        content = content,
    )
}
