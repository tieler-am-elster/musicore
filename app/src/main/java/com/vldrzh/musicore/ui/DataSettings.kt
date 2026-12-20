package com.vldrzh.musicore.ui

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.ImportState
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.StorageViewModel
import com.vldrzh.musicore.data.DataKind
import kotlin.math.roundToInt

@get:StringRes
private val DataKind.label: Int
    get() = when (this) {
        DataKind.LIBRARY -> R.string.library
        DataKind.SONG_COVERS -> R.string.song_covers
        DataKind.TILE_COVERS -> R.string.tile_covers
        DataKind.CHATS -> R.string.chats
        DataKind.TEMPORARY -> R.string.temporary_files
        DataKind.OTHER -> R.string.other_data
    }

/** Colours that stay apart for colour-blind eyes when they touch in this order. They don't follow the wallpaper. */
@Composable
private fun DataKind.color(): Color {
    // The chosen theme, not the phone's.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (this) {
        DataKind.LIBRARY -> if (dark) Color(0xFF338CED) else Color(0xFF257DE0)
        DataKind.SONG_COVERS -> if (dark) Color(0xFFE76624) else Color(0xFFF47230)
        DataKind.TILE_COVERS -> if (dark) Color(0xFF00A888) else Color(0xFF00B894)
        DataKind.CHATS -> if (dark) Color(0xFFD28E05) else Color(0xFFF2A600)
        DataKind.TEMPORARY -> if (dark) Color(0xFFE24D8B) else Color(0xFFEE7FAC)
        DataKind.OTHER -> if (dark) Color(0xFF0AAC23) else Color(0xFF008A17)
    }
}

@Composable
private fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** How much space each kind of data takes, and a choice of caches to clear. */
@Composable
fun DataSettings(storage: StorageViewModel, library: LibraryViewModel, actions: AppActions) {
    LaunchedEffect(Unit) { storage.measure() }
    val usage = storage.usage ?: return

    SettingsGroup(R.string.space_used) { block {
        Text(fileSize(usage.values.sum()), style = MaterialTheme.typography.displaySmall)
        UsageBar(usage)
        Column {
            for ((kind, bytes) in usage) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(12.dp).background(kind.color(), RoundedCornerShape(4.dp)))
                    Text(stringResource(kind.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(fileSize(bytes), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    } }

    SettingsGroup(R.string.clear_caches) { block {
        Text(
            stringResource(R.string.clear_caches_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        var picked by rememberSaveable { mutableStateOf(emptyList<DataKind>()) }
        // An import unpacks the backup into a temporary file.
        val importing = library.importState == ImportState.Running
        fun canClear(kind: DataKind) = usage.getValue(kind) > 0 && !(kind == DataKind.TEMPORARY && importing)
        val chosen = picked.filter(::canClear).toSet()
        Column {
            for (kind in DataKind.entries.filter { it.cache }) {
                CacheRow(kind, usage.getValue(kind), kind in chosen, canClear(kind)) { picked = if (it) picked + kind else picked - kind }
            }
        }
        val context = LocalContext.current
        val resources = context.resources
        Button(
            {
                storage.clear(chosen) { freed ->
                    actions.notify(resources.getString(R.string.cleared, Formatter.formatShortFileSize(context, freed)), null)
                }
                picked = emptyList()
            },
            Modifier.align(Alignment.End),
            enabled = chosen.isNotEmpty() && !storage.clearing,
        ) {
            Text(if (chosen.isEmpty()) stringResource(R.string.clear) else stringResource(R.string.clear_size, fileSize(chosen.sumOf(usage::getValue))))
        }
    } }
}

/** One bar for everything, split by kind. The list below it names the parts. */
@Composable
private fun UsageBar(usage: Map<DataKind, Long>) {
    val total = usage.values.sum().coerceAtLeast(1)
    val parts = usage.filterValues { it > 0 }
    val description = parts.map { (kind, bytes) -> "${stringResource(kind.label)} ${fileSize(bytes)}" }.joinToString()
    BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp).clearAndSetSemantics { contentDescription = description }) {
        val gaps = 2.dp * (parts.size - 1).coerceAtLeast(0)
        // Even the smallest part stays visible; the others share the space in proportion.
        val minimum = 4.dp
        val small = parts.filterValues { (maxWidth - gaps) * (it.toFloat() / total) < minimum }
        val room = maxWidth - gaps - minimum * small.size
        val shared = (total - small.values.sum()).coerceAtLeast(1)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((kind, bytes) in parts) {
                val width = if (kind in small) minimum else room * (bytes.toFloat() / shared)
                val color = kind.color()
                Box(Modifier.width(width).fillMaxHeight().background(color, RoundedCornerShape(4.dp)), contentAlignment = Alignment.CenterStart) {
                    if (width >= 48.dp) {
                        Text(
                            "${(bytes * 100f / total).roundToInt()}%",
                            Modifier.padding(start = 8.dp),
                            color = if (color.luminance() > 0.18f) Color(0xFF191919) else Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CacheRow(kind: DataKind, bytes: Long, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Checkbox, onValueChange = onChange).heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(stringResource(kind.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(fileSize(bytes), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
