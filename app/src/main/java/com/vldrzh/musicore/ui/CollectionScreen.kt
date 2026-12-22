package com.vldrzh.musicore.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibrarySong
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.manage.LibraryEdits
import com.vldrzh.musicore.sorting.SortPrompt
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.Subject
import com.vldrzh.musicore.data.SubjectKind

/** The songs of a playlist, album, mood or genre, with the main artists as categories, or of an artist, with their albums. */
@Composable
fun CollectionScreen(library: LibraryViewModel, assistant: AssistantViewModel, descriptions: DescriptionViewModel, route: Route, actions: AppActions) {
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

    val subject = Subject(
        when (route.place) {
            Place.ARTIST -> SubjectKind.ARTIST
            Place.ALBUM -> SubjectKind.ALBUM
            Place.MOOD -> SubjectKind.MOOD
            Place.GENRE -> SubjectKind.GENRE
            else -> SubjectKind.PLAYLIST
        },
        route.id,
    )
    LaunchedEffect(Unit) { descriptions.clearProblem(); descriptions.refresh() }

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
    val here: LibraryEdits.Spot? = when {
        inPlaylistNow(route) -> LibraryEdits.Spot.Collection(route.id)
        route.place == Place.MOOD -> LibraryEdits.Spot.Tag(TagKind.MOOD, name)
        route.place == Place.GENRE -> LibraryEdits.Spot.Tag(TagKind.GENRE, name)
        else -> null
    }

    BackHandler(selected.isNotEmpty()) { selected = emptyList() }

    // The user's own edits. Each can be taken back from the message.
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val isTag = route.place == Place.MOOD || route.place == Place.GENRE
    val tagKind = if (route.place == Place.MOOD) TagKind.MOOD else TagKind.GENRE
    val failed = { message: String -> actions.notify(message, null) }
    fun edit(message: String, retired: List<Pair<String, String>> = emptyList(), plan: (com.vldrzh.musicore.assistant.Library) -> com.vldrzh.musicore.assistant.ChangeSet) =
        library.edit(plan, failed, retired) { undo -> actions.notify(message, undo) }
    val allCollections by library.playlists.collectAsState()
    val allMoods by library.moods.collectAsState()
    val allGenres by library.genres.collectAsState()
    var single by rememberSaveable { mutableStateOf<Long?>(null) }
    val subs = remember(allCollections, route) { allCollections.orEmpty().filter { it.parentId == route.id && route.place == Place.PLAYLIST } }
    val parent = group?.parentId?.let { up -> allCollections?.find { it.id == up } }
    val ids = single?.let { listOf(it) } ?: selected.toList()
    val inPlaylist = route.place == Place.PLAYLIST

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
                            DropdownMenuItem({ Text(stringResource(R.string.open_in, library.player.label)) }, { menu = false; actions.play(link, null) })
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
                        if (inPlaylist || isTag) {
                            DropdownMenuItem(
                                { Text(stringResource(if (inPlaylist) R.string.rename_collection else if (tagKind == TagKind.MOOD) R.string.rename_mood else R.string.rename_genre)) },
                                { menu = false; dialog = "rename" },
                            )
                        }
                        if (isTag) {
                            DropdownMenuItem({ Text(stringResource(R.string.merge_into)) }, { menu = false; dialog = "merge" })
                            DropdownMenuItem(
                                { Text(stringResource(if (tagKind == TagKind.MOOD) R.string.delete_mood else R.string.delete_genre)) },
                                { menu = false; dialog = "delete_tag" },
                            )
                        }
                        if (inPlaylist) {
                            DropdownMenuItem({ Text(stringResource(R.string.new_sub_collection)) }, { menu = false; dialog = "sub" })
                            DropdownMenuItem(
                                { Text(stringResource(R.string.delete_collection)) },
                                { menu = false; library.deleteCollectionsEdit(listOf(route.id), failed) { undo -> actions.notify(deleted, undo) } },
                            )
                        }
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        if (parent != null) {
                            Text(
                                stringResource(R.string.inside_collection, parent.name),
                                Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.navigator.open(Route(Place.PLAYLIST, parent.id)) }.padding(vertical = 4.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val renameable = inPlaylist || isTag
                        Row(
                            Modifier.then(if (renameable) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.rename)) { dialog = "rename" } else Modifier),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(group?.name.orEmpty(), Modifier.weight(1f, fill = false).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                            if (renameable) Icon(Icons.Edit, null, Modifier.padding(start = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            pluralStringResource(R.plurals.songs, songs.size, songs.size),
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DescriptionCard(group?.description, group?.descriptionOrigin, subject, descriptions, actions) { ask(request) }
                    }
                }
                if (subs.isNotEmpty()) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.sub_collections), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            for (sub in subs) {
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                                        .clickable { actions.navigator.open(Route(Place.PLAYLIST, sub.id)) }.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(sub.name, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                                    Text(pluralStringResource(R.plurals.songs, sub.songs, sub.songs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item { ChipRow(categories, picked, { picked = it; selected = emptyList() }, Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                // The same song can be in a playlist twice, so its ID alone can't be the key.
                itemsIndexed(shown, key = { index, song -> "$index/${song.id}" }) { index, song ->
                    val select = { selected = if (song.id in selected) selected - song.id else selected + song.id }
                    SongRow(
                        song,
                        detail = if (isArtist) song.album ?: stringResource(R.string.no_album) else song.detail(),
                        selected = song.id in selected,
                        onSelect = select,
                        // While songs are being selected, the whole row does that.
                        onText = { if (selected.isEmpty()) actions.navigator.open(Route(Place.TAGS, song.id)) else select() },
                        onOpen = { actions.play(Links.song(song.videoId), null) },
                        onMenu = { single = song.id; dialog = "track" },
                        // Positions mean something only in the whole collection, and while nothing is selected.
                        onReorder = if (inPlaylist && picked == null && selected.isEmpty() && songs.size > 1) ({ steps ->
                            val to = (index + steps).coerceIn(0, songs.size - 1)
                            if (to != index) edit(resources.getString(R.string.moved)) { LibraryEdits.moveInCollection(it, route.id, index, to) }
                        }) else null,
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
            val resourcesNow = LocalContext.current.resources
            SelectionBar(selected.size, { selected = emptyList() }) { tint ->
                var more by remember { mutableStateOf(false) }
                val at = if (selected.size == 1) songs.indexOfFirst { it.id == selected.single() } else -1
                // Positions mean something only in the whole collection, not in one category of it.
                val canOrder = inPlaylist && picked == null && at >= 0
                Box {
                    IconAction(Icons.More, stringResource(R.string.more_options), { more = true }, tint)
                    DropdownMenu(more, { more = false }, shape = RoundedCornerShape(16.dp)) {
                        DropdownMenuItem({ Text(stringResource(R.string.add_to_collection)) }, { more = false; dialog = "pick" })
                        DropdownMenuItem({ Text(stringResource(R.string.edit_tags_menu)) }, { more = false; dialog = "tags" })
                        if (inPlaylist) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.remove_from_collection)) },
                                {
                                    more = false
                                    val count = ids.size
                                    edit(resourcesNow.getQuantityString(R.plurals.removed_from_collection, count, count)) { LibraryEdits.removeFromCollection(it, route.id, ids) }
                                    selected = emptyList()
                                },
                            )
                        }
                        if (canOrder && at > 0) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.move_up)) },
                                { more = false; edit(resourcesNow.getString(R.string.moved)) { LibraryEdits.moveInCollection(it, route.id, at, at - 1) } },
                            )
                        }
                        if (canOrder && at < songs.size - 1) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.move_down)) },
                                { more = false; edit(resourcesNow.getString(R.string.moved)) { LibraryEdits.moveInCollection(it, route.id, at, at + 1) } },
                            )
                        }
                    }
                }
                IconAction(Icons.Move, stringResource(R.string.move_to), { dialog = "move" }, tint)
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
        when (dialog) {
            "rename" -> NameDialog(
                if (inPlaylist) R.string.rename_collection else if (tagKind == TagKind.MOOD) R.string.rename_mood else R.string.rename_genre,
                R.string.collection_name,
                name,
                R.string.rename,
                { dialog = null },
            ) { text ->
                dialog = null
                val message = resources.getString(R.string.renamed_to, text.trim().let { if (inPlaylist) it else it.lowercase() })
                if (inPlaylist) edit(message) { LibraryEdits.renameCollection(it, route.id, text) } else edit(message, listOf(tagKind to name)) { LibraryEdits.renameTag(it, tagKind, name, text) }
            }
            "merge" -> MergeDialog(name, (if (tagKind == TagKind.MOOD) allMoods else allGenres).orEmpty(), { dialog = null }) { text ->
                dialog = null
                edit(resources.getString(R.string.merged_into, text.trim().lowercase()), listOf(tagKind to name)) { LibraryEdits.mergeTags(it, tagKind, listOf(name), text) }
            }
            "delete_tag" -> ConfirmDialog(
                stringResource(if (tagKind == TagKind.MOOD) R.string.delete_mood else R.string.delete_genre) + ": " + name,
                stringResource(R.string.delete_tag_text),
                R.string.delete,
                { dialog = null },
            ) {
                dialog = null
                edit(resources.getString(R.string.tag_deleted, name), listOf(tagKind to name)) { LibraryEdits.deleteTag(it, tagKind, name) }
            }
            "track" -> {
                val song = songs.find { it.id == single }
                if (song == null) { dialog = null; single = null } else TrackMenuDialog(
                    song,
                    inPlaylist,
                    { dialog = null; single = null },
                ) { choice ->
                    when (choice) {
                        TrackChoice.OPEN -> { dialog = null; single = null; actions.play(Links.song(song.videoId), null) }
                        TrackChoice.MOVE -> dialog = "move"
                        TrackChoice.ADD -> dialog = "pick"
                        TrackChoice.TAGS -> dialog = "tags"
                        TrackChoice.DESCRIBE -> dialog = "describe"
                        TrackChoice.DETAILS -> { dialog = null; single = null; actions.navigator.open(Route(Place.TAGS, song.id)) }
                        TrackChoice.SAVED -> {
                            dialog = null; single = null
                            library.setSaved(listOf(song), !song.liked)
                            actions.notify(resources.getString(if (song.liked) R.string.removed else R.string.added_label, song.title)) { library.setSaved(listOf(song), song.liked) }
                        }
                        TrackChoice.REMOVE -> {
                            dialog = null; single = null
                            edit(resources.getQuantityString(R.plurals.removed_from_collection, 1, 1)) { LibraryEdits.removeFromCollection(it, route.id, listOf(song.id)) }
                        }
                    }
                }
            }
            "describe" -> songs.find { it.id == single }?.let { TrackDescriptionDialog(it, descriptions) { dialog = null; single = null } }
            "move" -> MoveDialog(
                ids.size,
                allCollections.orEmpty(),
                allMoods.orEmpty(),
                allGenres.orEmpty(),
                here,
                { dialog = null; single = null },
            ) { spot, label ->
                dialog = null; single = null
                edit(resources.getString(R.string.moved_to, label)) { LibraryEdits.moveSongs(it, here, spot, ids) }
                selected = emptyList()
            }
            "sub" -> NameDialog(R.string.new_sub_collection, R.string.collection_name, "", R.string.create, { dialog = null }) { text ->
                dialog = null
                library.createSubCollection(route.id, text) { undo -> actions.notify(resources.getString(R.string.sub_collection_made, text.trim()), undo) }
            }
            "pick" -> CollectionPickerDialog(
                allCollections.orEmpty(),
                if (inPlaylist) route.id else null,
                { dialog = null; single = null },
                { target ->
                    dialog = null; single = null
                    val label = allCollections?.find { it.id == target }?.name.orEmpty()
                    edit(resources.getString(R.string.added_to_collection, label)) { LibraryEdits.addToCollection(it, target, ids) }
                    selected = emptyList()
                },
                { text ->
                    dialog = null; single = null
                    edit(resources.getString(R.string.collection_made, text.trim())) { LibraryEdits.createCollection(it, text, ids) }
                    selected = emptyList()
                },
            )
            "tags" -> TagEditDialog(
                ids.size,
                allGenres.orEmpty().map { it.name },
                (SortPrompt.MOODS + allMoods.orEmpty().map { it.name }).distinct(),
                { dialog = null; single = null },
            ) { action, kind, text ->
                dialog = null; single = null
                val clean = text.trim().lowercase()
                when (action) {
                    TagAction.ADD -> edit(resources.getString(R.string.tag_added, clean)) { LibraryEdits.addTag(it, kind, text, ids) }
                    TagAction.REMOVE -> edit(resources.getString(R.string.tag_removed, clean)) { LibraryEdits.removeTag(it, kind, text, ids) }
                }
                selected = emptyList()
            }
        }
    }
}

