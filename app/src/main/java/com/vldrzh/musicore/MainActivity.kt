package com.vldrzh.musicore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.ui.MusicoreTheme

class MainActivity : ComponentActivity() {
    private val library: LibraryViewModel by viewModels()
    private val sort: SortViewModel by viewModels()
    private val structure: StructureViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicoreTheme {
                Surface(Modifier.fillMaxSize()) { HomeScreen(library, sort, structure) }
            }
        }
    }
}

@Composable
private fun HomeScreen(library: LibraryViewModel, sort: SortViewModel, structure: StructureViewModel) {
    val tracks by library.trackCount.collectAsState(initial = null)
    val playlists by library.playlistCount.collectAsState(initial = null)
    val state = library.importState
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) library.importBackup(uri)
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.hello), style = MaterialTheme.typography.headlineSmall)
        if (tracks != null && playlists != null) {
            Text(stringResource(R.string.library_size, tracks ?: 0, playlists ?: 0))
        }
        Button(onClick = { picker.launch(ZIP_TYPES) }, enabled = state != ImportState.Running) {
            Text(stringResource(R.string.import_backup))
        }
        when (state) {
            ImportState.Idle -> Unit
            ImportState.Running -> CircularProgressIndicator()
            is ImportState.Done -> Text(
                stringResource(R.string.import_done, state.result.newTracks, state.result.knownTracks, state.result.playlists),
                textAlign = TextAlign.Center,
            )
            is ImportState.Failed -> Text(
                state.reason ?: stringResource(R.string.import_failed),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        tracks?.takeIf { it > 0 }?.let { SortSection(sort, it) }
        tracks?.takeIf { it > 0 }?.let { StructureSection(structure) }
    }
}

// Some file providers report zips under the older or the generic type.
private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
