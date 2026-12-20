package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.R
import com.vldrzh.musicore.sorting.SortPrompt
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

    Column(Modifier.navigationBarsPadding().imePadding()) {
        TopBar(stringResource(R.string.add_music), onBack = actions.navigator::back)
        PillField(
            add.query,
            { add.query = it },
            stringResource(R.string.youtube_search_hint),
            Modifier.padding(horizontal = 16.dp).focusRequester(field),
            onDone = search,
            leading = { Icon(Icons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailing = if (add.query.isEmpty()) null else ({
                IconAction(Icons.Close, stringResource(R.string.clear_search), { add.startOver(); field.requestFocus() })
            }),
        )
        when (val state = add.search) {
            SearchState.Idle -> EmptyState(stringResource(R.string.add_intro)) { TypeInButton(typeIn) }
            SearchState.Searching ->
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            SearchState.Failed -> EmptyState(stringResource(R.string.youtube_failed)) {
                TextButton(search) { Text(stringResource(R.string.try_again)) }
                TypeInButton(typeIn)
            }
            is SearchState.Found ->
                if (state.songs.isEmpty()) {
                    EmptyState(stringResource(R.string.youtube_empty)) { TypeInButton(typeIn) }
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(state.songs, key = { it.videoId }) { song ->
                            FoundRow(song, song.videoId in known) {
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
}

@Composable
private fun TypeInButton(onClick: () -> Unit) {
    TextButton(onClick) { Text(stringResource(R.string.type_in)) }
}

@Composable
private fun FoundRow(song: FoundSong, known: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = !known, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallCover(song.videoId.hashCode(), song.artist, song.videoId)
        RowText(song.title, song.detail(), Modifier.weight(1f).padding(horizontal = 12.dp))
        if (known) {
            Badge(stringResource(R.string.in_library), icon = Icons.Check)
        } else {
            Icon(Icons.Plus, stringResource(R.string.add_to_library), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

            Heading(R.string.genres)
            GenrePicker(draft, libraryGenres) { add.draft = it }

            Heading(R.string.moods)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mood in SortPrompt.MOODS) {
                    val selected = mood in draft.moods
                    SelectChip(mood, selected, { add.draft = draft.copy(moods = if (selected) draft.moods - mood else draft.moods + mood) })
                }
            }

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

/** Picked genres first, then ones from the library that fit what is being typed. */
@Composable
private fun GenrePicker(draft: SongDraft, libraryGenres: List<String>, onChange: (SongDraft) -> Unit) {
    OutlinedTextField(
        draft.genreInput,
        { text ->
            val changed = draft.copy(genreInput = text)
            // A comma finishes a genre, as Enter does.
            onChange(if (text.endsWith(',')) changed.withTypedGenres() else changed)
        },
        Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        label = { Text(stringResource(R.string.add_genre)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions {
            if (draft.genreInput.isBlank()) defaultKeyboardAction(ImeAction.Done) else onChange(draft.withTypedGenres())
        },
        trailingIcon = if (draft.genreInput.isBlank()) null else ({
            IconAction(Icons.Plus, stringResource(R.string.add_genre), { onChange(draft.withTypedGenres()) })
        }),
    )
    val typed = draft.genreInput.trim().lowercase()
    val suggested = libraryGenres.filter { it !in draft.genres && typed in it }.take(8)
    if (draft.genres.isEmpty() && suggested.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (genre in draft.genres) SelectChip(genre, true, { onChange(draft.copy(genres = draft.genres - genre)) })
        for (genre in suggested) SelectChip(genre, false, { onChange(draft.copy(genres = draft.genres + genre, genreInput = "")) })
    }
}

@Composable
private fun Heading(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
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
