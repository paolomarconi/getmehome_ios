package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.LatLon
import ie.getmehome.data.Place
import ie.getmehome.platform.platformName
import ie.getmehome.platform.searchPlaces
import kotlinx.coroutines.delay

/**
 * A box to type an address or place, with matches underneath (Apple Maps search, near the active city).
 * [onTyping] says whether something is typed, for pages that make room for the matches.
 */
@Composable
fun PlaceSearch(label: String, onPick: (Place) -> Unit, modifier: Modifier = Modifier, onTyping: (Boolean) -> Unit = {}) {
    val city by AppState.prefs.activeCity.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }

    LaunchedEffect(query, city) {
        if (query.trim().length < 3) { results = emptyList(); searched = false; return@LaunchedEffect }
        delay(400)
        results = searchPlaces(query.trim(), LatLon(city.lat, city.lon)).take(8)
        searched = true
    }

    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; onTyping(it.isNotBlank()) },
            singleLine = true,
            label = { Text(label) },
            placeholder = { Text("Address, place or Eircode") },
            modifier = Modifier.fillMaxWidth(),
        )
        results.forEach { p ->
            Text(
                p.label,
                Modifier.fillMaxWidth().clickable { onPick(p); query = ""; results = emptyList(); onTyping(false) }.padding(8.dp, 10.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider()
        }
        if (searched && results.isEmpty()) {
            Text(
                if (platformName == "desktop") "Place search works on iPhone (Apple Maps). On the desktop, pick a saved place."
                else "Nothing found - try adding the area, e.g. \"Rathmines, Dublin\".",
                Modifier.padding(8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
