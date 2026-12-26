package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.Direction
import ie.getmehome.data.FavouriteRoutes
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.StopInfo

/** A route: where it goes and its stops; "Show live on map" switches to the map with its vehicles. */
@Composable
fun RouteScreen(routeId: String, nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val favourites by AppState.prefs.favRoutes.collectAsState()
    var route by remember(routeId) { mutableStateOf<RouteInfo?>(null) }
    var directions by remember(routeId) { mutableStateOf<List<Direction>>(emptyList()) }
    var stops by remember(routeId) { mutableStateOf<List<StopInfo>?>(null) }

    LaunchedEffect(routeId) {
        route = AppState.repo.route(routeId)
        directions = AppState.repo.directions(routeId)
        stops = AppState.repo.routeStops(routeId)
    }
    val r = route

    Column(Modifier.fillMaxSize()) {
        TitleBar(r?.let { "${city.modeLabel(it.mode)} ${it.shortName}" } ?: "Route", onBack = nav::back) {
            RouteAnnouncementIcon(routeId)
            if (r != null) {
                val saved = FavouriteRoutes.key(r) in favourites
                IconButton(onClick = { AppState.prefs.toggleFavRoute(r) }) {
                    Icon(
                        if (saved) Icons.Filled.Star else Icons.Outlined.Star,
                        contentDescription = if (saved) "Remove from Saved" else "Save this route",
                        tint = if (saved) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (r != null) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                RouteBadge(r.shortName, r)
                Text(r.longName, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
            }
            if (directions.isNotEmpty()) {
                Text(
                    directions.joinToString("  ·  ") { "towards ${it.headsign}" },
                    Modifier.padding(16.dp, 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(r.agency, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            if (city.hasLiveBuses) {
                Button(onClick = { nav.showRouteOnMap(r) }, modifier = Modifier.padding(16.dp, 8.dp)) {
                    Text("Show live on map")
                }
            }
        }
        val list = stops
        when {
            list == null -> Hint("Loading stops...")
            list.isEmpty() -> Hint("No stops listed for this route.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item { SectionTitle("Stops") }
                itemsIndexed(list, key = { i, s -> "$i-${s.gtfsId}" }) { _, s ->
                    Column(Modifier.fillMaxWidth().clickable { nav.open(Screen.Stop(s.gtfsId)) }.padding(16.dp, 10.dp)) {
                        Text(s.name)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
