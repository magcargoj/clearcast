package io.github.magcargoj.clearcast.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.domain.SortDirection
import io.github.magcargoj.clearcast.domain.SortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "clearcast_settings")

data class UserSettings(
    val globalPlaybackSpeed: Float = 1.00f,
    val trimSilenceEnabled: Boolean = false,
    val volumeBoostEnabled: Boolean = false,
    val autoDownloadNewEpisodes: Boolean = true,
    val downloadOnWifiOnly: Boolean = true,
    val autoDeleteAfterListening: Boolean = true,
    val steeringWheelSeeksMinute: Boolean = true,
    val episodeSortField: SortField = SortField.PUB_DATE,
    val episodeSortDirection: SortDirection = SortDirection.DESC,
    val activeEpisodeId: Long? = null
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val GLOBAL_SPEED = floatPreferencesKey("global_playback_speed")
        val TRIM_SILENCE = booleanPreferencesKey("trim_silence_enabled")
        val VOLUME_BOOST = booleanPreferencesKey("volume_boost_enabled")
        val AUTO_DOWNLOAD = booleanPreferencesKey("auto_download_new_episodes")
        val WIFI_ONLY = booleanPreferencesKey("download_on_wifi_only")
        val AUTO_DELETE = booleanPreferencesKey("auto_delete_after_listening")
        val STEERING_WHEEL_SEEKS_MINUTE = booleanPreferencesKey("steering_wheel_seeks_minute")
        val SORT_FIELD = stringPreferencesKey("episode_sort_field")
        val SORT_DIRECTION = stringPreferencesKey("episode_sort_direction")
        val ACTIVE_EPISODE_ID = longPreferencesKey("active_episode_id")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            globalPlaybackSpeed = PlaybackMath.normalizeSpeed(prefs[Keys.GLOBAL_SPEED] ?: 1.00f),
            trimSilenceEnabled = prefs[Keys.TRIM_SILENCE] ?: false,
            volumeBoostEnabled = prefs[Keys.VOLUME_BOOST] ?: false,
            autoDownloadNewEpisodes = prefs[Keys.AUTO_DOWNLOAD] ?: true,
            downloadOnWifiOnly = prefs[Keys.WIFI_ONLY] ?: true,
            autoDeleteAfterListening = prefs[Keys.AUTO_DELETE] ?: true,
            steeringWheelSeeksMinute = prefs[Keys.STEERING_WHEEL_SEEKS_MINUTE] ?: true,
            episodeSortField = prefs[Keys.SORT_FIELD]
                ?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                ?: SortField.PUB_DATE,
            episodeSortDirection = prefs[Keys.SORT_DIRECTION]
                ?.let { runCatching { SortDirection.valueOf(it) }.getOrNull() }
                ?: SortDirection.DESC,
            activeEpisodeId = prefs[Keys.ACTIVE_EPISODE_ID]?.takeIf { it > 0L }
        )
    }

    suspend fun getSettings(): UserSettings = settingsFlow.first()

    suspend fun setGlobalPlaybackSpeed(speed: Float) {
        val normalized = PlaybackMath.normalizeSpeed(speed)
        context.dataStore.edit { it[Keys.GLOBAL_SPEED] = normalized }
    }

    suspend fun setTrimSilenceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TRIM_SILENCE] = enabled }
    }

    suspend fun setVolumeBoostEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOLUME_BOOST] = enabled }
    }

    suspend fun setAutoDownloadNewEpisodes(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_DOWNLOAD] = enabled }
    }

    suspend fun setDownloadOnWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setAutoDeleteAfterListening(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_DELETE] = enabled }
    }

    suspend fun setSteeringWheelSeeksMinute(enabled: Boolean) {
        context.dataStore.edit { it[Keys.STEERING_WHEEL_SEEKS_MINUTE] = enabled }
    }

    suspend fun setSort(field: SortField, direction: SortDirection) {
        context.dataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_DIRECTION] = direction.name
        }
    }

    suspend fun setActiveEpisodeId(episodeId: Long?) {
        context.dataStore.edit {
            if (episodeId == null || episodeId <= 0L) {
                it.remove(Keys.ACTIVE_EPISODE_ID)
            } else {
                it[Keys.ACTIVE_EPISODE_ID] = episodeId
            }
        }
    }
}
