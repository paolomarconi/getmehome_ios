import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    // iPhone (and the iPhone simulator on Apple-silicon Macs). Built into ComposeApp.framework, which the Xcode
    // project in iosApp/ links.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    // A desktop window on Windows/Linux/macOS running the same screens: for trying changes without a Mac.
    // gradlew :composeApp:run
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.material.icons.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.ktor.client.core)
            implementation(libs.multiplatform.settings)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.ktor.client.okhttp)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "ie.getmehome.resources"
    publicResClass = false
}

compose.desktop {
    application {
        mainClass = "ie.getmehome.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Get Me Home"
            packageVersion = "1.0.0"
        }
    }
}
