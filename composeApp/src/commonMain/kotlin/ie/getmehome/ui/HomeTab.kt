package ie.getmehome.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.City
import ie.getmehome.data.HomePlace
import ie.getmehome.data.LatLon
import ie.getmehome.data.SavedPlace
import ie.getmehome.data.Time
import ie.getmehome.platform.currentLocation
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** "Get me home": set home once, then one tap plans the way there from wherever you are. */
@Composable
fun HomeTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val home by AppState.prefs.home.collectAsState()
    val scope = rememberCoroutineScope()
    var editingHome by remember(city) { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    // Finding the location can take 15 seconds. Home chosen meanwhile (or another city) wins: the late fix must not replace it.
    var locating by remember { mutableStateOf<Job?>(null) }
    fun stopLocating() { locating?.cancel(); locating = null; message = null }
    LaunchedEffect(city) { stopLocating() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(10.dp))
            Text("Get Me Home!", style = MaterialTheme.typography.headlineSmall)
        }
        if (!city.hasJourneyPlanner) {
            Hint("Journey planning isn't available in ${city.label} yet. It works in ${City.plannerCities("and")}.")
            return@Column
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val h = home
            if (h != null && !editingHome) {
                Button(
                    onClick = { nav.open(Screen.Plan(LatLon(h.lat, h.lon), h.label)) },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                ) {
                    Icon(Icons.Filled.Home, contentDescription = null)
                    Text("  Get me home", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text("Home: ${h.label}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { editingHome = true }) { Text("Change home") }
            } else {
                InfoCard(if (h == null) "Set your home in ${city.label}" else "Change home") {
                    Text("Saved on this phone only. Used to plan the way home from wherever you are.",
                        style = MaterialTheme.typography.bodySmall)
                    PlaceSearch("Home address", onPick = {
                        stopLocating()
                        AppState.prefs.setHome(HomePlace(it.lat, it.lon, it.label))
                        editingHome = false
                    })
                    OutlinedButton(enabled = locating == null, onClick = {
                        message = null
                        locating = scope.launch {
                            val here = currentLocation()
                            locating = null
                            if (here == null) message = "Location isn't available - allow it for Get Me Home! in Settings."
                            else {
                                AppState.prefs.setHome(HomePlace(here.lat, here.lon, "Home"))
                                editingHome = false
                            }
                        }
                    }) { Text(if (locating == null) "I'm at home now - use my location" else "Finding your location…") }
                    if (h != null) TextButton(onClick = { stopLocating(); editingHome = false }) { Text("Cancel") }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            InfoCard("Get me somewhere else") {
                PlaceSearch("Where to?", onPick = { p ->
                    nav.open(Screen.Plan(LatLon(p.lat, p.lon), p.label))
                })
            }

            val places by AppState.prefs.places.collectAsState()
            if (places.isNotEmpty()) {
                InfoCard("Saved places") {
                    places.forEach { p ->
                        Row {
                            TextButton(onClick = { nav.open(Screen.Plan(LatLon(p.lat, p.lon), p.name)) }) { Text(p.name) }
                        }
                    }
                }
            }
            Text(
                "Plans use the timetable and live data at ${Time.clock(Time.nowEpoch())}. Fares are estimates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

/** Saves a place found by search into Saved places. */
fun savePlace(label: String, at: LatLon) {
    val name = label.substringBefore(",").ifBlank { label }.take(40)
    AppState.prefs.addPlace(SavedPlace("p${Time.nowEpoch()}", name, at.lat, at.lon, label))
}
