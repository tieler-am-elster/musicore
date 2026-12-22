package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import com.vldrzh.musicore.data.Backup
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vldrzh.musicore.AppSettingsViewModel
import com.vldrzh.musicore.Connection
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.NoiseMode
import com.vldrzh.musicore.R
import com.vldrzh.musicore.SortViewModel
import com.vldrzh.musicore.StorageViewModel
import com.vldrzh.musicore.ThemeMode

/** The Settings pages. The hub is page 0; [Route.id] says which one is open. */
enum class SettingsPage(@StringRes val title: Int, @StringRes val detail: Int, val icon: ImageVector) {
    HUB(R.string.settings, R.string.settings, Icons.Settings),
    APPEARANCE(R.string.appearance, R.string.appearance_detail, Icons.Palette),
    AI(R.string.ai_models, R.string.ai_models_detail, Icons.Spark),
    BEHAVIOUR(R.string.behaviour, R.string.behaviour_detail, Icons.Settings),
    PLAYBACK(R.string.open_songs_in, R.string.playback_detail, Icons.Open),
    PRIVACY(R.string.privacy, R.string.privacy_detail, Icons.Shield),
    DATA(R.string.data_storage, R.string.data_storage_detail, Icons.Database),
}

fun settingsRoute(page: SettingsPage) = Route(Place.SETTINGS, page.ordinal.toLong())

@Composable
fun SettingsScreen(
    page: Long,
    library: LibraryViewModel,
    sort: SortViewModel,
    storage: StorageViewModel,
    assistant: AssistantViewModel,
    settings: AppSettingsViewModel,
    actions: AppActions,
) {
    val current = SettingsPage.entries.getOrElse(page.toInt()) { SettingsPage.HUB }
    Column(Modifier.navigationBarsPadding().imePadding()) {
        TopBar(stringResource(current.title), onBack = actions.navigator::back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (current) {
                SettingsPage.HUB -> SettingsHub(actions)
                SettingsPage.APPEARANCE -> AppearancePage(settings)
                SettingsPage.AI -> AiPage(sort, actions)
                SettingsPage.BEHAVIOUR -> BehaviourPage(settings)
                SettingsPage.PLAYBACK -> PlaybackPage(library, settings)
                SettingsPage.PRIVACY -> PrivacyPage(assistant, settings, actions)
                SettingsPage.DATA -> DataPage(storage, library, actions)
            }
        }
    }
}

private class HubEntry(@StringRes val title: Int, @StringRes val detail: Int, val icon: ImageVector, val target: Route)

private val Hub = listOf(
    R.string.group_interface to listOf(
        HubEntry(R.string.appearance, R.string.appearance_detail, Icons.Palette, settingsRoute(SettingsPage.APPEARANCE)),
    ),
    R.string.group_assistant to listOf(
        HubEntry(R.string.ai_models, R.string.ai_models_detail, Icons.Spark, settingsRoute(SettingsPage.AI)),
        HubEntry(R.string.behaviour, R.string.behaviour_detail, Icons.Settings, settingsRoute(SettingsPage.BEHAVIOUR)),
    ),
    R.string.library to listOf(
        HubEntry(R.string.import_music, R.string.import_detail, Icons.Import, Route(Place.IMPORT)),
        HubEntry(R.string.sort_with_ai, R.string.sort_detail, Icons.Spark, Route(Place.SORT)),
    ),
    R.string.playback to listOf(
        HubEntry(R.string.open_songs_in, R.string.playback_detail, Icons.Open, settingsRoute(SettingsPage.PLAYBACK)),
    ),
    R.string.group_privacy to listOf(
        HubEntry(R.string.privacy, R.string.privacy_detail, Icons.Shield, settingsRoute(SettingsPage.PRIVACY)),
    ),
    R.string.group_storage to listOf(
        HubEntry(R.string.data_storage, R.string.data_storage_detail, Icons.Database, settingsRoute(SettingsPage.DATA)),
    ),
)

