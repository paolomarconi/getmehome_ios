package ie.getmehome.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment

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

/** Find a route or a stop by name or number, laid out as on Android: a search box, then Routes and Stops tabs. */
@Composable
fun SearchTab(nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    val version by AppState.repo.version.collectAsState()
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var mode by remember(city) { mutableStateOf<TransitMode?>(null) }
    var routes by remember { mutableStateOf<List<RouteInfo>>(emptyList()) }
    var stops by remember { mutableStateOf<List<StopInfo>>(emptyList()) }

    // A stop number goes straight to the Stops tab.
    LaunchedEffect(query) { if (query.length >= 3 && query.all { it.isDigit() }) tab = 1 }
    LaunchedEffect(query, tab, mode, city, version) {
        delay(200) // wait until typing pauses
        if (tab == 0) routes = AppState.repo.searchRoutes(query, mode).sortedWith(TransitRepository.routeOrder)
        else stops = AppState.repo.searchStops(query)
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text(if (tab == 1) "Stop, station or stop number" else city.routeHint) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Clear") }
            },
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Routes") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Stops & stations") })
        }
        if (tab == 0) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(selected = mode == null, onClick = { mode = null }, label = { Text("All") })
                city.modes.forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(city.modeLabel(m)) })
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (tab == 0) {
                items(routes, key = { it.gtfsId }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.open(Screen.Route(r.gtfsId)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RouteBadge(r.shortName, r)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.longName.ifEmpty { "Route ${r.shortName}" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(r.agency, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
            } else {
                if (stops.isEmpty()) {
                    item {
                        Text(
                            if (query.length < 2) "Type at least two letters, or a stop number." else "No stops found.",
                            Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(stops, key = { it.gtfsId }) { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.open(Screen.Stop(s.gtfsId)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name)
                            if (s.code.isNotEmpty()) {
                                Text("Stop ${s.code}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
