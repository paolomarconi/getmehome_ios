package ie.getmehome

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/** Test window for Windows: the same screens as the iPhone app, phone-sized. Run with scripts\run-desktop.bat. */
fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Get Me Home! (iPhone app - desktop test)",
        state = rememberWindowState(width = 420.dp, height = 860.dp),
    ) { App() }
}
