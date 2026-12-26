package ie.getmehome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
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
    val version by AppState.repo.version.collectAsState()
    var stop by remember(stopId) { mutableStateOf<StopInfo?>(null) }
    var routes by remember(stopId) { mutableStateOf<List<RouteInfo>>(emptyList()) }
    // Null until the first answer. After a failure the last departures stay up until their time passes.
    var loaded by remember(stopId) { mutableStateOf<List<LiveDeparture>?>(null) }
    var failed by remember(stopId) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(Time.nowEpoch()) }

    LaunchedEffect(stopId, version) {
        stop = AppState.repo.stop(stopId)
        routes = AppState.repo.routesAtStop(stopId)
    }
    LaunchedEffect(stopId, refresh, version) {
        while (true) {
            val latest = AppState.repo.departures(stopId)
            failed = latest == null
            if (latest != null) loaded = latest
            now = Time.nowEpoch()
            delay(30_000)
        }
    }
    val byId = routes.associateBy { it.gtfsId }
    val list = loaded.orEmpty().filter { it.predicted >= now - 30 }
    val loading = loaded == null && !failed

    Column(Modifier.fillMaxSize()) {
        TitleBar(stop?.name ?: "Stop", onBack = nav::back) {
            StopAnnouncementIcon(stopId)
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
            IconButton(onClick = { AppState.prefs.toggleFavStop(stopId) }) {
                Icon(
                    if (stopId in favs) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = if (stopId in favs) "Remove from Saved" else "Save this stop",
                    tint = if (stopId in favs) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        stop?.code?.takeIf { it.isNotBlank() }?.let {
            Text("Stop $it", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (routes.isNotEmpty()) {
            FlowRow(Modifier.padding(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                routes.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RouteBadge(r.shortName, r, Modifier.padding(4.dp).clickable { nav.open(Screen.Route(r.gtfsId)) })
                        RouteAnnouncementIcon(r.gtfsId, size = 36.dp)
                    }
                }
            }
        }
        HorizontalDivider()
        Refreshable(onRefresh = { AppState.repo.refresh() }) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (loading) {
                    item { DeparturePlaceholders(6) }
                } else if (list.isEmpty()) {
                    item { NoDepartures(failed, Modifier.padding(16.dp)) }
                }
                items(list, key = { it.tripId + it.scheduled }) { d ->
                    DepartureRow(d, byId[d.routeId], now, onClick = { nav.open(Screen.Route(d.routeId)) })
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Tells "there are none" apart from "couldn't find out". */
@Composable
fun NoDepartures(failed: Boolean, modifier: Modifier = Modifier) {
    Text(
        if (failed) "Couldn't load departures. Pull down to try again." else "No departures in the next two hours.",
        modifier,
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One departure: route, destination, and on the right the countdown over how it's running. */
@Composable
fun DepartureRow(d: LiveDeparture, route: RouteInfo?, now: Long, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteBadge(d.routeShortName, route)
        Spacer(Modifier.width(12.dp))
        Text(
            d.headsign,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (d.canceled || d.skipped) TextDecoration.LineThrough else null,
        )
        Column(horizontalAlignment = Alignment.End) {
            when {
                d.canceled -> Text("Cancelled", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                d.skipped -> Text("Not stopping", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                else -> Text(Time.dueText(d.predicted, now), fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (d.isRealtime && !d.canceled) {
                    val color = liveColor(d.delaySec)
                    Box(Modifier.size(7.dp).background(color, CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        delayText(d.delaySec),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isLate(d.delaySec)) color else MaterialTheme.colorScheme.onSurface,
                    )
                } else {
                    Text("Sched. ${Time.clock(d.scheduled)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