/**
 * What the AI or the user wrote about this collection, artist, genre or mood. Text the user edited or locked
 * is theirs, and the AI never writes it again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DescriptionCard(text: String?, origin: String?, subject: Subject, descriptions: DescriptionViewModel, actions: AppActions, onAsk: (() -> Unit)? = null) {
    val mine = origin == Origin.USER
    val writing = subject in descriptions.busy
    var editing by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().padding(top = 16.dp), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (text != null) {
                if (mine) Badge(stringResource(R.string.written_by_you), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.Edit)
                else Badge(stringResource(R.string.ai_written), icon = Icons.Spark)
            }
            Text(text ?: stringResource(R.string.no_description), style = MaterialTheme.typography.bodyLarge)
            if (text != null && !mine) Text(stringResource(R.string.description_caution), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            descriptions.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!mine) {
                    FilledTonalButton(
                        { if (descriptions.hasKey) descriptions.again(subject) else actions.navigator.open(settingsRoute(SettingsPage.AI)) },
                        enabled = !writing,
                        contentPadding = PaddingValues(start = 16.dp, end = 20.dp),
                    ) {
                        Icon(if (text == null) Icons.Spark else Icons.Refresh, null, Modifier.size(18.dp))
                        Text(
                            stringResource(if (writing) R.string.writing else if (!descriptions.hasKey) R.string.add_key else if (text == null) R.string.write_description else R.string.write_again),
                            Modifier.padding(start = 8.dp),
                        )
                    }
                }
                TextButton({ editing = true }) { Text(stringResource(if (text == null) R.string.write_myself else R.string.edit)) }
                if (text != null) {
                    TextButton({ descriptions.lock(subject, !mine) }) { Text(stringResource(if (mine) R.string.unlock_description else R.string.lock_description)) }
                }
                if (onAsk != null) TextButton(onAsk) { Text(stringResource(R.string.edit_with_ai)) }
            }
        }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(text.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.edit_description)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8)
                    Text(stringResource(R.string.edit_locks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton({ descriptions.edit(subject, draft); editing = false }) { Text(stringResource(R.string.save_text)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SongRow(song: LibrarySong, detail: String, selected: Boolean, onSelect: () -> Unit, onText: () -> Unit, onOpen: () -> Unit, onMenu: () -> Unit, onReorder: ((steps: Int) -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) scheme.surfaceContainerHigh else Color.Transparent)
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
                Box(Modifier.size(56.dp).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Check, null, tint = scheme.onPrimaryContainer)
                }
            }
        }
        SongText(song, detail, onText, Modifier.weight(1f), onLongClick = onMenu)
        IconAction(Icons.Open, stringResource(R.string.open_label, song.title), onOpen)
        if (onReorder != null) DragHandle(song.title, onReorder)
    }
}

/** Drag up or down to move a song in its collection; the new place is worked out from how far the finger went. */
@Composable
private fun DragHandle(title: String, onReorder: (steps: Int) -> Unit) {
    var dy by remember { mutableStateOf(0f) }
    val row = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.toPx() }
    val label = stringResource(R.string.drag_to_reorder, title)
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).semantics { contentDescription = label }
            .pointerInput(row) {
                detectDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = { onReorder((dy / row).let { kotlin.math.round(it).toInt() }); dy = 0f },
                    onDragCancel = { dy = 0f },
                ) { change, drag -> change.consume(); dy += drag.y }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Menu, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

