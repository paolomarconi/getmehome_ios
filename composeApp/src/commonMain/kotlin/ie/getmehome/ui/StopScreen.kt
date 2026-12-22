package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.LiveDeparture
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.StopInfo
import ie.getmehome.data.Time
import kotlinx.coroutines.delay

/** A stop: its next departures (live where the operator publishes it), refreshed every 30 seconds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StopScreen(stopId: String, nav: Navigator) {
    val favs by AppState.prefs.favStops.collectAsState()
    var stop by remember(stopId) { mutableStateOf<StopInfo?>(null) }
    var routes by remember(stopId) { mutableStateOf<List<RouteInfo>>(emptyList()) }
    var departures by remember(stopId) { mutableStateOf<List<LiveDeparture>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(Time.nowEpoch()) }

    LaunchedEffect(stopId) {
        stop = AppState.repo.stop(stopId)
        routes = AppState.repo.routesAtStop(stopId)
    }
    LaunchedEffect(stopId, refresh) {
        while (true) {
            departures = AppState.repo.departures(stopId)
            now = Time.nowEpoch()
            delay(30_000)
        }
    }
    val byId = routes.associateBy { it.gtfsId }

    Column(Modifier.fillMaxSize()) {
        TitleBar(stop?.name ?: "Stop", onBack = nav::back) {
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
            IconButton(onClick = { AppState.prefs.toggleFavStop(stopId) }) {
                Icon(
                    if (stopId in favs) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = if (stopId in favs) "Remove from Saved" else "Save this stop",
                    tint = if (stopId in favs) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        stop?.code?.takeIf { it.isNotBlank() }?.let {
            Text("Stop $it", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (routes.isNotEmpty()) {
            FlowRow(Modifier.padding(12.dp)) {
                routes.forEach { r ->
                    RouteBadge(r.shortName, r, Modifier.padding(4.dp).clickable { nav.open(Screen.Route(r.gtfsId)) })
                }
            }
        }
        ErrorBanner()
        val list = departures
        when {
            list == null -> Hint("Loading departures...")
            list.isEmpty() -> Hint("No departures in the next while.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.tripId + it.scheduled }) { d ->
                    Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RouteBadge(d.routeShortName, byId[d.routeId])
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.headsign, maxLines = 1)
                            val note = when {
                                d.canceled -> "Cancelled"
                                d.skipped -> "Not stopping here"
                                d.isRealtime -> "Live" + (d.delaySec?.let { s ->
                                    if (s >= 120) " · ${s / 60} min late" else if (s <= -120) " · ${-s / 60} min early" else ""
                                } ?: "")
                                else -> "Timetabled " + Time.clock(d.scheduled)
                            }
                            Text(note, style = MaterialTheme.typography.bodySmall,
                                color = if (d.isRealtime) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            Time.dueText(d.predicted, now),
                            fontWeight = FontWeight.Bold,
                            textDecoration = if (d.canceled) TextDecoration.LineThrough else null,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
