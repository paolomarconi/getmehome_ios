package ie.getmehome.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.LatLon
import ie.getmehome.data.StopInfo
import org.jetbrains.compose.resources.painterResource

/** Favourite stops and saved places in the active city, over the city's artwork. */
@Composable
fun SavedTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val favIds by AppState.prefs.favStops.collectAsState()
    val places by AppState.prefs.places.collectAsState()
    var stops by remember(favIds, city) { mutableStateOf<List<StopInfo>>(emptyList()) }
    LaunchedEffect(favIds, city) { stops = favIds.mapNotNull { AppState.repo.stop(it) } }

    Box(Modifier.fillMaxSize()) {
        Image(
            painterResource(city.backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.12f),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item { TitleBar("Saved in ${city.label}") }
            item { SectionTitle("Places") }
            if (places.isEmpty()) {
                item { Hint("Plan a journey to somewhere and tap the star to save it here.") }
            }
            items(places, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { planTo(nav, LatLon(p.lat, p.lon), p.name) }.padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                        Text(p.address, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { AppState.prefs.removePlace(p.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove ${p.name}")
                    }
                }
                HorizontalDivider()
            }
            item { SectionTitle("Stops") }
            if (favIds.isEmpty()) {
                item { Hint("Open a stop and tap the star to keep it here, with its next departures one tap away.") }
            }
            items(stops, key = { it.gtfsId }) { s ->
                Column(Modifier.fillMaxWidth().clickable { nav.open(Screen.Stop(s.gtfsId)) }.padding(16.dp, 12.dp)) {
                    Text(s.name, style = MaterialTheme.typography.bodyLarge)
                    if (s.code.isNotBlank()) Text("Stop ${s.code}", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
            item {
                Text(
                    "Artwork: ${city.landmark}",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
