package ie.getmehome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import ie.getmehome.data.LatLon
import ie.getmehome.data.RouteInfo
import ie.getmehome.ui.HomeTab
import ie.getmehome.ui.MapTab
import ie.getmehome.ui.PlanScreen
import ie.getmehome.ui.RouteScreen
import ie.getmehome.ui.SavedTab
import ie.getmehome.ui.SearchTab
import ie.getmehome.ui.SettingsTab
import ie.getmehome.ui.StopScreen

/** The colours of the Android app and the website. */
private val GetMeHomeColors = lightColorScheme(
    primary = Color(0xFF1E6FD9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7FB),
    onPrimaryContainer = Color(0xFF0B2F63),
    secondary = Color(0xFFFFB300),
    onSecondary = Color(0xFF2B1D00),
    secondaryContainer = Color(0xFFFFE8B0),
    onSecondaryContainer = Color(0xFF2B1D00),
)

enum class Tab(val label: String, val icon: ImageVector) {
    MAP("Map", Icons.Filled.Place),
    SEARCH("Search", Icons.Filled.Search),
    HOME("Get me home", Icons.Filled.Home),
    SAVED("Saved", Icons.Filled.Star),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/** Screens opened on top of a tab. */
sealed interface Screen {
    data class Stop(val stopId: String) : Screen
    data class Route(val routeId: String) : Screen
    data class Plan(val to: LatLon, val toLabel: String, val from: LatLon? = null, val fromLabel: String? = null) : Screen
}

/** Simple navigation: a tab, plus a stack of screens opened from it. */
class Navigator {
    var tab by mutableStateOf(Tab.MAP)
        private set
    val stack = mutableStateListOf<Screen>()

    /** The route whose live vehicles the map shows (set from a route screen). */
    var mapRoute by mutableStateOf<RouteInfo?>(null)

    fun selectTab(t: Tab) { tab = t; stack.clear() }
    fun open(s: Screen) { stack.add(s) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    fun showRouteOnMap(r: RouteInfo) { mapRoute = r; selectTab(Tab.MAP) }
}

@Composable
fun App() {
    val nav = androidx.compose.runtime.remember { Navigator() }
    LaunchedEffect(Unit) { AppState.chooseCityAtLaunch() }
    MaterialTheme(colorScheme = GetMeHomeColors) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = nav.tab == t,
                            onClick = { nav.selectTab(t) },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label, maxLines = 1) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (val top = nav.stack.lastOrNull()) {
                    is Screen.Stop -> StopScreen(top.stopId, nav)
                    is Screen.Route -> RouteScreen(top.routeId, nav)
                    is Screen.Plan -> PlanScreen(top, nav)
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
