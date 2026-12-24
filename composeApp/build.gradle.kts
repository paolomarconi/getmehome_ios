import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

// Stadia Maps key, for cycling routes and walking preferences: stadiaKey=... in local/stadia.properties (never
// committed; the same file as the Android project), or -PstadiaKey=... Without one the app builds and hides them.
val stadiaKeyFile = rootProject.layout.projectDirectory.file("local/stadia.properties")
val stadiaKey: Provider<String> = providers.gradleProperty("stadiaKey")
    .orElse(providers.fileContents(stadiaKeyFile).asText.map { text ->
        Properties().apply { load(text.reader()) }.getProperty("stadiaKey", "")
    })
    .orElse("")
    .map { it.trim() }

abstract class WriteStadiaKey : DefaultTask() {
    @get:Input abstract val key: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun write() {
        require(key.get().all { it.isLetterOrDigit() || it == '-' || it == '_' }) { "The Stadia Maps key has unexpected characters" }
        outputDir.file("ie/getmehome/StadiaKey.kt").get().asFile.apply { parentFile.mkdirs() }.writeText(
            "package ie.getmehome\n\ninternal object StadiaKey {\n    const val VALUE = \"${key.get()}\"\n}\n",
        )
    }
}

val writeStadiaKey by tasks.registering(WriteStadiaKey::class) {
    key.set(stadiaKey)
    outputDir.set(layout.buildDirectory.dir("generated/stadiaKey"))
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
        commonMain { kotlin.srcDir(writeStadiaKey) }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.multiplatform.settings.test)
        }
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
