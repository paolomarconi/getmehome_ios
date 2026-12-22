package ie.getmehome

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Called from Swift (iosApp/iosApp/ContentView.swift): the whole app is this one Compose screen. */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }
