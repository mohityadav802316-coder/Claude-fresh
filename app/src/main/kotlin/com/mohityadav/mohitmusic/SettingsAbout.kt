package com.mohityadav.mohitmusic

import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.core.AudioQuality
import com.mohityadav.mohitmusic.data.ThemeMode

private fun label(name: String) = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun <T : Enum<T>> Choice(title: String, options: List<T>, selected: T, onSelect: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(selected = it == selected, onClick = { onSelect(it) }, label = { Text(label(it.name)) }) }
    }
}

@Composable
private fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
fun SettingsScreen(viewModel: MainViewModel, onAbout: () -> Unit) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.updateSettings { it.copy(downloadTreeUri = uri.toString()) }
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Choice("Theme", ThemeMode.entries, s.theme) { v -> viewModel.updateSettings { it.copy(theme = v) } }
        Choice("Audio quality", AudioQuality.entries, s.quality) { v ->
            viewModel.updateSettings { it.copy(quality = v) }
            viewModel.app.providers.clear()
        }
        Toggle("Tapping a song queues the whole list", s.playWholeList) { v -> viewModel.updateSettings { it.copy(playWholeList = v) } }
        Toggle("Restore last queue on start", s.restoreQueue) { v -> viewModel.updateSettings { it.copy(restoreQueue = v) } }
        Toggle("Background playback", s.backgroundPlayback) { v -> viewModel.updateSettings { it.copy(backgroundPlayback = v) } }
        Toggle("Save playback and search history", s.saveHistory) { v -> viewModel.updateSettings { it.copy(saveHistory = v) } }
        Toggle("Saved channel notifications", s.notifications) { v -> viewModel.updateSettings { it.copy(notifications = v) } }
        TextButton({
            context.startActivity(
                Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }) { Text("System notification settings") }

        Text("Download location", style = MaterialTheme.typography.titleMedium)
        Text(s.downloadTreeUri?.let { Uri.decode(it).substringAfterLast("tree/") } ?: "App music folder (default)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ folder.launch(null) }) { Text("Choose folder") }
            if (s.downloadTreeUri != null) {
                TextButton({ viewModel.updateSettings { it.copy(downloadTreeUri = null) } }) { Text("Use default") }
            }
        }
        OutlinedButton({ viewModel.clearCache() }) { Text("Clear cache") }
        OutlinedButton({ viewModel.clearHistory() }) { Text("Clear history") }
        TextButton(onAbout) { Text("Privacy, licenses and about") }
    }
}

@Composable
fun AboutScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Mohit Music ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineSmall)
        Text("Developed by Mohityadav")
        Text("Privacy", style = MaterialTheme.typography.titleMedium)
        Text(
            "No account, analytics or ads. Library and history stay on this device. Searching and playing online " +
                "content connects to YouTube or to the server in the link you provide, which can see your IP address."
        )
        Text("Open-source licenses", style = MaterialTheme.typography.titleMedium)
        Text(
            "Mohit Music: GPL-3.0-or-later\nNewPipe Extractor: GPL-3.0-or-later\n" +
                "AndroidX, Jetpack Compose, Media3, Room, Kotlin, Coroutines: Apache-2.0\n" +
                "OkHttp, Coil: Apache-2.0\nMozilla Rhino: MPL-2.0\njsoup: MIT\nGuava: Apache-2.0\n" +
                "Protocol Buffers: BSD-3-Clause\nnanojson: MIT or Apache-2.0"
        )
        Text("Full texts and source code are provided with the project repository (LICENSE and NOTICE).")
        Text(
            "Not affiliated with YouTube or Google. Use only content you are allowed to access, " +
                "and follow the terms of each service."
        )
    }
}
