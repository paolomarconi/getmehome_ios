package ie.getmehome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import ie.getmehome.data.City
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.SavedJourney
import ie.getmehome.ui.FitText
import ie.getmehome.ui.GetMeHomeTheme
import ie.getmehome.ui.HomeTab
import ie.getmehome.ui.JourneyEditor
import ie.getmehome.ui.JourneyScreen
import ie.getmehome.ui.MapIcon
import ie.getmehome.ui.MapTab
import ie.getmehome.ui.PlanScreen
import ie.getmehome.ui.RouteScreen
import ie.getmehome.ui.SavedTab
import ie.getmehome.ui.SearchTab
import ie.getmehome.ui.ServerErrorBanner
import ie.getmehome.ui.SettingsTab
import ie.getmehome.ui.StopScreen
import ie.getmehome.ui.TripBanner
import kotlinx.coroutines.delay

enum class Tab(val label: String, val icon: ImageVector) {
    SAVED("Saved", Icons.Filled.Star),
    MAP("Map", MapIcon),
    HOME("Get home", Icons.Filled.Home),
    SEARCH("Search", Icons.Filled.Search),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/** The tabs, in the Android app's order. The app opens on Saved, as it does there. */

/** Screens opened on top of a tab. */
sealed interface Screen {
    data class Stop(val stopId: String) : Screen
    data class Route(val routeId: String) : Screen
    /** Ways from here to a place, leaving now. [mapSpot]: a spot pressed on the map, named by its address once found. */
    data class Plan(val to: LatLon, val toLabel: String, val mapSpot: Boolean = false) : Screen
    /** Choosing a journey's ends, time and transport. */
    data class EditJourney(val journey: SavedJourney) : Screen
    /** Ways to make a planned journey, saved or not. */
    data class Journey(val journey: SavedJourney) : Screen
}

/** Simple navigation: a tab, plus a stack of screens opened from it. */
class Navigator {
    var tab by mutableStateOf(Tab.SAVED)
        private set
    val stack = mutableStateListOf<Screen>()

    /** The route whose live vehicles the map shows (set from a route screen). */
    var mapRoute by mutableStateOf<RouteInfo?>(null)
        private set
    /** Set when a route is chosen, until the map has moved to show all of it. */
    var fitMapRoute by mutableStateOf(false)

    fun chooseMapRoute(r: RouteInfo?) { mapRoute = r; fitMapRoute = r != null }

    /** Where the map was last looking, so it opens there again. */
    var mapView: Pair<City, MapBox>? = null

    fun lastMapBox(city: City): MapBox? = mapView?.takeIf { it.first == city }?.second

    fun selectTab(t: Tab) { tab = t; stack.clear() }
    fun open(s: Screen) { stack.add(s) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    /** Shows the ways to make [j], in place of any screens already open on it. */
    fun planJourney(j: SavedJourney) { closeJourney(j.id); open(Screen.Journey(j)) }

    fun closeJourney(id: String) {
        stack.removeAll { (it is Screen.Journey && it.journey.id == id) || (it is Screen.EditJourney && it.journey.id == id) }
    }

    fun showRouteOnMap(r: RouteInfo) { chooseMapRoute(r); selectTab(Tab.MAP) }
}

@Composable
fun App() {
    val nav = androidx.compose.runtime.remember { Navigator() }
    LaunchedEffect(Unit) { AppState.tripSharing.resume() }
    LaunchedEffect(Unit) { AppState.chooseCityAtLaunch() }
    // Service announcements for the whole city, every five minutes while the app is open (and on a refresh or new city).
    val version by AppState.repo.version.collectAsState()
    LaunchedEffect(version) {
        while (true) {
            AppState.repo.loadAnnouncements()
            delay(300_000)
        }
    }
    GetMeHomeTheme {
        Scaffold(
            bottomBar = {
                // Material's bar already leaves room under its labels, so only part of the iPhone's
                // home-bar inset is added: the whole inset left a tall empty band.
                val homeBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                NavigationBar(windowInsets = WindowInsets(bottom = minOf(homeBar, 14.dp))) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = nav.tab == t,
                            onClick = { nav.selectTab(t) },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { FitText(t.label) },
                        )
                    }
                }
            },
        ) { padding ->
            // imePadding: the keyboard shrinks the page instead of covering address suggestions.
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
              TripBanner()
              ServerErrorBanner()
              Box(Modifier.fillMaxWidth().weight(1f)) {
                when (val top = nav.stack.lastOrNull()) {
                    is Screen.Stop -> StopScreen(top.stopId, nav)
                    is Screen.Route -> RouteScreen(top.routeId, nav)
                    is Screen.Plan -> PlanScreen(top, nav)
                    is Screen.EditJourney -> key(top) { JourneyEditor(top.journey, nav) }
                    is Screen.Journey -> key(top) { JourneyScreen(top.journey, nav) }
                    null -> when (nav.tab) {
                        Tab.MAP -> MapTab(nav)
                        Tab.SEARCH -> SearchTab(nav)
                        Tab.HOME -> HomeTab(nav)
                        Tab.SAVED -> SavedTab(nav)
                        Tab.SETTINGS -> SettingsTab()
                    }
                }
              }
            }
        }
    }
}
