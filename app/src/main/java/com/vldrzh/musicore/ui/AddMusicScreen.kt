package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.albumKey
import com.vldrzh.musicore.youtube.AlbumHit
import com.vldrzh.musicore.youtube.ArtistHit
import com.vldrzh.musicore.youtube.FoundSong

/** Finds a song on YouTube Music, by name or by link. */
@Composable
fun AddMusicScreen(add: AddMusicViewModel, actions: AppActions) {
    val inLibrary by add.videoIds.collectAsState(initial = emptyList())
    val known = remember(inLibrary) { inLibrary.toHashSet() }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val search = {
        focus.clearFocus()
        add.search()
    }
    val typeIn = {
        add.typeIn()
        actions.navigator.open(Route(Place.ADD_DETAILS))
    }
    LaunchedEffect(Unit) { if (add.search == SearchState.Idle) field.requestFocus() }

    val libraryAlbums by add.albumKeys.collectAsState(initial = emptySet())
    val picked = add.selection
    val chosen = remember(picked) { picked.map { it.videoId }.toHashSet() }
    val pickedAlbums = add.pickedAlbums
    val pickedArtists = add.pickedArtists
    val bulk = add.bulk
    val resources = LocalContext.current.resources
    LaunchedEffect(bulk) { if (bulk is BulkState.Failed) actions.notify(bulk.reason, null) }
    val addSelected = { sortWithAi: Boolean ->
        focus.clearFocus()
        add.addPicked(sortWithAi) { added, sorted, undo ->
            actions.notify(
                when {
                    added == 0 -> resources.getString(R.string.songs_known)
                    sorted > 0 -> resources.getQuantityString(R.plurals.songs_added_sorted, added, added, sorted)
                    else -> resources.getQuantityString(R.plurals.songs_added, added, added)
                },
                undo,
            )
        }
    }

    Box(Modifier.navigationBarsPadding().imePadding()) {
    Column {
        TopBar(stringResource(R.string.add_music), onBack = actions.navigator::back)
        PillField(
            add.query,
            { add.query = it },
            stringResource(R.string.youtube_search_hint),
            Modifier.padding(horizontal = 16.dp).focusRequester(field),
            onDone = search,
            leading = { Icon(Icons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailing = if (add.query.isEmpty()) null else ({
                IconAction(Icons.Close, stringResource(R.string.clear_search), { add.clearSearch(); field.requestFocus() })
            }),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip(stringResource(R.string.kind_songs), add.kind == SearchKind.SONGS) { add.showKind(SearchKind.SONGS) }
            SelectChip(stringResource(R.string.kind_albums), add.kind == SearchKind.ALBUMS) { add.showKind(SearchKind.ALBUMS) }
            SelectChip(stringResource(R.string.kind_artists), add.kind == SearchKind.ARTISTS) { add.showKind(SearchKind.ARTISTS) }
        }
        when (val state = add.search) {
            SearchState.Idle -> EmptyState(stringResource(R.string.add_intro)) { TypeInButton(typeIn) }
            SearchState.Searching ->
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            SearchState.Failed -> EmptyState(stringResource(R.string.youtube_failed)) {
                TextButton(search) { Text(stringResource(R.string.try_again)) }
                TypeInButton(typeIn)
            }
            is SearchState.FoundAlbums ->
                if (state.albums.isEmpty()) {
                    EmptyState(stringResource(R.string.youtube_no_albums)) { }
                } else {
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(state.albums, key = { it.browseId }) { hit ->
                            val title = hit.title
                            val artist = hit.details.firstOrNull { it.length > 0 && it != "Album" && it != "EP" && it != "Single" && !it.all(Char::isDigit) }
                            val known = albumKey(title, artist.orEmpty()) in libraryAlbums || albumKey(title, artist.orEmpty()) in add.addedAlbums
                            PickRow(hit.browseId, title, hit.details.filter { it.isNotEmpty() }.joinToString(" · "), hit.picture, known, pickedAlbums.any { it.browseId == hit.browseId }) { add.toggle(hit) }
                        }
                    }
                }
            is SearchState.FoundArtists ->
                if (state.artists.isEmpty()) {
                    EmptyState(stringResource(R.string.youtube_no_artists)) { }
                } else {
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item { Text(stringResource(R.string.artist_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp)) }
                        items(state.artists, key = { it.channelId }) { hit ->
                            PickRow(hit.channelId, hit.name, hit.details.joinToString(" · "), hit.picture, false, pickedArtists.any { it.channelId == hit.channelId }) { add.toggle(hit) }
                        }
                    }
                }
            is SearchState.Found ->
                if (state.songs.isEmpty()) {
                    EmptyState(stringResource(R.string.youtube_empty)) { TypeInButton(typeIn) }
                } else {
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(state.songs, key = { it.videoId }) { song ->
                            FoundRow(song, song.videoId in known, song.videoId in chosen, { add.toggle(song) }) {
                                focus.clearFocus()
                                add.pick(song)
                                actions.navigator.open(Route(Place.ADD_DETAILS))
                            }
                        }
                        item {
                            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) { TypeInButton(typeIn) }
                        }
                    }
                }
        }
    }
    AnimatedVisibility(
        add.pickedCount > 0,
        Modifier.align(Alignment.BottomCenter).padding(16.dp),
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        val working = bulk == BulkState.Working
        SelectionBar(add.pickedCount, { if (!working) add.clearPicked() }) { tint ->
            if (working) {
                CircularProgressIndicator(Modifier.size(24.dp), color = tint, strokeWidth = 2.dp)
            } else {
                IconAction(Icons.Spark, stringResource(R.string.add_sort_ai), { addSelected(true) }, tint)
                IconAction(Icons.Plus, stringResource(R.string.add_selected), { addSelected(false) }, tint)
            }
        }
    }
    }
}