@Composable
private fun SettingsHub(actions: AppActions) {
    var query by rememberSaveable { mutableStateOf("") }
    PillField(
        query, { query = it }, stringResource(R.string.search_settings),
        leading = { Icon(Icons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
    val words = query.trim().lowercase()
    var shown = 0
    for ((group, entries) in Hub) {
        val matches = entries.filter { words.isEmpty() || (stringResource(it.title) + " " + stringResource(it.detail)).lowercase().contains(words) }
        if (matches.isEmpty()) continue
        shown += matches.size
        SettingsGroup(group) {
            for (entry in matches) nav(entry.icon, stringResource(entry.title), stringResource(entry.detail)) { actions.navigator.open(entry.target) }
        }
    }
    if (shown == 0) {
        SettingsGroup(null) { info(Icons.Info, stringResource(R.string.no_settings_match), stringResource(R.string.no_settings_match_detail)) }
    }
}

@Composable
private fun AppearancePage(settings: AppSettingsViewModel) {
    SettingsGroup(R.string.theme) {
        val labels = listOf(
            ThemeMode.SYSTEM to (R.string.theme_system to R.string.theme_system_note),
            ThemeMode.LIGHT to (R.string.theme_light to R.string.theme_light_note),
            ThemeMode.DARK to (R.string.theme_dark to R.string.theme_dark_note),
        )
        for ((mode, text) in labels) {
            radio(stringResource(text.first), stringResource(text.second), settings.themeMode == mode) { settings.chooseTheme(mode) }
        }
    }
    val wallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val usesWallpaper = wallpaper && settings.wallpaperColours.value
    SettingsGroup(R.string.accent) {
        block {
            Swatches(
                Accent.entries.map { it.swatch },
                Accent.entries.map { stringResource(it.label) },
                settings.accent,
                settings::chooseAccent,
            )
            Text(
                stringResource(if (usesWallpaper) R.string.accent_note_wallpaper else R.string.accent_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    SettingsGroup(R.string.start_screen) {
        for ((tab, label) in listOf(Tab.ASSISTANT to R.string.assistant, Tab.LIBRARY to R.string.library, Tab.SAVED to R.string.saved)) {
            radio(stringResource(label), "", settings.startTab == tab) { settings.chooseStartTab(tab) }
        }
    }
    SettingsGroup(R.string.welcome_background) {
        for ((mode, label) in listOf(NoiseMode.OFF to R.string.noise_off, NoiseMode.SUBTLE to R.string.noise_subtle, NoiseMode.LIVELY to R.string.noise_lively)) {
            radio(stringResource(label), "", settings.noise == mode) { settings.chooseNoise(mode) }
        }
    }
    if (wallpaper) {
        SettingsGroup(R.string.colour_source) {
            switch(stringResource(R.string.wallpaper_colours), stringResource(R.string.wallpaper_note), settings.wallpaperColours.value, settings.wallpaperColours::set)
        }
    }
}

@Composable
private fun AiPage(sort: SortViewModel, actions: AppActions) {
    SettingsGroup(R.string.provider) {
        block {
            OutlinedTextField(
                "OpenRouter", {}, Modifier.fillMaxWidth(), readOnly = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(R.string.provider)) },
            )
            OutlinedTextField(
                sort.keyInput, { sort.keyInput = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(if (sort.hasKey) R.string.key_saved else R.string.api_key)) },
                supportingText = { Text(stringResource(R.string.api_key_note)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
    }
    SettingsGroup(R.string.models) {
        block {
            OutlinedTextField(
                sort.chatModelInput, { sort.chatModelInput = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(R.string.chat_model)) },
                supportingText = { Text(stringResource(R.string.chat_model_note)) },
            )
            OutlinedTextField(
                sort.modelInput, { sort.modelInput = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(R.string.sorting_model)) },
                supportingText = { Text(stringResource(R.string.sorting_model_note)) },
            )
            OutlinedTextField(
                sort.capInput, { sort.capInput = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(R.string.cap)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            sort.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            val saved = stringResource(R.string.settings_saved)
            Button({ if (sort.saveSettings()) actions.notify(saved, null) }, Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.save_settings))
            }
        }
    }
    SettingsGroup(R.string.connection) {
        block {
            val connection = sort.connection
            Text(
                when (connection) {
                    Connection.Idle -> stringResource(R.string.connection_note)
                    Connection.Testing -> stringResource(R.string.testing)
                    Connection.Connected -> stringResource(R.string.connected)
                    is Connection.Failed -> connection.reason
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (connection is Connection.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    SettingsButton(
        stringResource(if (sort.connection == Connection.Connected) R.string.connected else R.string.test_connection),
        if (sort.connection == Connection.Connected) Icons.Check else Icons.Plug,
        sort::testConnection,
        enabled = sort.connection != Connection.Testing,
    )
}

@Composable
private fun BehaviourPage(settings: AppSettingsViewModel) {
    SettingsGroup(R.string.changing_library) {
        info(Icons.Info, stringResource(R.string.always_previewed), stringResource(R.string.always_previewed_note))
        switch(stringResource(R.string.lock_edits), stringResource(R.string.lock_edits_note), settings.lockEdits.value, settings.lockEdits::set)
        switch(stringResource(R.string.add_music_directly), stringResource(R.string.add_music_directly_note), settings.addMusicDirectly.value, settings.addMusicDirectly::set)
    }
    SettingsGroup(R.string.finding_music) {
        switch(stringResource(R.string.web_search), stringResource(R.string.web_search_note), settings.webSearch.value, settings.webSearch::set)
        switch(stringResource(R.string.suggest_outside), stringResource(R.string.suggest_outside_note), settings.suggestOutside.value, settings.suggestOutside::set)
        switch(stringResource(R.string.send_inbox), stringResource(R.string.send_inbox_note), settings.newFindsToInbox.value, settings.newFindsToInbox::set)
        switch(stringResource(R.string.show_searched), stringResource(R.string.show_searched_note), settings.showSearched.value, settings.showSearched::set)
    }
    SettingsGroup(null) { info(Icons.Info, stringResource(R.string.saved_for_later), stringResource(R.string.saved_for_later_note)) }
}

@Composable
private fun PlaybackPage(library: LibraryViewModel, settings: AppSettingsViewModel) {
    SettingsGroup(R.string.preferred_player) {
        for (player in Player.entries) {
            val note = if (player == Player.METROLIST) R.string.metrolist_player_note else R.string.yt_player_note
            radio(player.label, stringResource(note), library.player == player) { library.choosePlayer(player) }
        }
    }
    SettingsGroup(R.string.when_opening) {
        switch(stringResource(R.string.search_fallback), stringResource(R.string.search_fallback_note), settings.searchFallback.value, settings.searchFallback::set)
    }
}

@Composable
private fun PrivacyPage(assistant: AssistantViewModel, settings: AppSettingsViewModel, actions: AppActions) {
    SettingsGroup(R.string.provider_receives) {
        info(Icons.Shield, stringResource(R.string.sent_title), stringResource(R.string.sent_note))
        info(Icons.Info, stringResource(R.string.never_sent_title), stringResource(R.string.never_sent_note))
        switch(stringResource(R.string.include_saved), stringResource(R.string.include_saved_note), settings.includeSaved.value, settings.includeSaved::set)
    }
    SettingsGroup(R.string.chat_history) {
        switch(stringResource(R.string.keep_history), stringResource(R.string.keep_history_note), settings.keepHistory.value, settings.keepHistory::set)
        val days = settings.historyDays
        value(
            stringResource(R.string.delete_after), stringResource(R.string.delete_after_note),
            if (days == 0) stringResource(R.string.never) else pluralStringResource(R.plurals.days, days, days),
            settings::nextHistoryDays,
        )
    }
    val cleared = stringResource(R.string.history_cleared)
    SettingsButton(stringResource(R.string.clear_history), Icons.Delete, {
        actions.notify(cleared, assistant.deleteAll())
    }, ButtonKind.DANGER, enabled = assistant.chats.isNotEmpty())
}

@Composable
private fun DataPage(storage: StorageViewModel, library: LibraryViewModel, actions: AppActions) {
    SettingsGroup(R.string.backup_section) {
        info(Icons.Info, stringResource(R.string.backup_what_title), stringResource(R.string.backup_what_note))
    }
    val saved = stringResource(R.string.backup_saved)
    val failedExport = stringResource(R.string.backup_failed)
    val failedRestore = stringResource(R.string.restore_failed)
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) storage.exportBackup(uri) { error -> actions.notify(if (error == null) saved else failedExport.format(error), null) }
    }
    var picked by remember { mutableStateOf<Uri?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> picked = uri }
    SettingsButton(stringResource(R.string.export_backup), Icons.Upload, { exporter.launch(Backup.suggestedName()) }, enabled = !storage.backingUp)
    SettingsButton(stringResource(R.string.restore_file), Icons.Import, { importer.launch(arrayOf("*/*")) }, ButtonKind.OUTLINED, enabled = !storage.backingUp)
    picked?.let { uri ->
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(stringResource(R.string.restore_title)) },
            text = { Text(stringResource(R.string.restore_note)) },
            confirmButton = {
                TextButton({
                    picked = null
                    storage.restoreBackup(uri) { actions.notify(failedRestore.format(it), null) }
                }) { Text(stringResource(R.string.restore_confirm)) }
            },
            dismissButton = { TextButton({ picked = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    DataSettings(storage, library, actions)
}
