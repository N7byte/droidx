package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "droidcamx_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_pref")
        val RESOLUTION = stringPreferencesKey("resolution_preset")
        val FPS = intPreferencesKey("frame_rate")
        val CODEC = stringPreferencesKey("codec_pref")
        val ADAPTIVE_BITRATE = booleanPreferencesKey("adaptive_bitrate")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val MIC_DEFAULT = booleanPreferencesKey("mic_default")
        val MIRROR = booleanPreferencesKey("mirror_video")
        val ROTATION = intPreferencesKey("rotation_deg")
        val BLUR = booleanPreferencesKey("background_blur")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val PREFERRED_TRANSPORT = stringPreferencesKey("preferred_transport")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themePreference = prefs[Keys.THEME]
                ?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.DARK,
            resolutionPreset = prefs[Keys.RESOLUTION]
                ?.let { runCatching { ResolutionPreset.valueOf(it) }.getOrNull() }
                ?: ResolutionPreset.FHD_1080P,
            frameRate = if (prefs[Keys.FPS] == 60) FrameRateOption.FPS_60 else FrameRateOption.FPS_30,
            codecPreference = prefs[Keys.CODEC]
                ?.let { runCatching { VideoCodecPreference.valueOf(it) }.getOrNull() }
                ?: VideoCodecPreference.H264,
            adaptiveBitrate = prefs[Keys.ADAPTIVE_BITRATE] ?: true,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            micEnabledByDefault = prefs[Keys.MIC_DEFAULT] ?: true,
            mirrorVideo = prefs[Keys.MIRROR] ?: false,
            rotationDegrees = prefs[Keys.ROTATION] ?: 0,
            backgroundBlur = prefs[Keys.BLUR] ?: false,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            preferredTransport = prefs[Keys.PREFERRED_TRANSPORT]
                ?.let { runCatching { TransportPreference.valueOf(it) }.getOrNull() }
                ?: TransportPreference.WIFI,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false
        )
    }

    suspend fun updateTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun updateResolution(preset: ResolutionPreset) {
        context.dataStore.edit { it[Keys.RESOLUTION] = preset.name }
    }

    suspend fun updateFrameRate(fps: FrameRateOption) {
        context.dataStore.edit { it[Keys.FPS] = fps.fps }
    }

    suspend fun updateCodec(codec: VideoCodecPreference) {
        context.dataStore.edit { it[Keys.CODEC] = codec.name }
    }

    suspend fun updateAdaptiveBitrate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ADAPTIVE_BITRATE] = enabled }
    }

    suspend fun updateAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun updateMicDefault(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MIC_DEFAULT] = enabled }
    }

    suspend fun updateMirror(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MIRROR] = enabled }
    }

    suspend fun updateRotation(degrees: Int) {
        context.dataStore.edit { it[Keys.ROTATION] = degrees % 360 }
    }

    suspend fun updateBackgroundBlur(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLUR] = enabled }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun updatePreferredTransport(transport: TransportPreference) {
        context.dataStore.edit { it[Keys.PREFERRED_TRANSPORT] = transport.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }
}
