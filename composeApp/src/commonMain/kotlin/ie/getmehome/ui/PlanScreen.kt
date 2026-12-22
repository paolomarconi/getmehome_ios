package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.JourneyOption
import ie.getmehome.data.LatLon
import ie.getmehome.data.LegView
import ie.getmehome.data.PlanResult
import ie.getmehome.data.Time
import ie.getmehome.data.WalkDirections
import ie.getmehome.platform.currentLocation
import ie.getmehome.platform.platformName
import kotlinx.coroutines.launch

/** Journey options from here (or a chosen start) to a destination, leaving now. */
@Composable
fun PlanScreen(target: Screen.Plan, nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val fare by AppState.prefs.fareCategory.collectAsState()
    val places by AppState.prefs.places.collectAsState()
    var result by remember(target) { mutableStateOf<PlanResult?>(null) }
    val fromText = target.fromLabel ?: if (platformName == "desktop") "From the city centre" else "From your location"
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(target, refresh, fare) {
        result = null
        // The desktop test window has no GPS, so it plans from the city centre.
        val from = target.from ?: currentLocation()
            ?: if (platformName == "desktop") LatLon(city.lat, city.lon) else null
        if (from == null) {
            result = PlanResult(emptyList(), message = "Your location isn't available. Allow location for Get Me Home! " +
                "in the phone's Settings, then try again.")
            return@LaunchedEffect
        }
        result = AppState.repo.plan(from, target.to, fare)
    }

    val shortName = target.toLabel.substringBefore(',')
    Column(Modifier.fillMaxSize()) {
        TitleBar("Get me to $shortName", onBack = nav::back) {
            if (places.none { it.lat == target.to.lat && it.lon == target.to.lon } && AppState.prefs.home.value?.lat != target.to.lat) {
                IconButton(onClick = { savePlace(target.toLabel, target.to) }) {
                    Icon(Icons.Filled.Star, contentDescription = "Save this place")
                }
            }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Plan again") }
        }
        Text(
            "To: ${target.toLabel}\n$fromText · ${fare.label} ${city.fareName} fares",
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val r = result
        when {
            r == null -> Hint("Planning...")
            r.alreadyHome -> Hint("You're already there!")
            r.options.isEmpty() -> Hint(r.message ?: "No journeys found right now.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
                items(r.options, key = { it.id }) { option -> OptionCard(option, nav) }
                item {
                    Text(
                        city.fareNote ?: "Fares are estimates for a TFI Leap Card.",
                        Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionCard(o: JourneyOption, nav: Navigator) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${Time.clock(o.leaveEpoch)} – ${Time.clock(o.arriveEpoch)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text("${o.durationMin} min", style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                o.labels.forEach { AssistChip(onClick = {}, label = { Text(it) }) }
            }
            Text(
                "Leave in ${Time.dueText(o.leaveEpoch).lowercase()} · ${o.fare.text}" +
                    (if (o.transfers > 0) " · ${o.transfers} change${if (o.transfers > 1) "s" else ""}" else ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            o.legs.forEach { leg ->
                when (leg) {
                    is LegView.Walk -> WalkLeg(leg)
                    is LegView.Ride -> Row(verticalAlignment = Alignment.CenterVertically) {
                        RouteBadge(leg.route?.shortName ?: "", leg.route,
                            Modifier.clickable { leg.route?.let { nav.open(Screen.Route(it.gtfsId)) } })
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("${Time.clock(leg.depEpoch)} ${leg.from?.name.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "towards ${leg.headsign} · ${leg.stops} stop${if (leg.stops == 1) "" else "s"} · " +
                                    "off at ${leg.to?.name.orEmpty()} ${Time.clock(leg.arrEpoch)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A walk, with turn-by-turn directions on tap (from the server's walking network). */
@Composable
private fun WalkLeg(leg: LegView.Walk) {
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var dirs by remember { mutableStateOf<WalkDirections?>(null) }
    val canExpand = leg.from != null && leg.to != null
    Column {
        Text(
            "🚶 Walk ${leg.minutes} min (${leg.meters} m) to ${leg.toName}" + (if (!canExpand) "" else if (expanded) "  ▲" else "  ▼"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.clickable(enabled = canExpand) {
                expanded = !expanded
                if (expanded && dirs == null) scope.launch { dirs = AppState.repo.walkDirections(leg.from!!, leg.to!!, leg.toName) }
            },
        )
        if (expanded) {
            val d = dirs
            when {
                d == null -> Text("Loading directions...", style = MaterialTheme.typography.bodySmall)
                !d.available -> Text(d.message ?: "Directions aren't available here yet.", style = MaterialTheme.typography.bodySmall)
                else -> d.steps.forEach { s ->
                    Text(
                        "• ${s.text}" + (if (s.distanceM > 0) " (${s.distanceM} m)" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}

/** Plans from the current location; used by the Saved tab. */
fun planTo(nav: Navigator, to: LatLon, label: String) = nav.open(Screen.Plan(to, label))
