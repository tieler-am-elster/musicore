@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vldrzh.musicore.ImportState
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibraryGroup

/** Pick a source, watch it import, then look over what came in. */
@Composable
fun ImportScreen(library: LibraryViewModel, actions: AppActions) {
    val state = library.importState
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val playlists by library.playlists.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) library.importBackup(uri)
    }
    val startOver = {
        reviewing = false
        library.resetImport()
    }

    val step = when (state) {
        ImportState.Idle, is ImportState.Failed -> 1
        ImportState.Running -> 2
        is ImportState.Done -> if (reviewing) 3 else 2
    }
    Column(Modifier.navigationBarsPadding()) {
        TopBar(stringResource(R.string.import_music), onBack = actions.navigator::back) {
            Text(
                stringResource(R.string.step, step),
                Modifier.padding(end = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.weight(1f)) {
            when (step) {
                1 -> Sources((state as? ImportState.Failed)?.let { it.reason ?: stringResource(R.string.import_failed) })
                2 -> Progress(state)
                else -> Review(playlists.orEmpty())
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            when (step) {
                1 -> BigButton(stringResource(R.string.choose_backup)) { picker.launch(ZIP_TYPES) }
                2 -> BigButton(stringResource(R.string.review), enabled = state is ImportState.Done) { reviewing = true }
                else -> {
                    TextButton(startOver, Modifier.height(56.dp)) { Text(stringResource(R.string.start_over), fontSize = 16.sp) }
                    BigButton(stringResource(R.string.open_library)) {
                        startOver()
                        actions.navigator.home(Tab.LIBRARY)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sources(error: String?) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.import_intro), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge)
        Source(Icons.File, stringResource(R.string.metrolist), stringResource(R.string.metrolist_source), available = true)
        Source(Icons.Import, stringResource(R.string.youtube_music), stringResource(R.string.youtube_source), available = false)
        if (error != null) {
            Text(error, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            stringResource(R.string.import_privacy),
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Source(icon: ImageVector, title: String, detail: String, available: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().alpha(if (available) 1f else .6f),
        RoundedCornerShape(20.dp),
        if (available) scheme.primaryContainer else scheme.surface,
        border = if (available) BorderStroke(2.dp, scheme.primary) else BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(scheme.secondaryContainer, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = scheme.onSecondaryContainer)
            }
            RowText(title, detail, Modifier.weight(1f), maxLines = 2)
            if (available) Icon(Icons.Check, null, tint = scheme.primary)
        }
    }
}

@Composable
private fun Progress(state: ImportState) {
    val result = (state as? ImportState.Done)?.result
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(if (result == null) R.string.importing else R.string.import_finished),
            style = MaterialTheme.typography.bodyLarge,
        )
        val bar = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        if (result == null) {
            LinearWavyProgressIndicator(bar)
        } else {
            LinearWavyProgressIndicator({ 1f }, bar)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(result.newTracks, stringResource(R.string.new_songs), Modifier.weight(1f))
                Stat(result.knownTracks, stringResource(R.string.known_songs), Modifier.weight(1f))
                Stat(result.playlists, stringResource(R.string.playlists), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(number: Int, label: String, modifier: Modifier) {
    Surface(modifier, RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp)) {
            Text("%,d".format(number), style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Review(playlists: List<LibraryGroup>) {
    val scheme = MaterialTheme.colorScheme
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.review_intro), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge) }
        items(playlists, key = { it.id }) { playlist ->
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), scheme.surfaceContainer) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(playlist.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Badge("%,d".format(playlist.songs), scheme.secondaryContainer, scheme.onSecondaryContainer)
                }
            }
        }
    }
}

@Composable
private fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.height(56.dp), enabled, contentPadding = PaddingValues(horizontal = 32.dp)) { Text(text, fontSize = 16.sp) }
}

// Some file providers report zips under the older or the generic type.
private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
