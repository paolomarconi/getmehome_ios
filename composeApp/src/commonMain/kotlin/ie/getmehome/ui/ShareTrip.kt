package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.SharedTrip
import ie.getmehome.data.Time
import ie.getmehome.data.TripAbout
import ie.getmehome.data.TripSharing
import ie.getmehome.platform.shareText
import kotlinx.coroutines.CancellationException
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
    if (asking) ShareTripDialog(about, onDismiss = { asking = false })
}

@Composable
private fun ShareTripDialog(about: TripAbout, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var minutes by remember { mutableIntStateOf(TripSharing.suggestedMinutes(about.due)) }
    var starting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun start() {
        starting = true
        problem = null
        scope.launch {
            try {
                // Asks for location the first time.
                val here = startHere(AppState.prefs.activeCity.value)
                if (here == null) { problem = NO_LOCATION; starting = false; return@launch }
                val trip = AppState.tripSharing.start(minutes, about, here)
                onDismiss()
                sendTripLink(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't start sharing: ${e.message ?: "check your connection"}"
                starting = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!starting) onDismiss() },
        icon = { Icon(TripIcon, null) },
        title = { Text("Share my trip") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Send someone a link to follow you on a map. They don't need the app.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TripSharing.MINUTES.forEach { m ->
                        FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text("$m minutes") }, enabled = !starting)
                    }
                }
                Text(
                    "Anyone with the link sees where you are" + listOfNotNull(
                        about.title?.let { "that you're taking $it" }, about.to?.let { if (it == "home") "that you're going home" else "that you're going to $it" },
                    ).joinToString("") { ", $it" } + ". It stops by itself, and you can stop it at any time. " +
                        "Your position is encrypted, so we can't see it.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("This isn't an emergency service. If you're in danger, call 112 or 999.", style = MaterialTheme.typography.bodySmall)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !starting, onClick = { start() }) { Text(if (starting) "Starting…" else "Choose who to send it to") }
        },
        dismissButton = { TextButton(enabled = !starting, onClick = onDismiss) { Text("Cancel") } },
    )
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

private fun sendTripLink(trip: SharedTrip) =
    shareText("Follow my trip on a map until ${Time.clock(trip.endsAtHere)}: ${trip.link}")
