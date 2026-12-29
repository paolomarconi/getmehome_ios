package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.SharedTrip
import ie.getmehome.data.Time
import ie.getmehome.data.TransitRepository
import ie.getmehome.data.TripAbout
import ie.getmehome.data.TripSharing
import ie.getmehome.platform.shareText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Share my trip" on a journey. While a trip is being shared it sends the same link again instead. */
@Composable
fun ShareTripButton(about: TripAbout, modifier: Modifier = Modifier) = ShareTrip(about) { active, onClick ->
    OutlinedButton(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Icon(TripIcon, null, Modifier.size(20.dp))
        Text(if (active) "  Send the trip link again" else "  Share my trip")
    }
}

/** The same, as a small round button above the map's "my location". */
@Composable
fun ShareTripMapButton(about: TripAbout, modifier: Modifier = Modifier) = ShareTrip(about) { active, onClick ->
    SmallFloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(TripIcon, if (active) "Send the trip link again" else "Share my trip")
    }
}

@Composable
private fun ShareTrip(about: TripAbout, button: @Composable (active: Boolean, onClick: () -> Unit) -> Unit) {
    val trip by AppState.tripSharing.trip.collectAsState()
    var asking by remember { mutableStateOf(false) }
    button(trip != null) { trip?.let { sendTripLink(it) } ?: run { asking = true } }
    if (asking) ShareTripPanel(about, onDismiss = { asking = false })
}

/** Slides up before the phone's own share sheet: where to, on what, and for how long. All of it can be skipped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareTripPanel(about: TripAbout, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var minutes by remember { mutableIntStateOf(TripSharing.suggestedMinutes(about.due)) }
    // A planned journey to an unnamed spot isn't necessarily home, so only then does it start empty.
    var destination by remember { mutableStateOf(about.to?.let { if (it == "home") "Home" else it } ?: if (about.due == null) "Home" else "") }
    var title by remember { mutableStateOf(about.title) }
    var nearby by remember { mutableStateOf<List<RouteInfo>?>(null) }
    var name by remember { mutableStateOf(AppState.prefs.tripName) }
    var starting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        nearby = startHere(AppState.prefs.activeCity.value)?.let { AppState.repo.routesNear(it) }.orEmpty()
    }

    fun start() {
        starting = true
        problem = null
        AppState.prefs.tripName = name
        scope.launch {
            try {
                // Asks for location the first time.
                val here = startHere(AppState.prefs.activeCity.value)
                if (here == null) { problem = NO_LOCATION; starting = false; return@launch }
                val trip = AppState.tripSharing.start(minutes, about.with(title, destination), here)
                if (sendTripLink(trip)) {
                    onDismiss()
                } else {
                    // Without the link nobody can follow, so don't go on sending the position.
                    AppState.tripSharing.end(arrived = false)
                    problem = "Couldn't open the share options, so your trip isn't being shared. Try again."
                    starting = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't start sharing: ${e.message ?: "check your connection"}"
                starting = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.imePadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(TripIcon, null)
                Text("Share my trip", style = MaterialTheme.typography.titleLarge)
            }
            Text("Send someone a link to follow you on a map. They don't need the app.")
            NameField(name, { name = it }, enabled = !starting)
            DestinationField(destination, { destination = it }, enabled = !starting)
            RoutePicker(title, { title = it }, enabled = !starting, nearby, onFindNearby = null)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TripSharing.MINUTES.forEach { m ->
                    FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text("$m minutes") }, enabled = !starting)
                }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(enabled = !starting, modifier = Modifier.fillMaxWidth(), onClick = { start() }) { Text(if (starting) "Starting…" else "Choose who to send it to") }
            Text(
                "Your message says your name, the destination and the route above, and anyone with the link sees the last two with your " +
                    "position. Sharing stops by itself, and you can stop it at any time. Your position is encrypted, so we can't see it.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("This isn't an emergency service. If you're in danger, call 112 or 999.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Goes in the title of the email or post, and is kept on this phone for next time. */
