package app.aniverse.local.data.prefs

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.aniverse.local.domain.model.PlayerQualityMode
import app.aniverse.local.domain.model.PreferredAudio
import app.aniverse.local.domain.model.Settings
import app.aniverse.local.domain.model.SubtitleSize
import app.aniverse.local.domain.model.ThemeMode
import app.aniverse.local.domain.model.ThemePalette

/** Pure Preferences <-> Settings mapping, kept separate so it can be tested without DataStore. */
internal object SettingsCodec {
    private const val SEPARATOR = "\u001F"

    fun decode(prefs: Preferences): Settings = Settings(
        themeMode = enumValue(prefs[Keys.THEME], ThemeMode.SYSTEM),
        themePalette = enumValue(prefs[Keys.THEME_PALETTE], ThemePalette.CRIMSON),
        accentArgb = prefs[Keys.ACCENT],
        pureBlack = prefs[Keys.PURE_BLACK] ?: false,
        dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
        reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
        language = prefs[Keys.LANGUAGE] ?: "system",
        updateIntervalHours = prefs[Keys.UPDATE_INTERVAL] ?: 12,
        wifiOnlyUpdates = prefs[Keys.WIFI_ONLY_UPDATES] ?: true,
        playerQualityMode = enumValue(prefs[Keys.QUALITY_MODE], PlayerQualityMode.AUTO),
        playerPreferredQuality = prefs[Keys.PREFERRED_QUALITY]?.takeIf { it.isNotBlank() },
        playerSpeed = prefs[Keys.PLAYER_SPEED] ?: 1f,
        preferredAudio = enumValue(prefs[Keys.PREFERRED_AUDIO], PreferredAudio.ASK),
        preferredSubtitleLanguage = prefs[Keys.PREFERRED_SUBTITLE_LANG]?.takeIf { it.isNotBlank() },
        autoSubtitleWhenForeign = prefs[Keys.AUTO_SUBTITLE_FOREIGN] ?: true,
        subtitleSize = enumValue(prefs[Keys.SUBTITLE_SIZE], SubtitleSize.MEDIUM),
        subtitleBackground = prefs[Keys.SUBTITLE_BACKGROUND] ?: true,
        downloadTreeUri = prefs[Keys.DOWNLOAD_TREE]?.takeIf { it.isNotBlank() },
        downloadParallelLimit = (prefs[Keys.DOWNLOAD_PARALLEL] ?: 2).coerceIn(1, 4),
        downloadWifiOnly = prefs[Keys.DOWNLOAD_WIFI_ONLY] ?: true,
        showNsfw = prefs[Keys.SHOW_NSFW] ?: false,
        dismissedCleartextWarning = prefs[Keys.CLEARTEXT_WARNED] ?: false,
        searchHistory = prefs[Keys.SEARCH_HISTORY]?.split(SEPARATOR)?.filter { it.isNotBlank() }.orEmpty(),
    )

    fun encode(prefs: MutablePreferences, updated: Settings) {
        prefs[Keys.THEME] = updated.themeMode.name
        prefs[Keys.THEME_PALETTE] = updated.themePalette.name
        if (updated.accentArgb != null) prefs[Keys.ACCENT] = updated.accentArgb else prefs.remove(Keys.ACCENT)
        prefs[Keys.PURE_BLACK] = updated.pureBlack
        prefs[Keys.DYNAMIC_COLOR] = updated.dynamicColor
        prefs[Keys.REDUCE_MOTION] = updated.reduceMotion
        prefs[Keys.LANGUAGE] = updated.language
        prefs[Keys.UPDATE_INTERVAL] = updated.updateIntervalHours
        prefs[Keys.WIFI_ONLY_UPDATES] = updated.wifiOnlyUpdates
        prefs[Keys.QUALITY_MODE] = updated.playerQualityMode.name
        prefs[Keys.PREFERRED_QUALITY] = updated.playerPreferredQuality.orEmpty()
        prefs[Keys.PLAYER_SPEED] = updated.playerSpeed
        prefs[Keys.PREFERRED_AUDIO] = updated.preferredAudio.name
        prefs[Keys.PREFERRED_SUBTITLE_LANG] = updated.preferredSubtitleLanguage.orEmpty()
        prefs[Keys.AUTO_SUBTITLE_FOREIGN] = updated.autoSubtitleWhenForeign
        prefs[Keys.SUBTITLE_SIZE] = updated.subtitleSize.name
        prefs[Keys.SUBTITLE_BACKGROUND] = updated.subtitleBackground
        prefs[Keys.DOWNLOAD_TREE] = updated.downloadTreeUri.orEmpty()
        prefs[Keys.DOWNLOAD_PARALLEL] = updated.downloadParallelLimit
        prefs[Keys.DOWNLOAD_WIFI_ONLY] = updated.downloadWifiOnly
        prefs[Keys.SHOW_NSFW] = updated.showNsfw
        prefs[Keys.CLEARTEXT_WARNED] = updated.dismissedCleartextWarning
        prefs[Keys.SEARCH_HISTORY] = updated.searchHistory.joinToString(SEPARATOR)
    }

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, fallback: T): T =
        raw?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: fallback

    object Keys {
        val THEME = stringPreferencesKey("theme")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val ACCENT = longPreferencesKey("accent_argb")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val LANGUAGE = stringPreferencesKey("language")
        val UPDATE_INTERVAL = intPreferencesKey("update_interval_hours")
        val WIFI_ONLY_UPDATES = booleanPreferencesKey("wifi_only_updates")
        val QUALITY_MODE = stringPreferencesKey("quality_mode")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val PLAYER_SPEED = floatPreferencesKey("player_speed")
        val PREFERRED_AUDIO = stringPreferencesKey("preferred_audio")
        val PREFERRED_SUBTITLE_LANG = stringPreferencesKey("preferred_subtitle_lang")
        val AUTO_SUBTITLE_FOREIGN = booleanPreferencesKey("auto_subtitle_foreign")
        val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        val SUBTITLE_BACKGROUND = booleanPreferencesKey("subtitle_background")
        val DOWNLOAD_TREE = stringPreferencesKey("download_tree")
        val DOWNLOAD_PARALLEL = intPreferencesKey("download_parallel")
        val DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val SHOW_NSFW = booleanPreferencesKey("show_nsfw")
        val CLEARTEXT_WARNED = booleanPreferencesKey("cleartext_warned")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
    }
}
