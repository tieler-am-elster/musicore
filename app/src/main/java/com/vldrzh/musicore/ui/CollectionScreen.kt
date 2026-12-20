package com.vldrzh.musicore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibrarySong

/** The songs of a playlist, mood or genre, with the main artists as categories, or of an artist, with their albums. */
@Composable
fun CollectionScreen(library: LibraryViewModel, assistant: AssistantViewModel, route: Route, actions: AppActions) {
    val isArtist = route.place == Place.ARTIST
    val groups by when (route.place) {
        Place.ARTIST -> library.artists
        Place.MOOD -> library.moods
        Place.GENRE -> library.genres
        else -> library.playlists
    }.collectAsState()
    val loaded by remember(route) {
        when (route.place) {
            Place.ARTIST -> library.artistSongs(route.id)
            Place.MOOD, Place.GENRE -> library.tagSongs(route.id)
            else -> library.playlistSongs(route.id)
        }
    }.collectAsState(initial = null)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(emptyList<Long>()) }

    val songs = loaded ?: return
    val group = groups?.find { it.id == route.id }
    fun category(song: LibrarySong) = if (isArtist) song.album else song.artist
    val categories = remember(songs) { topGroups(songs, ::category) }
    val shown = remember(songs, picked) { songs.filter { picked == null || category(it) == picked } }
    val link = group?.youtubeId?.let { if (isArtist) Links.artist(it) else Links.playlist(it) }
    val askAssistant = {
        assistant.show(Example.CHANGES)
        actions.navigator.home(Tab.ASSISTANT)
    }

    BackHandler(selected.isNotEmpty()) { selected = emptyList() }

    Box(Modifier.fillMaxSize()) {
        Column {
            TopBar("", onBack = actions.navigator::back) {
                if (link != null) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconAction(Icons.More, stringResource(R.string.more_options), { menu = true })
                        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(16.dp)) {
                            for (player in listOf(library.player, library.player.other)) {
                                DropdownMenuItem({ Text(stringResource(R.string.open_in, player.label)) }, { menu = false; actions.play(link, player) })
                            }
                        }
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(group?.name.orEmpty(), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                        Text(
                            pluralStringResource(R.plurals.songs, songs.size, songs.size),
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DescriptionCard(askAssistant)
                    }
                }
                item { ChipRow(categories, picked, { picked = it; selected = emptyList() }, Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                // The same song can be in a playlist twice, so its ID alone can't be the key.
                itemsIndexed(shown, key = { index, song -> "$index/${song.id}" }) { _, song ->
                    SongRow(
                        song,
                        detail = if (isArtist) song.album ?: stringResource(R.string.no_album) else song.detail(),
                        selected = song.id in selected,
                        onSelect = { selected = if (song.id in selected) selected - song.id else selected + song.id },
                        onOpen = { actions.play(Links.song(song.videoId), null) },
                    )
                }
            }
        }
        AnimatedVisibility(
            selected.isNotEmpty(),
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            val message = pluralStringResource(R.plurals.added_to_saved, selected.size, selected.size)
            SelectionBar(
                count = selected.size,
                onMove = askAssistant,
                onSave = {
                    // Undo must not touch songs that were saved before.
                    val added = songs.filter { it.id in selected && !it.liked }.distinctBy { it.id }
                    library.setSaved(added, true)
                    actions.notify(message, if (added.isEmpty()) null else ({ library.setSaved(added, false) }))
                    selected = emptyList()
                },
                onClear = { selected = emptyList() },
            )
        }
    }
}

/** Where the AI's description goes once it can write one. */
@Composable
private fun DescriptionCard(onEdit: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(top = 16.dp), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Badge(stringResource(R.string.ai), icon = Icons.Spark)
            Text(stringResource(R.string.no_description), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onEdit, contentPadding = PaddingValues(start = 16.dp, end = 20.dp)) {
                Icon(Icons.Edit, null, Modifier.size(18.dp))
                Text(stringResource(R.string.edit_with_ai), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun SongRow(song: LibrarySong, detail: String, selected: Boolean, onSelect: () -> Unit, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) scheme.surfaceContainer else Color.Transparent)
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = stringResource(R.string.select_label, song.title)
        Box(
            Modifier.clip(RoundedCornerShape(16.dp))
                .toggleable(selected, role = Role.Checkbox, onValueChange = { onSelect() })
                .semantics { contentDescription = label },
        ) {
            SmallCover(song.id.toInt(), song.artist)
            if (selected) {
                Box(Modifier.size(56.dp).background(scheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Check, null, tint = scheme.onPrimary)
                }
            }
        }
        RowText(song.title, detail, Modifier.weight(1f).padding(horizontal = 12.dp))
        IconAction(Icons.Open, stringResource(R.string.open_label, song.title), onOpen)
    }
}

@Composable
private fun SelectionBar(count: Int, onMove: () -> Unit, onSave: () -> Unit, onClear: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().height(64.dp),
        RoundedCornerShape(32.dp),
        scheme.tertiaryContainer,
        scheme.onTertiaryContainer,
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.songs_selected, count), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            IconAction(Icons.Move, stringResource(R.string.move_with_ai), onMove, scheme.onTertiaryContainer)
            IconAction(Icons.Heart, stringResource(R.string.add_to_saved), onSave, scheme.onTertiaryContainer)
            IconAction(Icons.Close, stringResource(R.string.clear_selection), onClear, scheme.onTertiaryContainer)
        }
    }
}
