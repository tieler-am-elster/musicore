package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab as PageTab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R
import com.vldrzh.musicore.SortViewModel
import com.vldrzh.musicore.StorageViewModel

@Composable
fun SettingsScreen(library: LibraryViewModel, sort: SortViewModel, storage: StorageViewModel, actions: AppActions) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.navigationBarsPadding().imePadding()) {
        TopBar(stringResource(R.string.settings), onBack = actions.navigator::back)
        PrimaryTabRow(page, containerColor = Color.Transparent) {
            listOf(R.string.general, R.string.data).forEachIndexed { index, label ->
                PageTab(
                    index == page,
                    { page = index },
                    text = { Text(stringResource(label)) },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Pages start at the top, rather than where the other one was scrolled to.
        key(page) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page == 0) GeneralSettings(library, sort, actions) else DataSettings(storage, library, actions)
            }
        }
    }
}

@Composable
private fun GeneralSettings(library: LibraryViewModel, sort: SortViewModel, actions: AppActions) {
    Section(R.string.ai_provider, padded = true) {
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
        OutlinedTextField(
            sort.modelInput, { sort.modelInput = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
            label = { Text(stringResource(R.string.sorting_model)) },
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
    Section(R.string.playback, padded = true) {
        Text(stringResource(R.string.open_songs_in), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Player.entries.forEachIndexed { index, player ->
                SegmentedButton(
                    selected = library.player == player,
                    onClick = { library.choosePlayer(player) },
                    shape = SegmentedButtonDefaults.itemShape(index, Player.entries.size),
                ) { Text(player.label) }
            }
        }
        Text(
            stringResource(R.string.playback_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Section(R.string.library) {
        SettingRow(R.string.import_music, R.string.import_detail, { actions.navigator.open(Route(Place.IMPORT)) }) { Arrow() }
        SettingRow(R.string.sort_with_ai, R.string.sort_detail, { actions.navigator.open(Route(Place.SORT)) }) { Arrow() }
        SettingRow(R.string.backup, R.string.backup_detail, actions.notBuiltYet) { Arrow() }
    }
}

@Composable
fun Section(@StringRes title: Int, padded: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Text(
        stringResource(title),
        Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            if (padded) Modifier.padding(16.dp) else Modifier.padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(if (padded) 12.dp else 0.dp),
            content = content,
        )
    }
}

@Composable
private fun SettingRow(@StringRes title: Int, @StringRes detail: Int, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(stringResource(title), stringResource(detail), Modifier.weight(1f), maxLines = 2)
        trailing()
    }
}

@Composable
private fun Arrow() = Icon(Icons.Forward, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
