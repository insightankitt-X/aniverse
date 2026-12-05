package app.aniverse.local

import androidx.datastore.preferences.core.mutablePreferencesOf
import app.aniverse.local.data.prefs.SettingsCodec
import app.aniverse.local.domain.model.PlayerQualityMode
import app.aniverse.local.domain.model.PreferredAudio
import app.aniverse.local.domain.model.Settings
import app.aniverse.local.domain.model.SubtitleSize
import app.aniverse.local.domain.model.ThemeMode
import app.aniverse.local.domain.model.ThemePalette
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCodecTest {

    @Test
    fun defaultsKeepExistingInstallsUnchanged() {
        val decoded = SettingsCodec.decode(mutablePreferencesOf())
        assertEquals(Settings(), decoded)
        assertEquals(PreferredAudio.ASK, decoded.preferredAudio)
        assertEquals(true, decoded.autoSubtitleWhenForeign)
    }

    @Test
    fun everyFieldSurvivesARoundTrip() {
        val original = Settings(
            themeMode = ThemeMode.DARK,
            themePalette = ThemePalette.OCEAN,
            accentArgb = 0xFF123456,
            pureBlack = true,
            dynamicColor = false,
            reduceMotion = true,
            language = "en",
            updateIntervalHours = 24,
            wifiOnlyUpdates = false,
            playerQualityMode = PlayerQualityMode.MANUAL,
            playerPreferredQuality = "1080p",
            playerSpeed = 1.25f,
            preferredAudio = PreferredAudio.DUB,
            preferredSubtitleLanguage = "en",
            autoSubtitleWhenForeign = false,
            subtitleSize = SubtitleSize.LARGE,
            subtitleBackground = false,
            downloadTreeUri = "content://tree/1",
            downloadParallelLimit = 3,
            downloadWifiOnly = false,
            showNsfw = true,
            dismissedCleartextWarning = true,
            searchHistory = listOf("frieren", "dandadan"),
        )
        val prefs = mutablePreferencesOf()
        SettingsCodec.encode(prefs, original)
        assertEquals(original, SettingsCodec.decode(prefs))
    }

    @Test
    fun unknownEnumValuesFallBackInsteadOfThrowing() {
        val prefs = mutablePreferencesOf(SettingsCodec.Keys.PREFERRED_AUDIO to "SPANISH")
        assertEquals(PreferredAudio.ASK, SettingsCodec.decode(prefs).preferredAudio)
    }
}