@Composable
private fun NameField(value: String, onChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(40)) },
        enabled = enabled,
        singleLine = true,
        label = { Text("Your name (optional)") },
        placeholder = { Text("So they know who it's from") },
        trailingIcon = { if (value.isNotEmpty() && enabled) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Clear name") } },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "Where are you going?", filled in with Home unless a planned journey says otherwise. */
@Composable
private fun DestinationField(value: String, onChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(80)) },
        enabled = enabled,
        singleLine = true,
        label = { Text("Destination (optional)") },
        placeholder = { Text("Where are you going?") },
        trailingIcon = { if (value.isNotEmpty() && enabled) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Clear destination") } },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The bus, tram or train they're on: one tap on a route that stops near here, or a search. [title] is what's chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutePicker(title: String?, onPick: (String?) -> Unit, enabled: Boolean, nearby: List<RouteInfo>?, onFindNearby: (() -> Unit)?) {
    val city by AppState.prefs.activeCity.collectAsState()
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<RouteInfo>?>(null) }
    LaunchedEffect(query) {
        found = null
        if (query.isBlank()) return@LaunchedEffect
        delay(200)  // wait until typing pauses
        found = AppState.repo.searchRoutes(query).sortedWith(TransitRepository.routeOrder)
            .sortedByDescending { it.shortName.equals(query.trim(), ignoreCase = true) }  // an exact match first
            .take(6)
    }
    fun pick(r: RouteInfo) { query = ""; onPick(TripAbout.rideName(r)) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Route (optional)", style = MaterialTheme.typography.titleSmall)
        if (title != null) {
            InputChip(
                selected = true, enabled = enabled, onClick = { onPick(null) },
                label = { Text(title.replaceFirstChar { it.uppercase() }) },
                trailingIcon = { Icon(Icons.Filled.Clear, "Remove route", Modifier.size(18.dp)) },
            )
            return@Column
        }
        when {
            onFindNearby != null -> OutlinedButton(onClick = onFindNearby, enabled = enabled) { Text("Show routes near me") }
            nearby == null -> Text("Looking for routes near you…", style = MaterialTheme.typography.bodySmall)
            nearby.isEmpty() -> Text("No routes found near you. You can search below.", style = MaterialTheme.typography.bodySmall)
            else -> {
                Text("Near you now. Tap the one you're on:", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    nearby.forEach { r ->
                        Box(
                            Modifier.heightIn(min = 48.dp).clickable(enabled, onClickLabel = "Choose this route", role = Role.Button) { pick(r) },
                            contentAlignment = Alignment.Center,
                        ) { RouteBadge(r.shortName, r) }
                    }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(40) },
            enabled = enabled,
            singleLine = true,
            label = { Text("Search for a route") },
            placeholder = { Text(city.routeHint) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, "Clear search") } },
            modifier = Modifier.fillMaxWidth(),
        )
        found?.let { list ->
            if (list.isEmpty()) Text("No routes found.", style = MaterialTheme.typography.bodySmall)
            list.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled, role = Role.Button) { pick(r) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RouteBadge(r.shortName, r)
                    Text(r.longName.ifEmpty { "Route ${r.shortName}" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Shown on every screen while a trip is being shared, so it can't be forgotten and Stop is always in reach. */
@Composable
fun TripBanner() {
    val sharing = AppState.tripSharing
    val trip by sharing.trip.collectAsState()
    val reaching by sharing.reaching.collectAsState()
    val t = trip ?: return
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(TripIcon, null, Modifier.size(20.dp))
            Text(
                if (reaching) "Sharing your trip until ${Time.clock(t.endsAtHere)}" else "Sharing your trip: no connection, trying again",
                Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { sharing.end(arrived = true) }) { Text("I've arrived") }
            TextButton(onClick = { sharing.end(arrived = false) }) { Text("Stop") }
        }
    }
}

private fun sendTripLink(trip: SharedTrip): Boolean =
    shareText(trip.about.invitation(trip.link, Time.clock(trip.endsAtHere)), TripSharing.subject(AppState.prefs.tripName))