/** An album or artist from search: tapping picks it together with others. */
@Composable
private fun PickRow(id: String, title: String, detail: String, picture: String?, known: Boolean, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
            .clickable(enabled = !known, onClick = onSelect)
            .heightIn(min = 72.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallCover(id.hashCode(), title, id, picture)
        RowText(title, detail, Modifier.weight(1f).padding(horizontal = 12.dp))
        if (known) {
            Badge(stringResource(R.string.in_library), icon = Icons.Check)
            Spacer(Modifier.width(8.dp))
        } else {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                if (selected) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                } else {
                    Icon(Icons.Plus, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun TypeInButton(onClick: () -> Unit) {
    TextButton(onClick) { Text(stringResource(R.string.type_in)) }
}

@Composable
private fun FoundRow(song: FoundSong, known: Boolean, selected: Boolean, onSelect: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
            .clickable(enabled = !known, onClick = onClick)
            .heightIn(min = 72.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallCover(song.videoId.hashCode(), song.artist, song.videoId)
        RowText(song.title, song.detail(), Modifier.weight(1f).padding(horizontal = 12.dp))
        if (known) {
            Badge(stringResource(R.string.in_library), icon = Icons.Check)
            Spacer(Modifier.width(8.dp))
        } else {
            // Tapping the row opens the details of this one song; this box picks it together with others.
            val label = stringResource(R.string.select_label, song.title)
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                    .toggleable(selected, role = Role.Checkbox, onValueChange = { onSelect() })
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                } else {
                    Icon(Icons.Plus, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun FoundSong.detail(): String {
    val length = durationMs?.let { "%d:%02d".format(it / 60_000, it / 1000 % 60) }
    return listOfNotNull(artist, album, length).joinToString(" · ")
}

/** The song's details and tags, before it goes into the library. */
@Composable
fun AddDetailsScreen(add: AddMusicViewModel, actions: AppActions) {
    val known by add.videoIds.collectAsState(initial = emptyList())
    val libraryGenres by add.genres.collectAsState(initial = emptyList())
    val draft = add.draft
    val inLibrary = draft.videoId in known
    val added = stringResource(R.string.song_added, draft.title.trim())
    val alreadyThere = stringResource(R.string.song_known, draft.title.trim())

    Column(Modifier.navigationBarsPadding().imePadding()) {
        TopBar(stringResource(R.string.add_song), onBack = actions.navigator::back)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (draft.found == null) {
                val wrong = draft.link.isNotBlank() && draft.videoId == null
                DraftField(
                    R.string.link,
                    draft.link,
                    { add.draft = draft.copy(link = it) },
                    KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    error = wrong || inLibrary,
                    note = stringResource(if (inLibrary) R.string.link_known else if (wrong) R.string.link_wrong else R.string.link_note),
                )
            }
            val names = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next)
            DraftField(R.string.song_title, draft.title, { add.draft = draft.copy(title = it) }, names)
            DraftField(R.string.song_artist, draft.artist, { add.draft = draft.copy(artist = it) }, names)
            DraftField(R.string.song_album, draft.album, { add.draft = draft.copy(album = it) }, names)

            TagPicker(
                draft.tags,
                libraryGenres,
                { add.draft = draft.copy(tags = it) },
                onWrite = {
                    add.writeTags(draft.title, draft.artist, draft.album) { genres, moods ->
                        add.draft = add.draft.copy(tags = add.draft.tags.merged(genres, moods))
                    }
                },
                writing = add.writingTags,
                problem = add.tagProblem,
            )

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .toggleable(draft.liked, role = Role.Switch, onValueChange = { add.draft = draft.copy(liked = it) })
                    .heightIn(min = 56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.add_to_saved), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(draft.liked, onCheckedChange = null)
            }
        }
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            BigButton(stringResource(R.string.add_to_library), enabled = draft.complete && !inLibrary) {
                add.add { undo ->
                    actions.navigator.back()
                    actions.notify(if (undo == null) alreadyThere else added, undo)
                }
            }
        }
    }
}

@Composable
private fun DraftField(
    @StringRes label: Int,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardOptions,
    error: Boolean = false,
    note: String? = null,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
        label = { Text(stringResource(label)) },
        supportingText = if (note == null) null else ({ Text(note) }),
        isError = error,
        keyboardOptions = keyboard,
    )
}
