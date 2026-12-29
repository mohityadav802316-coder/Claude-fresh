package com.mohityadav.mohitmusic.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mohityadav.mohitmusic.core.AudioQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { LIGHT, DARK, SYSTEM }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val quality: AudioQuality = AudioQuality.MEDIUM,
    val saveHistory: Boolean = true,
    val backgroundPlayback: Boolean = true,
    val notifications: Boolean = true,
    val restoreQueue: Boolean = true,
    val playWholeList: Boolean = true,
    val downloadTreeUri: String? = null,
)

private val Context.store by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val quality = stringPreferencesKey("quality")
        val saveHistory = booleanPreferencesKey("save_history")
        val background = booleanPreferencesKey("background")
        val notifications = booleanPreferencesKey("notifications")
        val restore = booleanPreferencesKey("restore_queue")
        val wholeList = booleanPreferencesKey("play_whole_list")
        val downloadTree = stringPreferencesKey("download_tree")
    }

    val settings: Flow<Settings> = context.store.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    private fun Preferences.toSettings() = Settings(
        theme = ThemeMode.entries.firstOrNull { it.name == this[Keys.theme] } ?: ThemeMode.SYSTEM,
        quality = AudioQuality.entries.firstOrNull { it.name == this[Keys.quality] } ?: AudioQuality.MEDIUM,
        saveHistory = this[Keys.saveHistory] ?: true,
        backgroundPlayback = this[Keys.background] ?: true,
        notifications = this[Keys.notifications] ?: true,
        restoreQueue = this[Keys.restore] ?: true,
        playWholeList = this[Keys.wholeList] ?: true,
        downloadTreeUri = this[Keys.downloadTree],
    )

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { prefs ->
            val s = change(prefs.toSettings())
            prefs[Keys.theme] = s.theme.name
            prefs[Keys.quality] = s.quality.name
            prefs[Keys.saveHistory] = s.saveHistory
            prefs[Keys.background] = s.backgroundPlayback
            prefs[Keys.notifications] = s.notifications
            prefs[Keys.restore] = s.restoreQueue
            prefs[Keys.wholeList] = s.playWholeList
            val tree = s.downloadTreeUri
            if (tree == null) prefs.remove(Keys.downloadTree) else prefs[Keys.downloadTree] = tree
        }
    }
}