private fun inPlaylistNow(route: Route) = route.place == Place.PLAYLIST

/** What a long press on a song offers. */
enum class TrackChoice { OPEN, MOVE, ADD, TAGS, DESCRIBE, DETAILS, SAVED, REMOVE }

/** The options of one song, which a long press on its row opens. */
@Composable
fun TrackMenuDialog(song: LibrarySong, inPlaylist: Boolean, onDismiss: () -> Unit, onChoose: (TrackChoice) -> Unit) {
    val rows = buildList {
        add(TrackChoice.OPEN to stringResource(R.string.open_label, song.title))
        add(TrackChoice.MOVE to stringResource(R.string.move_to))
        add(TrackChoice.ADD to stringResource(R.string.add_to_collection))
        add(TrackChoice.TAGS to stringResource(R.string.edit_genres_moods))
        add(TrackChoice.DESCRIBE to stringResource(R.string.song_description))
        add(TrackChoice.DETAILS to stringResource(R.string.edit_tags))
        add(TrackChoice.SAVED to stringResource(if (song.liked) R.string.remove_from_saved_menu else R.string.add_to_saved_menu))
        if (inPlaylist) add(TrackChoice.REMOVE to stringResource(R.string.remove_from_collection))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Column { Text(song.title, maxLines = 2); Text(song.detail(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) } },
        text = {
            Column {
                for ((choice, label) in rows) {
                    Text(label, Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onChoose(choice) }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Edits the description of one song, which is then the user's own and locked against the AI. */
@Composable
fun TrackDescriptionDialog(song: LibrarySong, descriptions: DescriptionViewModel, onDismiss: () -> Unit) {
    val current by remember(song.id) { descriptions.trackDescription(song.id) }.collectAsState(initial = null)
    var draft by rememberSaveable(song.id, current?.text) { mutableStateOf(current?.text.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.song_description)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8)
                Text(stringResource(R.string.edit_locks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ descriptions.edit(Subject(SubjectKind.TRACK, song.id), draft); onDismiss() }) { Text(stringResource(R.string.save_text)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
