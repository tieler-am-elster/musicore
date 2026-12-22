@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibraryGroup
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.manage.LibraryEdits

private enum class Shelf(@StringRes val label: Int, val place: Place) {
    COLLECTIONS(R.string.collections, Place.PLAYLIST),
    ALBUMS(R.string.albums, Place.ALBUM),
    MOODS(R.string.moods, Place.MOOD),
    GENRES(R.string.genres, Place.GENRE),
    ARTISTS(R.string.artists, Place.ARTIST),
}

private data class Tile(val place: Place, val group: LibraryGroup) {
    val key: String get() = "$place:${group.id}"
}

@Composable
fun LibraryScreen(library: LibraryViewModel, assistant: AssistantViewModel, add: AddMusicViewModel, descriptions: DescriptionViewModel, actions: AppActions) {
    val playlists by library.playlists.collectAsState()
    val albums by library.albums.collectAsState()
    val artists by library.artists.collectAsState()
    val moods by library.moods.collectAsState()
    val genres by library.genres.collectAsState()
    val context = LocalContext.current
    var shelf by rememberSaveable { mutableStateOf(Shelf.COLLECTIONS) }
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim()
    val addMusic = {
        add.startOver()
        actions.navigator.open(Route(Place.ADD))
    }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    val groups = listOf(playlists, albums, moods, genres, artists) // In the order of Shelf.
    val tiles = remember(groups, shelf, search) {
        Shelf.entries.filter { search.isNotEmpty() || it == shelf }
            .flatMap { from ->
                // Sub-collections are found inside their collection, or by searching.
                groups[from.ordinal].orEmpty().filter { from != Shelf.COLLECTIONS || search.isNotEmpty() || it.parentId == null }.map { Tile(from.place, it) }
            }
            .filter { it.group.name.contains(search, ignoreCase = true) }
    }
    val songs = if (search.isEmpty()) emptyList() else library.songs.collectAsState().value
    val foundSongs = remember(songs, search) { if (search.isEmpty()) emptyList() else songs.orEmpty().filter { it.matches(search) } }

    // What was selected may be gone by now, such as a collection deleted from its own screen.
    val chosen = tiles.filter { it.key in selected }
    fun toggle(tile: Tile) {
        selected = if (tile.key in selected) selected - tile.key else selected + tile.key
    }
    BackHandler(selected.isNotEmpty()) { selected = emptyList() }

    Box(Modifier.fillMaxSize()) {
        Column {
            TopBar(stringResource(R.string.library)) {
                IconAction(Icons.Import, stringResource(R.string.import_music), { actions.navigator.open(Route(Place.IMPORT)) })
                IconAction(Icons.Stats, stringResource(R.string.statistics), { actions.navigator.open(Route(Place.STATS)) })
                IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
            }
            PillField(
                query,
                { query = it },
                stringResource(R.string.search_hint),
                Modifier.padding(horizontal = 16.dp),
                leading = { Icon(Icons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailing = if (query.isEmpty()) null else ({ IconAction(Icons.Close, stringResource(R.string.clear_search), { query = "" }) }),
            )
            // Search looks at everything, so no shelf is selected while it is in use.
            LazyRow(Modifier.padding(vertical = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Shelf.entries) {
                    SelectChip(stringResource(it.label), search.isEmpty() && it == shelf, { shelf = it; query = ""; selected = emptyList() })
                }
            }
            when {
                groups.any { it == null } || songs == null -> Unit // Still reading the database.
                tiles.isNotEmpty() || foundSongs.isNotEmpty() -> LazyVerticalGrid(
                    GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(tiles, key = { _, tile -> tile.key }) { index, tile ->
                        GroupTile(
                            index,
                            tile.group,
                            tile.key in selected,
                            onClick = { if (selected.isEmpty()) actions.navigator.open(Route(tile.place, tile.group.id)) else toggle(tile) },
                            onSelect = { toggle(tile) },
                        )
                    }
                    if (foundSongs.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(R.string.songs_label),
                                Modifier.padding(top = 8.dp).semantics { heading() },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(foundSongs, key = { "song${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { HeartSongRow(it, library, descriptions, actions) }
                    }
                }
                search.isNotEmpty() -> EmptyState(stringResource(R.string.search_empty, search))
                artists.isNullOrEmpty() -> EmptyState(stringResource(R.string.library_empty)) {
                    Button({ actions.navigator.open(Route(Place.IMPORT)) }) { Text(stringResource(R.string.import_music)) }
                    TextButton(addMusic) { Text(stringResource(R.string.add_music)) }
                }
                shelf == Shelf.ALBUMS -> EmptyState(stringResource(R.string.albums_empty))
                shelf == Shelf.MOODS -> EmptyState(stringResource(R.string.moods_empty)) { SortButton(actions) }
                shelf == Shelf.GENRES -> EmptyState(stringResource(R.string.genres_empty)) { SortButton(actions) }
                else -> EmptyState(stringResource(R.string.collections_empty))
            }
        }
        val deletable = chosen.isNotEmpty() && chosen.all { it.place == Place.PLAYLIST }
        AnimatedVisibility(
            chosen.isNotEmpty(),
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            val allSaved = stringResource(R.string.all_in_saved)
            SelectionBar(chosen.size, { selected = emptyList() }) { tint ->
                IconAction(
                    Icons.Heart,
                    stringResource(R.string.add_all_to_saved),
                    {
                        library.saveGroups(chosen.map { it.place to it.group.id }) { added, undo ->
                            actions.notify(if (added == 0) allSaved else context.resources.getQuantityString(R.plurals.added_to_saved, added, added), undo)
                        }
                        selected = emptyList()
                    },
                    tint,
                )
                val only = chosen.singleOrNull()
                if (only != null && only.place in listOf(Place.PLAYLIST, Place.MOOD, Place.GENRE)) {
                    IconAction(Icons.Edit, stringResource(R.string.rename), { renaming = true }, tint)
                }
                if (deletable) {
                    IconAction(
                        Icons.Delete,
                        stringResource(R.string.delete),
                        {
                            val ids = chosen.map { it.group.id }
                            library.deleteCollections(ids) { undo ->
                                actions.notify(context.resources.getQuantityString(R.plurals.collections_deleted, ids.size, ids.size), undo)
                            }
                            selected = emptyList()
                        },
                        tint,
                    )
                }
            }
        }
        if (selected.isEmpty()) AddMenu(
            Modifier.align(Alignment.BottomEnd),
            onAsk = { assistant.organise(); actions.navigator.home(Tab.ASSISTANT) },
            onSort = { actions.navigator.open(Route(Place.SORT)) },
            onImport = { actions.navigator.open(Route(Place.IMPORT)) },
            onCreate = { naming = true },
            onAdd = addMusic,
        )
    }
    val only = chosen.singleOrNull()
    if (renaming && only != null) {
        val place = only.place
        val kind = if (place == Place.MOOD) TagKind.MOOD else TagKind.GENRE
        val old = only.group.name
        NameDialog(
            if (place == Place.PLAYLIST) R.string.rename_collection else if (place == Place.MOOD) R.string.rename_mood else R.string.rename_genre,
            R.string.collection_name,
            old,
            R.string.rename,
            { renaming = false },
        ) { text ->
            renaming = false
            selected = emptyList()
            val message = context.getString(R.string.renamed_to, text.trim().let { if (place == Place.PLAYLIST) it else it.lowercase() })
            val failed = { m: String -> actions.notify(m, null) }
            if (place == Place.PLAYLIST) library.edit({ LibraryEdits.renameCollection(it, only.group.id, text) }, failed) { undo -> actions.notify(message, undo) }
            else library.edit({ LibraryEdits.renameTag(it, kind, old, text) }, failed, listOf(kind to old)) { undo -> actions.notify(message, undo) }
        }
    }
    if (naming) NewCollectionDialog({ naming = false }) { name ->
        naming = false
        library.createCollection(name)
        shelf = Shelf.COLLECTIONS
        query = ""
    }
}

@Composable
private fun NewCollectionDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val ready = name.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_collection)) },
        text = {
            PillField(
                name,
                { name = it },
                stringResource(R.string.collection_name),
                imeAction = ImeAction.Done,
                onDone = { if (ready) onCreate(name) },
            )
        },
        confirmButton = { TextButton({ onCreate(name) }, enabled = ready) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SortButton(actions: AppActions) {
    Button({ actions.navigator.open(Route(Place.SORT)) }) { Text(stringResource(R.string.sort_with_ai)) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupTile(index: Int, group: LibraryGroup, selected: Boolean, onClick: () -> Unit, onSelect: () -> Unit) {
    val colors = coverColors(index)
    val label = stringResource(R.string.select_group, group.name)
    Column(
        Modifier.clip(RoundedCornerShape(28.dp)).combinedClickable(onLongClickLabel = label, onLongClick = onSelect, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(colors.background)
                .cornerBlob(index, colors.blob.copy(alpha = .55f), 120.dp, 24.dp)
                .clearAndSetSemantics {},
        ) {
            Text(
                initials(group.name),
                Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 10.dp),
                color = colors.ink, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp,
            )
            group.coverId?.let { Cover(it, large = true) }
            if (selected) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .8f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Check, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
            Text(group.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.songs, group.songs, group.songs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            group.description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AddMenu(
    modifier: Modifier,
    onAsk: () -> Unit,
    onSort: () -> Unit,
    onImport: () -> Unit,
    onCreate: () -> Unit,
    onAdd: () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    BackHandler(open) { open = false }
    val label = stringResource(if (open) R.string.close_menu else R.string.open_menu)
    val scheme = MaterialTheme.colorScheme
    FloatingActionButtonMenu(
        expanded = open,
        modifier = modifier,
        button = {
            ToggleFloatingActionButton(checked = open, onCheckedChange = { open = it }, containerColor = { scheme.primaryContainer }) {
                Icon(Icons.Plus, label, Modifier.graphicsLayer { rotationZ = 45f * checkedProgress }, tint = scheme.onPrimaryContainer)
            }
        },
    ) {
        val items = listOf(
            Triple(R.string.ask_ai_organise, Icons.Spark, onAsk),
            Triple(R.string.sort_with_ai, Icons.Refresh, onSort),
            Triple(R.string.import_music, Icons.Import, onImport),
            Triple(R.string.new_collection, Icons.Library, onCreate),
            Triple(R.string.add_music, Icons.Plus, onAdd),
        )
        for ((text, icon, action) in items) {
            FloatingActionButtonMenuItem(
                onClick = { open = false; action() },
                text = { Text(stringResource(text)) },
                icon = { Icon(icon, null) },
                containerColor = scheme.tertiaryContainer,
                contentColor = scheme.onTertiaryContainer,
            )
        }
    }
}
