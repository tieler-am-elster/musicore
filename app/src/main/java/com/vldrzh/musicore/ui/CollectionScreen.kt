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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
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

/** The songs of a playlist, album, mood or genre, with the main artists as categories, or of an artist, with their albums. */
@Composable
fun CollectionScreen(library: LibraryViewModel, assistant: AssistantViewModel, route: Route, actions: AppActions) {
    val isArtist = route.place == Place.ARTIST
    val groups by when (route.place) {
        Place.ARTIST -> library.artists
        Place.ALBUM -> library.albums
        Place.MOOD -> library.moods
        Place.GENRE -> library.genres
        else -> library.playlists
    }.collectAsState()
    val loaded by remember(route) {
        when (route.place) {
            Place.ARTIST -> library.artistSongs(route.id)
            Place.ALBUM -> library.albumSongs(route.id)
            Place.MOOD, Place.GENRE -> library.tagSongs(route.id)
            else -> library.playlistSongs(route.id)
        }
    }.collectAsState(initial = null)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(emptyList<Long>()) }

    val songs = loaded ?: return
    val group = groups?.find { it.id == route.id }
    // A mood or genre is gone once its last song has lost the tag.
    val gone = groups != null && group == null
    LaunchedEffect(gone) { if (gone && actions.navigator.route == route) actions.navigator.back() }
    fun category(song: LibrarySong) = if (isArtist) song.album else song.artist
    val categories = remember(songs) { topGroups(songs, ::category) }
    val shown = remember(songs, picked) { songs.filter { picked == null || category(it) == picked } }
    val link = group?.youtubeId?.let {
        when (route.place) {
            Place.ARTIST -> Links.artist(it)
            Place.ALBUM -> Links.album(it)
            else -> Links.playlist(it)
        }
    }
    val name = group?.name.orEmpty()
    val request = stringResource(if (route.place == Place.PLAYLIST) R.string.request_collection else R.string.request_group, name)
    val ask = { text: String ->
        assistant.organise(text)
        actions.navigator.home(Tab.ASSISTANT)
    }
    val resources = LocalContext.current.resources
    val picks = songs.filter { it.id in selected }.distinctBy { it.id }.map { stringResource(R.string.song_by, it.title, it.artist) }
    val move = stringResource(R.string.request_songs, name, picks.joinToString(", "))

    BackHandler(selected.isNotEmpty()) { selected = emptyList() }

    Box(Modifier.fillMaxSize()) {
        Column {
            TopBar("", onBack = actions.navigator::back) {
                var menu by remember { mutableStateOf(false) }
                val allSaved = stringResource(R.string.all_in_saved)
                val deleted = pluralStringResource(R.plurals.collections_deleted, 1, 1)
                Box {
                    IconAction(Icons.More, stringResource(R.string.more_options), { menu = true })
                    DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(16.dp)) {
                        if (link != null) {
                            for (player in listOf(library.player, library.player.other)) {
                                DropdownMenuItem({ Text(stringResource(R.string.open_in, player.label)) }, { menu = false; actions.play(link, player) })
                            }
                        }
                        DropdownMenuItem(
                            { Text(stringResource(R.string.add_all_to_saved)) },
                            {
                                menu = false
                                library.saveGroups(listOf(route.place to route.id)) { added, undo ->
                                    actions.notify(if (added == 0) allSaved else resources.getQuantityString(R.plurals.added_to_saved, added, added), undo)
                                }
                            },
                        )
                        if (route.place == Place.PLAYLIST) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.delete_collection)) },
                                { menu = false; library.deleteCollections(listOf(route.id)) { undo -> actions.notify(deleted, undo) } },
                            )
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
                        DescriptionCard { ask(request) }
                    }
                }
                item { ChipRow(categories, picked, { picked = it; selected = emptyList() }, Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                // The same song can be in a playlist twice, so its ID alone can't be the key.
                itemsIndexed(shown, key = { index, song -> "$index/${song.id}" }) { _, song ->
                    val select = { selected = if (song.id in selected) selected - song.id else selected + song.id }
                    SongRow(
                        song,
                        detail = if (isArtist) song.album ?: stringResource(R.string.no_album) else song.detail(),
                        selected = song.id in selected,
                        onSelect = select,
                        // While songs are being selected, the whole row does that.
                        onText = { if (selected.isEmpty()) actions.navigator.open(Route(Place.TAGS, song.id)) else select() },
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
            SelectionBar(selected.size, { selected = emptyList() }) { tint ->
                IconAction(Icons.Move, stringResource(R.string.move_with_ai), { ask(move) }, tint)
                IconAction(
                    Icons.Heart,
                    stringResource(R.string.add_to_saved),
                    {
                        // Undo must not touch songs that were saved before.
                        val added = songs.filter { it.id in selected && !it.liked }.distinctBy { it.id }
                        library.setSaved(added, true)
                        actions.notify(message, if (added.isEmpty()) null else ({ library.setSaved(added, false) }))
                        selected = emptyList()
                    },
                    tint,
                )
            }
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
private fun SongRow(song: LibrarySong, detail: String, selected: Boolean, onSelect: () -> Unit, onText: () -> Unit, onOpen: () -> Unit) {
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
            SmallCover(song.id.toInt(), song.artist, song.videoId)
            if (selected) {
                Box(Modifier.size(56.dp).background(scheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Check, null, tint = scheme.onPrimary)
                }
            }
        }
        SongText(song, detail, onText, Modifier.weight(1f))
        IconAction(Icons.Open, stringResource(R.string.open_label, song.title), onOpen)
    }
}
