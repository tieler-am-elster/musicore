package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R

@Composable
fun SettingsScreen(library: LibraryViewModel, actions: AppActions) {
    Column(Modifier.navigationBarsPadding()) {
        TopBar(stringResource(R.string.settings), onBack = actions.navigator::back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Read-only until a model can be connected, so nobody types a key that goes nowhere.
            Section(R.string.ai_provider, padded = true) {
                OutlinedTextField(
                    "OpenRouter", {}, Modifier.fillMaxWidth(), enabled = false, shape = RoundedCornerShape(12.dp),
                    label = { Text(stringResource(R.string.provider)) },
                )
                OutlinedTextField(
                    "", {}, Modifier.fillMaxWidth(), enabled = false, shape = RoundedCornerShape(12.dp),
                    label = { Text(stringResource(R.string.api_key)) },
                    supportingText = { Text(stringResource(R.string.api_key_note)) },
                )
            }
            Section(R.string.models) {
                SettingRow(R.string.chat_model, R.string.chat_model_detail) { NotSet() }
                SettingRow(R.string.sorting_model, R.string.sorting_model_detail) { NotSet() }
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
                SettingRow(R.string.backup, R.string.backup_detail, actions.notBuiltYet) { Arrow() }
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, padded: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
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
private fun NotSet() =
    Badge(stringResource(R.string.not_set), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)

@Composable
private fun Arrow() = Icon(Icons.Forward, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
