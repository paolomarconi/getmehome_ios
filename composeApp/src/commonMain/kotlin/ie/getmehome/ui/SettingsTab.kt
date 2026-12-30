package ie.getmehome.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.AppConfig
import ie.getmehome.data.AppInvite
import ie.getmehome.data.City
import ie.getmehome.data.CityFares
import ie.getmehome.data.FareCategory
import ie.getmehome.data.Prefs
import ie.getmehome.platform.deviceDetails
import ie.getmehome.platform.openUrl
import ie.getmehome.platform.shareText
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.launch

@Composable
fun SettingsTab() {
    val city by AppState.prefs.activeCity.collectAsState()
    val fare by AppState.prefs.fareCategory.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ShareAppCard()
            CityCard()
            FaresCard(city, fare)
            FeedbackCard(city)
            TipCard()
            ExpandingCard("About") {
                Text("Get Me Home! ${AppConfig.VERSION} for iPhone", style = MaterialTheme.typography.bodyMedium)
                Text(city.dataCredit, style = MaterialTheme.typography.bodySmall)
                city.dataLink?.let { (label, url) -> TextButton(onClick = { openUrl(url) }) { Text(label) } }
                Text("Walking directions: © OpenStreetMap contributors.", style = MaterialTheme.typography.bodySmall)
                if (AppState.stadia.isAvailable) {
                    Text("Cycling routes and walks with preferences: © Stadia Maps and its data sources " +
                        "(stadiamaps.com/attribution).", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "No account, no ads. To find stops and plan journeys, the Get Me Home! server receives the map " +
                        "area you're looking at, the stops and routes you search for, and the start and end of each journey you plan. " +
                        "London journeys are passed to Transport for London to plan." +
                        if (AppState.stadia.isAvailable) " Stadia Maps receives the start and end of a cycling route, a walk " +
                            "with preferences or a walk in London when you open one." else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Get Me Home! is independent and not affiliated with any of these organisations.",
                    style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { openUrl(AppConfig.PRIVACY_URL) }) { Text("Privacy policy") }
                    TextButton(onClick = { openUrl(AppConfig.WEBSITE_URL) }) { Text("Website") }
                }
            }
        }
    }
}

/** Active city, from a dropdown: "Nearest city" (picked from your location each time the app opens) or a fixed city. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityCard() {
    val scope = rememberCoroutineScope()
    val pref by AppState.prefs.cityPreference.collectAsState()
    val active by AppState.prefs.activeCity.collectAsState()
    InfoCard("Active city") {
        Text("Showing ${active.label} now.", style = MaterialTheme.typography.bodyMedium)
        var menuOpen by remember { mutableStateOf(false) }
        val chosen = City.entries.firstOrNull { it.id == pref }
        ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
            OutlinedTextField(
                value = chosen?.label ?: "Nearest city",
                onValueChange = {},
                readOnly = true,
                label = { Text("City") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuOpen) },
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Nearest city") },
                    onClick = {
                        menuOpen = false
                        AppState.prefs.setCityPreference(Prefs.CITY_AUTO)
                        scope.launch { AppState.chooseCityAtLaunch() }
                    },
                )
                HorizontalDivider()
                City.entries.forEach { c ->
                    DropdownMenuItem(
                        text = { Text(c.label) },
                        onClick = {
                            menuOpen = false
                            AppState.prefs.setCityPreference(c.id)
                            AppState.setCity(c)
                        },
                    )
                }
            }
        }
        if (chosen == null) {
            Text("Picked from your location each time the app opens", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Share the app": sends the App Store link through the phone's own share sheet. First on the page and in colour, to stand out. */
@Composable
private fun ShareAppCard() {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Share the app", style = MaterialTheme.typography.titleMedium)
            Text("Know someone who'd find Get Me Home! useful? Send them a link to download it.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { shareText(AppInvite.message, AppInvite.SUBJECT) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                Text("Share the app", Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** "Send feedback": opens the user's own email app with a message started; nothing is sent until they send it. */
@Composable
private fun FeedbackCard(city: City) {
    InfoCard("Send feedback") {
        Text("Found a problem, or have an idea? Tell me about it by email.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = {
            val body = "\n\n\n---\nThese details help find problems. Delete them if you like.\n" +
                "App ${AppConfig.VERSION} · ${city.label}\n$deviceDetails"
            openUrl("mailto:${AppConfig.FEEDBACK_EMAIL}?subject=${"Get Me Home! feedback".encodeURLParameter()}" +
                "&body=${body.encodeURLParameter()}")
        }) { Text("Send feedback") }
        SelectionContainer {
            Text("Or write to ${AppConfig.FEEDBACK_EMAIL}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The active city's fares, as on Android. */
@Composable
private fun FaresCard(city: City, fare: FareCategory) {
    val sheet = CityFares.forCity(city)
    InfoCard("Fares in ${city.label}") {
        Text(sheet.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (sheet.hasCategories) {
            Text("Your fare type", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FareCategory.entries.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = fare == c, onClick = { AppState.prefs.setFareCategory(c) })
                    Text(c.label)
                }
            }
        }
        sheet.rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (sheet.hasCategories) row.forCategory(fare) else row.adult,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
        sheet.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        if (city == City.LONDON) {
            Text("Journey plans use these fares for buses and trams, and TfL's own prices for the Tube and trains.",
                style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { openUrl(sheet.sourceUrl) }) { Text("All fares: ${sheet.source}") }
    }
}
