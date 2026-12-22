package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.StopInfo
import ie.getmehome.data.TransitMode
import ie.getmehome.data.TransitRepository
import kotlinx.coroutines.delay

/** Find a route or a stop by name or number. */
@Composable
fun SearchTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val version by AppState.repo.version.collectAsState()
    var query by remember { mutableStateOf("") }
    var mode by remember(city) { mutableStateOf<TransitMode?>(null) }
    var routes by remember { mutableStateOf<List<RouteInfo>>(emptyList()) }
    var stops by remember { mutableStateOf<List<StopInfo>>(emptyList()) }

    LaunchedEffect(query, mode, city, version) {
        delay(250) // wait until typing pauses
        routes = AppState.repo.searchRoutes(query, mode).sortedWith(TransitRepository.routeOrder).take(60)
        stops = if (mode == null) AppState.repo.searchStops(query).take(30) else emptyList()
    }

    Column(Modifier.fillMaxSize()) {
        TitleBar("Search ${city.label}")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("${city.routeHint}, or a stop") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        Row(Modifier.padding(horizontal = 12.dp)) {
            city.modes.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { mode = if (mode == m) null else m },
                    label = { Text(city.modeLabel(m)) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        ErrorBanner()
        LazyColumn(Modifier.fillMaxSize()) {
            if (routes.isNotEmpty()) item { SectionTitle("Routes") }
            items(routes, key = { "r" + it.gtfsId }) { r ->
                Row(
                    Modifier.fillMaxWidth().clickable { nav.open(Screen.Route(r.gtfsId)) }.padding(16.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RouteBadge(r.shortName, r)
                    Spacer(Modifier.width(12.dp))
                    Text(r.longName.ifBlank { r.agency }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
            }
            if (stops.isNotEmpty()) item { SectionTitle("Stops") }
            items(stops, key = { "s" + it.gtfsId }) { s ->
                Column(Modifier.fillMaxWidth().clickable { nav.open(Screen.Stop(s.gtfsId)) }.padding(16.dp, 10.dp)) {
                    Text(s.name)
                    if (s.code.isNotBlank()) {
                        Text("Stop ${s.code}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
