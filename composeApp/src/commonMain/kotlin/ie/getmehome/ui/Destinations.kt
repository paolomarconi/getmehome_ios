package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.LatLon
import ie.getmehome.data.Place
import ie.getmehome.platform.currentLocation
import ie.getmehome.platform.describePlace
import kotlinx.coroutines.launch

/** Save a destination: name it, then say where it is (an address, where the phone is now, or [spot], chosen on the map). */
@Composable
fun AddDestinationDialog(onDismiss: () -> Unit, spot: LatLon? = null) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(spot?.let { Place(JourneyPoint.MAP_SPOT, it.lat, it.lon) }) }
    var typing by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    // A spot is shown and saved with its street address, when one can be found.
    LaunchedEffect(chosen) {
        val c = chosen?.takeIf { it.label == JourneyPoint.MAP_SPOT } ?: return@LaunchedEffect
        describePlace(LatLon(c.lat, c.lon))?.let { chosen = c.copy(label = it) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New destination") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name, e.g. Work or Gran's") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                val c = chosen
                if (c != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { chosen = null; typing = false }) { Text("Change") }
                    }
                } else {
                    PlaceSearch("Where is it?", onPick = {
                        chosen = it
                        if (name.isBlank()) name = it.label.substringBefore(",").take(40)
                    }, onTyping = { typing = it })
                    if (!typing) {
                        OutlinedButton(enabled = !locating, modifier = Modifier.fillMaxWidth(), onClick = {
                            scope.launch {
                                locating = true
                                message = null
                                val here = currentLocation()
                                locating = false
                                if (here == null) message = "Location isn't available - allow it for Get Me Home! in Settings."
                                else if (chosen == null) chosen = Place(JourneyPoint.MAP_SPOT, here.lat, here.lon)
                            }
                        }) { Text(if (locating) "Finding your location…" else "I'm there now") }
                        FinePrint("Tip: you can also hold a finger on the Map and choose \"Save as destination\".")
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && chosen != null, onClick = {
                chosen?.let { savePlace(it.label, LatLon(it.lat, it.lon), name) }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
