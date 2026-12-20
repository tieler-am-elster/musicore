package com.vldrzh.musicore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.R

@Composable
fun SavedScreen(library: LibraryViewModel, actions: AppActions) {
    val saved by library.savedSongs.collectAsState()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val songs = saved ?: return
    val artists = remember(songs) { topGroups(songs) { it.artist } }
    // The picked artist loses its chip when its songs are removed.
    val artist = picked.takeIf { it in artists }

    Column {
        TopBar(stringResource(R.string.saved)) {
            IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
        }
        Text(
            stringResource(R.string.saved_intro, songs.size),
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChipRow(artists, artist, { picked = it }, Modifier.padding(vertical = 4.dp))
        if (songs.isEmpty()) EmptyState(stringResource(R.string.saved_empty))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(songs.filter { artist == null || it.artist == artist }, key = { it.id }) { song ->
                val removed = stringResource(R.string.removed, song.title)
                Row(
                    Modifier.animateItem().fillMaxWidth().heightIn(min = 72.dp).padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallCover(song.id.toInt(), song.artist)
                    RowText(song.title, song.detail(), Modifier.weight(1f).padding(horizontal = 12.dp))
                    IconAction(
                        Icons.HeartFilled,
                        stringResource(R.string.remove_label, song.title),
                        {
                            library.setSaved(listOf(song), false)
                            actions.notify(removed) { library.setSaved(listOf(song), true) }
                        },
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    IconAction(Icons.Open, stringResource(R.string.open_label, song.title), { actions.play(Links.song(song.videoId), null) })
                }
            }
        }
    }
}
