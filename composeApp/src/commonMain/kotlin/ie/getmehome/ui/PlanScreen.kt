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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.City
import ie.getmehome.data.JourneyOption
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.LatLon
import ie.getmehome.data.LegView
import ie.getmehome.data.PlanResult
import ie.getmehome.data.SavedPlace
import ie.getmehome.data.Time
import ie.getmehome.data.TripAbout
import ie.getmehome.data.newId
import ie.getmehome.platform.currentLocation
import ie.getmehome.platform.describePlace
import ie.getmehome.platform.platformName

/** Where a trip from "here" starts: the phone's position (the desktop test window has no GPS, so its city's centre). */
suspend fun startHere(city: City): LatLon? =
    currentLocation() ?: if (platformName == "desktop") LatLon(city.lat, city.lon) else null

const val NO_LOCATION = "Your location isn't available. Allow location for Get Me Home! in the phone's Settings, then try again."
private val fromHere = if (platformName == "desktop") "From the city centre" else "From your location"

/** Ways from here to a place, leaving now. */
@Composable
fun PlanScreen(target: Screen.Plan, nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val fare by AppState.prefs.fareCategory.collectAsState()
    val places by AppState.prefs.places.collectAsState()
    val home by AppState.prefs.home.collectAsState()
    val toHome = home?.let { it.lat == target.to.lat && it.lon == target.to.lon } == true
    var refresh by remember { mutableIntStateOf(0) }
    var address by remember(target) { mutableStateOf<String?>(null) }
    LaunchedEffect(target) { if (target.mapSpot) address = describePlace(target.to) }

    val label = address ?: target.toLabel
    val shortName = if (target.mapSpot && address == null) "this spot" else label.substringBefore(',')
    Column(Modifier.fillMaxSize()) {
        TitleBar(if (target.mapSpot) "Get me here!" else "Get me to $shortName", onBack = nav::back) {
            if (places.none { it.lat == target.to.lat && it.lon == target.to.lon } && !toHome) {
                IconButton(onClick = { savePlace(label, target.to) }) {
                    Icon(Icons.Filled.Star, contentDescription = "Save this place")
                }
            }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Plan again") }
        }
        Text(
            "To: $label\n$fromHere · ${city.fareLabel(fare)}",
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PlanFromHere(target.to, shortName, toHome, nav, refresh, onRefresh = { refresh++ })
    }
}

/** Plans from here to [to], leaving now, and lists the ways under [header]. A new [refresh] number plans again. */
@Composable
fun PlanFromHere(
    to: LatLon, name: String, toHome: Boolean, nav: Navigator, refresh: Int, onRefresh: () -> Unit,
    header: LazyListScope.() -> Unit = {},
) {
    val city by AppState.prefs.activeCity.collectAsState()
    val fare by AppState.prefs.fareCategory.collectAsState()
    var result by remember(to) { mutableStateOf<PlanResult?>(null) }
    var start by remember(to) { mutableStateOf<LatLon?>(null) }  // where the shown result starts from

    LaunchedEffect(to, refresh, fare, city) {
        result = null
        start = null
        val from = startHere(city)
        result = if (from == null) PlanResult(emptyList(), message = NO_LOCATION) else AppState.repo.plan(from, to, fare)
        start = from
    }
    val roller = rememberJourneyRoller(result, result?.options.orEmpty(), leaveNow = true) { later, than ->
        start?.let { AppState.repo.planMore(it, to, fare, emptySet(), later, than) }.orEmpty()
    }

    Refreshable(onRefresh = { onRefresh() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
            header()
            journeyOptions(result, roller, start, to, name, toHome, city, nav)
        }
    }
}

/**
 * The ways to make a trip, or how finding them is going ([result] null = still working). [timeEpoch] null = leaving now.
 * [roller]: turns the best one to earlier and later journeys.
 */
fun LazyListScope.journeyOptions(
    result: PlanResult?, roller: JourneyRoller?, from: LatLon?, to: LatLon?, name: String, toHome: Boolean, city: City, nav: Navigator,
    timeEpoch: Long? = null, arriveBy: Boolean = false,
) {
    fun cycle() {
        if (from != null && to != null && canCycle(from, to)) {
            item(key = "cycle") { CycleCard(from, to, toHome, city, timeEpoch, arriveBy) }
        }
    }
    when {
        result == null -> item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (toHome) "Working out the best ways home…" else "Working out the best ways to $name…")
            }
            JourneyPlaceholders()
        }
        result.alreadyHome -> item { Hint(if (toHome) "You're already home!" else "You're already there!") }
        result.options.isEmpty() -> {
            item { Hint(result.message ?: "No journeys found.") }
            cycle()
        }
        else -> {
            journeyCards(result.options, roller, timeEpoch.takeIf { arriveBy }) { option ->
                JourneyCard(option, if (toHome) "home" else name, nav)
            }
            cycle()
            item {
                Text(
                    (when {
                        city == City.LONDON -> "Times are from Transport for London. "
                        timeEpoch != null -> "Times are from the timetable for that day; live changes only show close to the time. "
                        else -> ""
                    }) + (city.fareNote ?: "Fares are estimates for a TFI Leap Card."),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
private fun JourneyCard(o: JourneyOption, destinationName: String, nav: Navigator) {
    var expanded by remember(o.id) { mutableStateOf(false) }
    val leaveIn = ((o.leaveEpoch - Time.nowEpoch()) / 60).toInt()

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).animateContentSize().clickable { expanded = !expanded },
        colors = if ("Fastest" in o.labels) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val announcements = journeyAnnouncements(o)
            if (o.labels.isNotEmpty() || announcements.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    o.labels.forEach { label ->
                        Box(
                            Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) { Text(label, color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    Spacer(Modifier.weight(1f))
                    AnnouncementIcon(announcements, size = 36.dp)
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
                            else -> "Leave at ${Time.whenText(o.leaveEpoch)}"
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
                        is LegView.Walk -> WalkLeg(leg, if (leg.toName == "home") destinationName else leg.toName)  // the server calls every destination "home"
                        is LegView.Ride -> Row(verticalAlignment = Alignment.CenterVertically) {
                            RouteBadge(leg.route?.shortName ?: "?", leg.route,
                                Modifier.clickable(enabled = leg.route != null && leg.hasPages) { leg.route?.let { nav.open(Screen.Route(it.gtfsId)) } })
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
                // Only for a trip that's about to start: not one planned for later.
                if (o.rides > 0 && leaveIn < 60) ShareTripButton(TripAbout.of(o, destinationName))
            } else {
                Text("Tap for step-by-step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Plans from the current location; used by the Saved tab. */
fun planTo(nav: Navigator, to: LatLon, label: String) = nav.open(Screen.Plan(to, label))

/** Saves a place found by search or on the map into Saved places. */
fun savePlace(label: String, at: LatLon, name: String = label.substringBefore(",").ifBlank { label }) =
    AppState.prefs.addPlace(SavedPlace(newId(), name.trim().take(40), at.lat, at.lon, if (label == JourneyPoint.MAP_SPOT) "" else label))
