package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.data.Origin
import com.vldrzh.musicore.data.Subject
import com.vldrzh.musicore.data.SubjectKind
import androidx.compose.runtime.remember
import com.vldrzh.musicore.data.SongTag
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.sorting.SortPrompt

/** A song's tags while the user edits them. */
data class TagDraft(
    val genres: List<String> = emptyList(),
    val genreInput: String = "",
    val moods: List<String> = emptyList(),
) {
    constructor(tags: List<SongTag>) : this(
        genres = tags.filter { it.kind == TagKind.GENRE }.map { it.name },
        moods = tags.filter { it.kind == TagKind.MOOD }.map { it.name },
    )

    /** Adds genres and moods, such as the AI's, to what is there; moods outside the list are left out. */
    fun merged(newGenres: List<String>, newMoods: List<String>): TagDraft =
        copy(genres = (genres + newGenres).distinct(), moods = (moods + newMoods.filter { it in SortPrompt.MOODS }).distinct())

    /** Adds what is typed in the genre field. Genres are lowercase, as the AI writes them. */
    fun withTypedGenres(): TagDraft {
        val typed = genreInput.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return copy(genres = (genres + typed).distinct(), genreInput = "")
    }

    /** The tags to save. Those that were there [before] keep their origin, and new ones are the user's. */
    fun toTags(before: List<SongTag>): List<SongTag> {
        val ready = withTypedGenres()
        return (ready.genres.map { TagKind.GENRE to it } + ready.moods.map { TagKind.MOOD to it }).map { (kind, name) ->
            before.find { it.kind == kind && it.name == name } ?: SongTag(kind, name, Origin.USER)
        }
    }

    companion object {
        val Saver: Saver<TagDraft?, Any> = Saver(
            save = { draft -> draft?.let { arrayListOf(ArrayList(it.genres), it.genreInput, ArrayList(it.moods)) } },
            restore = { saved ->
                val (genres, input, moods) = saved as List<*>
                TagDraft((genres as List<*>).map { it as String }, input as String, (moods as List<*>).map { it as String })
            },
        )
    }
}

/** Changes the genres and moods of a song in the library. */
@Composable
fun EditTagsScreen(library: LibraryViewModel, add: AddMusicViewModel, descriptions: DescriptionViewModel, songId: Long, actions: AppActions) {
    val description by remember(songId) { descriptions.trackDescription(songId) }.collectAsState(initial = null)
    val songs by library.songs.collectAsState()
    val libraryGenres by add.genres.collectAsState(initial = emptyList())
    val before by produceState<List<SongTag>?>(null, songId) { value = library.songTags(songId) }
    var draft by rememberSaveable(stateSaver = TagDraft.Saver) { mutableStateOf(null) }
    LaunchedEffect(before) { before?.let { if (draft == null) draft = TagDraft(it) } }

    val song = songs?.find { it.id == songId }
    val old = before
    val shown = draft
    Column(Modifier.navigationBarsPadding().imePadding()) {
        TopBar(stringResource(R.string.edit_tags), onBack = actions.navigator::back)
        if (song == null || old == null || shown == null) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallCover(song.id.toInt(), song.artist, song.videoId)
                RowText(song.title, song.detail(), Modifier.weight(1f).padding(start = 12.dp))
            }
            DescriptionCard(description?.text, description?.origin, Subject(SubjectKind.TRACK, songId), descriptions, actions)
            TagPicker(
                shown,
                libraryGenres,
                { draft = it },
                onWrite = { add.writeTags(song.title, song.artist, song.album.orEmpty()) { genres, moods -> draft = (draft ?: shown).merged(genres, moods) } },
                writing = add.writingTags,
                problem = add.tagProblem,
            )
        }
        val saved = stringResource(R.string.tags_saved, song.title)
        val tags = shown.toTags(old)
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            BigButton(stringResource(R.string.save_tags), enabled = tags.toSet() != old.toSet()) {
                library.setTags(songId, tags)
                actions.navigator.back()
                actions.notify(saved) { library.setTags(songId, old) }
            }
        }
    }
}

/** Fields for genres, which can be anything, and moods, which come from the AI's list. */
@Composable
fun TagPicker(
    draft: TagDraft,
    libraryGenres: List<String>,
    onChange: (TagDraft) -> Unit,
    /** Lets the AI write the tags; null leaves the button out. */
    onWrite: (() -> Unit)? = null,
    writing: Boolean = false,
    problem: String? = null,
) {
    if (onWrite != null) {
        FilledTonalButton(onWrite, enabled = !writing, contentPadding = PaddingValues(start = 16.dp, end = 20.dp)) {
            if (writing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Spark, null, Modifier.size(18.dp))
            Text(stringResource(if (writing) R.string.writing_tags else R.string.write_tags_ai), Modifier.padding(start = 8.dp))
        }
        if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    Heading(R.string.genres)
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
    // Picked genres first, then ones from the library that fit what is being typed.
    val typed = draft.genreInput.trim().lowercase()
    val suggested = libraryGenres.filter { it !in draft.genres && typed in it }.take(8)
    if (draft.genres.isNotEmpty() || suggested.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (genre in draft.genres) SelectChip(genre, true, { onChange(draft.copy(genres = draft.genres - genre)) })
            for (genre in suggested) SelectChip(genre, false, { onChange(draft.copy(genres = draft.genres + genre, genreInput = "")) })
        }
    }

    Heading(R.string.moods)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (mood in SortPrompt.MOODS) {
            val selected = mood in draft.moods
            SelectChip(mood, selected, { onChange(draft.copy(moods = if (selected) draft.moods - mood else draft.moods + mood)) })
        }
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
