package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.theme.Palettes
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfigTest {
    @Test fun theDefaultLookIsTheAndroidLightTheme() {
        val config = DesktopConfig()
        assertEquals(AppSettings.Theme.Light, config.mode)
        assertEquals("typosaurus", config.app.palette)
        // even when the computer is in dark mode, the default stays light
        val theme = overlayTheme(config, systemDark = true)
        assertFalse(theme.dark)
        val light = Palettes.find("typosaurus").light
        assertEquals(light.background, theme.background.value.toLong() shr 32 and 0xFFFFFFFFL or 0xFF000000L)
    }

    @Test fun darkAndSystemCanStillBeChosen() {
        assertTrue(overlayTheme(DesktopConfig(mode = AppSettings.Theme.Dark), systemDark = false).dark)
        assertTrue(overlayTheme(DesktopConfig(mode = AppSettings.Theme.System), systemDark = true).dark)
        assertFalse(overlayTheme(DesktopConfig(mode = AppSettings.Theme.System), systemDark = false).dark)
    }

    @Test fun aFreshInstallStartsLightAndAnOldFileWithoutTheSettingToo() {
        val dir = Files.createTempDirectory("typosaurus-config").toFile()
        assertEquals(AppSettings.Theme.Light, ConfigStore(dir).config.value.mode)
        dir.resolve("settings.json").writeText("""{"app":{"consentGiven":true}}""") // written before the setting existed
        assertEquals(AppSettings.Theme.Light, ConfigStore(dir).config.value.mode)
    }

    @Test fun theChoiceIsRemembered() {
        val dir = Files.createTempDirectory("typosaurus-config").toFile()
        ConfigStore(dir).update { it.copy(mode = AppSettings.Theme.Dark) }
        assertEquals(AppSettings.Theme.Dark, ConfigStore(dir).config.value.mode)
    }

    @Test fun theAndroidAppKeepsFollowingThePhone() {
        // the shared settings object is untouched: the desktop's default lives in DesktopConfig only
        assertEquals(AppSettings.Theme.System, AppSettings().theme)
    }
}
