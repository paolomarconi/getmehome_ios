package ie.getmehome.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.sp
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
        Refreshable(onRefresh = { refresh++ }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
                when {
                    r == null -> item {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Working out the best ways to $shortName…")
                        }
                        JourneyPlaceholders()
                    }
                    r.alreadyHome -> item { Hint("You're already there!") }
                    r.options.isEmpty() -> item { Hint(r.message ?: "No journeys found right now.") }
                    else -> {
                        items(r.options, key = { it.id }) { option -> JourneyCard(option, nav) }
                        item {
                            Text(
                                city.fareNote ?: "Fares are estimates for a TFI Leap Card.",
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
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

/** For the one-line summary: back-to-back walks (out of a station, then down the street) count as one. */
internal fun mergeWalks(legs: List<LegView>): List<LegView> = legs.fold(emptyList()) { done, leg ->
    val last = done.lastOrNull()
    if (leg is LegView.Walk && last is LegView.Walk) {
        done.dropLast(1) + leg.copy(minutes = last.minutes + leg.minutes, meters = last.meters + leg.meters, from = last.from)
    } else done + leg
}

/** One way to get there: times and fare, a strip of its legs, and the steps on tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JourneyCard(o: JourneyOption, nav: Navigator) {
    var expanded by remember(o.id) { mutableStateOf(false) }
    val leaveIn = ((o.leaveEpoch - Time.nowEpoch()) / 60).toInt()

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).animateContentSize().clickable { expanded = !expanded },
        colors = if ("Fastest" in o.labels) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (o.labels.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    o.labels.forEach { label ->
                        Box(
                            Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) { Text(label, color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${Time.clock(o.leaveEpoch)} → ${Time.clock(o.arriveEpoch)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(o.fare.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${o.durationMin} min", style = MaterialTheme.typography.bodyMedium)
                }
            }
            // Leg strip: 🚶 6 › [65B] › 🚶 3
            FlowRow(verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                mergeWalks(o.legs).forEachIndexed { i, leg ->
                    if (i > 0) Text("›", Modifier.align(Alignment.CenterVertically), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when (leg) {
                        is LegView.Walk -> Text("🚶 ${leg.minutes}", Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodyMedium)
                        is LegView.Ride -> RouteBadge(leg.route?.shortName ?: "?", leg.route, Modifier.align(Alignment.CenterVertically))
                    }
                }
            }
            val walkMin = (o.walkSeconds + 59) / 60
            Text(
                buildString {
                    append(
                        when {
                            o.rides == 0 -> "Walk all the way"
                            leaveIn <= 0 -> "Leave now"
                            leaveIn < 120 -> "Leave in $leaveIn min"
                            else -> "Leave at ${Time.clock(o.leaveEpoch)}"
                        }
                    )
                    append(" · walk $walkMin min")
                    if (o.rides > 0) append(" · ${if (o.transfers == 0) "direct" else "${o.transfers} change${if (o.transfers > 1) "s" else ""}"}")
                },
                style = MaterialTheme.typography.bodyMedium,
            )

            if (expanded) {
                o.legs.forEach { leg ->
                    when (leg) {
                        is LegView.Walk -> WalkLeg(leg)
                        is LegView.Ride -> Row(verticalAlignment = Alignment.CenterVertically) {
                            RouteBadge(leg.route?.shortName ?: "?", leg.route,
                                Modifier.clickable(enabled = leg.route != null) { leg.route?.let { nav.open(Screen.Route(it.gtfsId)) } })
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
            } else {
                Text("Tap for step-by-step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
