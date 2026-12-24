package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.City
import ie.getmehome.data.LegView
import ie.getmehome.data.StreetRoute
import ie.getmehome.data.WalkDirections
import ie.getmehome.data.WalkStep
import ie.getmehome.platform.openUrl

/** What to show for a walk: the steps, and anything worth saying about them. */
private data class WalkView(val directions: WalkDirections, val notes: List<String> = emptyList(), val fromStadia: Boolean = false)

/**
 * A walk, with turn-by-turn directions on tap and, where Stadia Maps can be used, two walking preferences. Without a
 * preference the steps come from our server; with one, from Stadia Maps, falling back to the server's if that fails.
 * In London, which our server has no street map for, they always come from Stadia Maps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WalkLeg(leg: LegView.Walk, toName: String) {
    val from = leg.from
    val to = leg.to
    val canExpand = from != null && to != null
    var expanded by remember(leg) { mutableStateOf(false) }
    Column {
        Text(
            "🚶 Walk ${leg.minutes} min (${leg.meters} m) to $toName" + (if (!canExpand) "" else if (expanded) "  ▲" else "  ▼"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.clickable(enabled = canExpand) { expanded = !expanded },
        )
        if (!expanded || from == null || to == null) return@Column

        val stadia = AppState.stadia
        var view by remember(leg) { mutableStateOf<WalkView?>(null) }
        var attempt by remember(leg) { mutableIntStateOf(0) }
        val wellLit by AppState.prefs.walkWellLit.collectAsState()
        val avoidSteps by AppState.prefs.walkAvoidSteps.collectAsState()

        LaunchedEffect(leg, attempt, wellLit, avoidSteps) {
            view = null
            val preferred = (wellLit || avoidSteps) && stadia.isAvailable
            val useStadia = preferred || AppState.prefs.activeCity.value == City.LONDON
            val route = if (useStadia) stadia.walk(from, to, wellLit, avoidSteps) else null
            view = if (route != null) preferredWalk(route, leg.minutes, toName, avoidSteps)
            else WalkView(
                AppState.repo.walkDirections(from, to, toName),
                if (preferred) listOf("Couldn't apply your choices just now, so this is the usual route.") else emptyList(),
            )
        }

        Column(Modifier.padding(start = 12.dp, top = 2.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (stadia.isAvailable) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WalkChoice("Prefer well-lit", wellLit) { AppState.prefs.setWalkWellLit(it) }
                    WalkChoice("Avoid steps", avoidSteps) { AppState.prefs.setWalkAvoidSteps(it) }
                }
            }
            val v = view
            val d = v?.directions
            when {
                d == null -> Text("Loading directions...", style = MaterialTheme.typography.bodySmall)
                !d.available -> {
                    Text(d.message ?: "Directions aren't available here yet.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { attempt++ }, contentPadding = PaddingValues(0.dp)) { Text("Try again") }
                }
                else -> {
                    v.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    StepList(d.steps)
                    val summary = "${formatDistance(d.distanceM)} · about ${d.minutes} min · route"
                    if (v.fromStadia) StadiaCredit(summary) else FinePrint("$summary from OpenStreetMap")
                    if (v.fromStadia && wellLit) FinePrint("Street lighting comes from map data and can be missing or out of date.")
                }
            }
        }
    }
}

/** A route with preferences, plus what the user should know: extra time the journey doesn't allow for, and steps. */
private fun preferredWalk(route: StreetRoute, plannedMinutes: Int, toName: String, avoidSteps: Boolean): WalkView {
    val steps = route.steps.map { if (it.maneuver == "arrive") it.copy(text = "Arrive at $toName") else it }
    val extra = route.minutes - plannedMinutes
    return WalkView(
        WalkDirections(true, distanceM = route.distanceM, minutes = route.minutes, steps = steps),
        buildList {
            if (extra > 0) add("Takes about $extra min longer than this journey allows for.")
            if (avoidSteps && route.hasSteps) add("Some steps couldn't be avoided.")
        },
        fromStadia = true,
    )
}

@Composable
private fun WalkChoice(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = on,
        onClick = { onChange(!on) },
        label = { Text(text) },
        leadingIcon = if (on) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
        // Journey cards are tinted, and the usual selected colour barely shows on them.
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/** Turn-by-turn steps, for walking and cycling. */
@Composable
internal fun StepList(steps: List<WalkStep>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        steps.forEach { s ->
            Text(
                "• ${s.text}" + (if (s.distanceM > 0) " (${formatDistance(s.distanceM)})" else ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun FinePrint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** "Route © Stadia Maps", linking to the page that lists where their data comes from, as they ask. */
@Composable
internal fun StadiaCredit(what: String, modifier: Modifier = Modifier) {
    Text(
        "$what © Stadia Maps",
        modifier.clickable { openUrl("https://stadiamaps.com/attribution/") },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textDecoration = TextDecoration.Underline,
    )
}

/** "850 m" or "1.2 km". */
internal fun formatDistance(m: Int): String = if (m < 1000) "$m m" else ((m + 50) / 100).let { "${it / 10}.${it % 10} km" }
