package ie.getmehome.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.City
import ie.getmehome.data.Cycling
import ie.getmehome.data.LatLon
import ie.getmehome.data.StreetRoute
import ie.getmehome.data.Time
import ie.getmehome.platform.RouteMap

private const val DOCKS_USEFUL_FOR_S = 30 * 60L  // live dock numbers mean nothing for a journey later on

/** Whether "Cycle there" makes sense for this trip (and can be worked out in this build). */
fun canCycle(from: LatLon, to: LatLon): Boolean = AppState.stadia.isAvailable && Cycling.isSensible(from, to)

private sealed interface RideUi {
    data object Working : RideUi
    data object Failed : RideUi
    data class Ready(val route: StreetRoute) : RideUi
}

/**
 * "Cycle there", under the public transport options: one line with a rough time until it's opened. Opening it asks
 * for the route, on your own bike or, with a dock near both ends, on a hire bike. [timeEpoch] null = leaving now.
 */
@Composable
fun CycleCard(from: LatLon, to: LatLon, toHome: Boolean, city: City, timeEpoch: Long? = null, arriveBy: Boolean = false) {
    var expanded by remember(from, to) { mutableStateOf(false) }
    var hireBike by remember { mutableStateOf(AppState.prefs.cycleHireBike) }
    var docks by remember(from, to) { mutableStateOf<Cycling.Docks?>(null) }
    var docksChecked by remember(from, to) { mutableStateOf(false) }
    var ui by remember(from, to) { mutableStateOf<RideUi>(RideUi.Working) }
    var attempt by remember { mutableIntStateOf(0) }
    val onHireBike = hireBike && docks != null

    LaunchedEffect(expanded, from, to) {
        if (!expanded || docksChecked) return@LaunchedEffect
        val soon = timeEpoch == null || timeEpoch - Time.nowEpoch() < DOCKS_USEFUL_FOR_S
        docks = if (soon) Cycling.docks(AppState.repo.bikeStations(city), from, to) else null
        docksChecked = true
    }
    LaunchedEffect(expanded, docksChecked, onHireBike, attempt, from, to) {
        if (!expanded || !docksChecked) return@LaunchedEffect
        ui = RideUi.Working
        val d = docks.takeIf { onHireBike }
        val route = if (d == null) AppState.stadia.cycle(from, to)
            else AppState.stadia.cycle(LatLon(d.start.lat, d.start.lon), LatLon(d.end.lat, d.end.lon))
        ui = if (route == null) RideUi.Failed else RideUi.Ready(route)
    }

    val walking = docks?.takeIf { onHireBike }?.let { it.walkStartMin + it.walkEndMin } ?: 0
    val minutes = (ui as? RideUi.Ready)?.let { it.route.minutes + walking }

    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).animateContentSize()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide the cycling route" else "Show the cycling route") {
                    expanded = !expanded
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("🚲  ${if (toHome) "Cycle home" else "Cycle there"}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                if (minutes != null) "$minutes min" else "about ${Cycling.roughMinutes(from, to)} min",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(4.dp))
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
        }
        if (expanded) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (docks != null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false to "My bike", true to city.bikeScheme).forEachIndexed { i, (hire, name) ->
                            SegmentedButton(
                                selected = hireBike == hire,
                                onClick = { hireBike = hire; AppState.prefs.cycleHireBike = hire },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                            ) { Text(name, maxLines = 1) }
                        }
                    }
                }
                when (val s = ui) {
                    RideUi.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Finding a cycling route…", style = MaterialTheme.typography.bodyMedium)
                    }
                    RideUi.Failed -> Column {
                        Text("Couldn't get a cycling route just now.", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { attempt++ }, contentPadding = PaddingValues(0.dp)) { Text("Try again") }
                    }
                    is RideUi.Ready -> RideDetails(s.route, docks.takeIf { onHireBike }, s.route.minutes + walking, timeEpoch, arriveBy)
                }
            }
        }
    }
}

@Composable
private fun RideDetails(route: StreetRoute, docks: Cycling.Docks?, minutes: Int, timeEpoch: Long?, arriveBy: Boolean) {
    var showSteps by remember(route) { mutableStateOf(false) }
    Text(
        (if (arriveBy && timeEpoch != null) "Leave by ${Time.clock(timeEpoch - minutes * 60L)}"
            else "Arrive about ${Time.clock((timeEpoch ?: Time.nowEpoch()) + minutes * 60L)}") + " · ${formatDistance(route.distanceM)} of cycling",
        style = MaterialTheme.typography.bodyMedium,
    )
    if (docks != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RideLine("🚶 Walk ${docks.walkStartMin} min to ${docks.start.name}",
                "${docks.start.bikes} bike${if (docks.start.bikes == 1) "" else "s"} there now")
            RideLine("🚲 Cycle ${route.minutes} min to ${docks.end.name}",
                "${docks.end.spaces} free space${if (docks.end.spaces == 1) "" else "s"} there now")
            RideLine("🚶 Walk ${docks.walkEndMin} min to the end", null)
        }
    }
    if (route.line.size > 1) RouteMap(route.line, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)))
    TextButton(onClick = { showSteps = !showSteps }, contentPadding = PaddingValues(0.dp)) {
        Text(if (showSteps) "Hide directions" else "Directions")
        Icon(if (showSteps) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp))
    }
    if (showSteps) StepList(route.steps)
    Column {
        FinePrint("Uses cycle lanes and quieter streets where it can.")
        StadiaCredit("Route")
    }
}

@Composable
private fun RideLine(text: String, sub: String?) {
    Column {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
