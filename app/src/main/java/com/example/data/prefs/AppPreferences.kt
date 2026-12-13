package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AspectRatioOption
import com.example.data.model.PreviewQuality
import com.example.data.model.VideoResolution
import com.example.engine.render.AllTransitionsAutoEngine
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "documaker_settings")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultAspectRatio: AspectRatioOption = AspectRatioOption.RATIO_16_9,
    val defaultResolution: VideoResolution = VideoResolution.FHD_1080P,
    val defaultFps: Int = 30,
    val defaultAutoTransitionEnabled: Boolean = true,
    val defaultTransitionDurationMs: Int = AllTransitionsAutoEngine.DEFAULT_DURATION_MS,
    val previewQuality: PreviewQuality = PreviewQuality.MEDIUM,
    val autosaveEnabled: Boolean = true,
    val autosaveIntervalSeconds: Int = 15
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_ASPECT_RATIO = stringPreferencesKey("default_aspect_ratio")
        val DEFAULT_RESOLUTION = stringPreferencesKey("default_resolution")
        val DEFAULT_FPS = intPreferencesKey("default_fps")
        val DEFAULT_AUTO_TRANSITION_ENABLED = booleanPreferencesKey("default_auto_transition_enabled")
        val DEFAULT_TRANSITION_DURATION_MS = intPreferencesKey("default_transition_duration_ms")
        val PREVIEW_QUALITY = stringPreferencesKey("preview_quality")
        val AUTOSAVE_ENABLED = booleanPreferencesKey("autosave_enabled")
        val AUTOSAVE_INTERVAL_SEC = intPreferencesKey("autosave_interval_sec")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            defaultAspectRatio = prefs[Keys.DEFAULT_ASPECT_RATIO]?.let { runCatching { AspectRatioOption.valueOf(it) }.getOrNull() } ?: AspectRatioOption.RATIO_16_9,
            defaultResolution = prefs[Keys.DEFAULT_RESOLUTION]?.let { runCatching { VideoResolution.valueOf(it) }.getOrNull() } ?: VideoResolution.FHD_1080P,
            defaultFps = prefs[Keys.DEFAULT_FPS] ?: 30,
            defaultAutoTransitionEnabled = prefs[Keys.DEFAULT_AUTO_TRANSITION_ENABLED] ?: true,
            defaultTransitionDurationMs = AllTransitionsAutoEngine.clampAndSnapDurationMs(
                prefs[Keys.DEFAULT_TRANSITION_DURATION_MS] ?: AllTransitionsAutoEngine.DEFAULT_DURATION_MS
            ),
            previewQuality = prefs[Keys.PREVIEW_QUALITY]?.let { runCatching { PreviewQuality.valueOf(it) }.getOrNull() } ?: PreviewQuality.MEDIUM,
            autosaveEnabled = prefs[Keys.AUTOSAVE_ENABLED] ?: true,
            autosaveIntervalSeconds = prefs[Keys.AUTOSAVE_INTERVAL_SEC] ?: 15
        )
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateDefaultAspectRatio(ratio: AspectRatioOption) {
        context.dataStore.edit { it[Keys.DEFAULT_ASPECT_RATIO] = ratio.name }
    }

    suspend fun updateDefaultResolution(resolution: VideoResolution) {
        context.dataStore.edit { it[Keys.DEFAULT_RESOLUTION] = resolution.name }
    }

    suspend fun updateDefaultFps(fps: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_FPS] = fps }
    }

    suspend fun updateDefaultAutoTransitionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEFAULT_AUTO_TRANSITION_ENABLED] = enabled }
    }

    suspend fun updateDefaultTransitionDurationMs(durationMs: Int) {
        val snapped = AllTransitionsAutoEngine.clampAndSnapDurationMs(durationMs)
        context.dataStore.edit { it[Keys.DEFAULT_TRANSITION_DURATION_MS] = snapped }
    }

    suspend fun updatePreviewQuality(quality: PreviewQuality) {
        context.dataStore.edit { it[Keys.PREVIEW_QUALITY] = quality.name }
    }

    suspend fun updateAutosave(enabled: Boolean, intervalSeconds: Int) {
        context.dataStore.edit {
            it[Keys.AUTOSAVE_ENABLED] = enabled
            it[Keys.AUTOSAVE_INTERVAL_SEC] = intervalSeconds
        }
    }

    suspend fun resetDefaults() {
        context.dataStore.edit { it.clear() }
    }
}
