import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// -PallPlatforms=true bundles the native libraries of every OS, so one jar built anywhere runs on Mac, Windows and Linux.
val allPlatforms = providers.gradleProperty("allPlatforms").orNull == "true"

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    if (allPlatforms) {
        implementation(compose.desktop.macos_arm64)
        implementation(compose.desktop.macos_x64)
        implementation(compose.desktop.windows_x64)
        implementation(compose.desktop.linux_x64)
    }
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.jnativehook)
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

compose.desktop {
    application {
        mainClass = "com.example.aikeyboard.desktop.MainKt"
        // Menu-bar app: no Dock icon while running from Gradle either.
        jvmArgs += listOf("-Dapple.awt.UIElement=true")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "Typosaurus Voice"
            packageVersion = "1.3.0"
            // resources/windows/whisper (whisper.cpp server + Whisper base model) is filled by scripts/fetch-whisper.sh
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            description = "Hold a hotkey and speak: Typosaurus types polished text into any app."
            windows {
                menuGroup = "Typosaurus"   // Start menu folder
                shortcut = true            // desktop shortcut
                dirChooser = true
                perUserInstall = true      // no administrator rights needed
                upgradeUuid = "6f3b7a4e-5c1d-4d8a-9a52-3e0c9b1f7d24" // lets a newer installer replace an older one
            }
            macOS {
                bundleID = "com.example.aikeyboard.desktop"
                // Menu-bar only app: no Dock icon.
                infoPlist {
                    extraKeysRawXml = """
                        <key>LSUIElement</key><true/>
                        <key>NSMicrophoneUsageDescription</key><string>Typosaurus listens while you hold the dictation hotkey.</string>
                    """.trimIndent()
                }
            }
        }
    }
}
