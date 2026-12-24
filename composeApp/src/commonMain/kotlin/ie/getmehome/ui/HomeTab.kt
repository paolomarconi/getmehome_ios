package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.City
import ie.getmehome.data.HomePlace
import ie.getmehome.data.LatLon
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.TimeMode
import ie.getmehome.platform.currentLocation
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** "Get me home": once home is set, opening the tab plans the way there from wherever you are. */
@Composable
fun HomeTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val home by AppState.prefs.home.collectAsState()
    var editingHome by remember(city) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val h = home

    if (h == null || editingHome || !city.hasJourneyPlanner) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeTitle(onRefresh = null)
            if (!city.hasJourneyPlanner) {
                Hint("Journey planning isn't available in ${city.label} yet. It works in ${City.plannerCities("and")}.")
                return@Column
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeSetup(city, h, onDone = { editingHome = false })
                SomewhereElse(nav)
            }
        }
        return
    }
    PlanFromHere(LatLon(h.lat, h.lon), "home", toHome = true, nav, refresh, onRefresh = { refresh++ }) {
        item { HomeTitle(onRefresh = { refresh++ }) }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("To: ${h.label.substringBefore(",")}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { editingHome = true }) { Text("Change home") }
            }
            SomewhereElse(nav, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }
}

@Composable
private fun HomeTitle(onRefresh: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Text("Get Me Home!", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        if (onRefresh != null) IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, contentDescription = "Plan again") }
    }
}

@Composable
private fun SomewhereElse(nav: Navigator, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = { nav.open(Screen.EditJourney(SavedJourney(timeMode = TimeMode.NOW))) }, modifier = modifier.fillMaxWidth()) {
        Icon(DirectionsIcon, contentDescription = null, Modifier.size(18.dp))
        Text("  Get me somewhere else")
    }
}

/** Sets or changes home: an address, or where the phone is now. */
@Composable
private fun HomeSetup(city: City, home: HomePlace?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    // Finding the location can take 15 seconds. Home chosen meanwhile (or another city) wins: the late fix must not replace it.
    var locating by remember { mutableStateOf<Job?>(null) }
    fun stopLocating() { locating?.cancel(); locating = null; message = null }
    LaunchedEffect(city) { stopLocating() }

    InfoCard(if (home == null) "Set your home in ${city.label}" else "Change home") {
        Text("Saved on this phone only. Used to plan the way home from wherever you are.",
            style = MaterialTheme.typography.bodySmall)
        PlaceSearch("Home address", onPick = {
            stopLocating()
            AppState.prefs.setHome(HomePlace(it.lat, it.lon, it.label))
            onDone()
        })
        OutlinedButton(enabled = locating == null, onClick = {
            message = null
            locating = scope.launch {
                val here = currentLocation()
                locating = null
                if (here == null) message = "Location isn't available - allow it for Get Me Home! in Settings."
                else {
                    AppState.prefs.setHome(HomePlace(here.lat, here.lon, "Home"))
                    onDone()
                }
            }
        }) { Text(if (locating == null) "I'm at home now - use my location" else "Finding your location…") }
        Text("Tip: you can also hold a finger on the Map to set home there.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (home != null) TextButton(onClick = { stopLocating(); onDone() }) { Text("Cancel") }
    }
}
