package com.vldrzh.musicore.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibraryGroup
import com.vldrzh.musicore.data.TagKind
import com.vldrzh.musicore.manage.LibraryEdits

/** Asks for one line of text, such as a new name. */
@Composable
fun NameDialog(@androidx.annotation.StringRes title: Int, @androidx.annotation.StringRes label: Int, initial: String, confirm: Int, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val ready = name.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { PillField(name, { name = it }, stringResource(label), imeAction = ImeAction.Done, onDone = { if (ready) onDone(name) }) },
        confirmButton = { TextButton({ onDone(name) }, enabled = ready) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Asks which collection to add songs to, or for the name of a new one. */
@Composable
fun CollectionPickerDialog(collections: List<LibraryGroup>, exclude: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit, onNew: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_collection)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PillField(name, { name = it }, stringResource(R.string.new_collection), imeAction = ImeAction.Done, onDone = { if (name.isNotBlank()) onNew(name) })
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(collections.filter { it.id != exclude }, key = { it.id }) { group ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(group.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Text(collectionPath(group, collections), Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                pluralStringResource(R.plurals.songs, group.songs, group.songs),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onNew(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** What to do with a genre or mood on the selected songs. */
enum class TagAction { ADD, REMOVE }

/** Asks which genre or mood to add to the selected songs, or to take off them. */
@Composable
fun TagEditDialog(count: Int, genres: List<String>, moods: List<String>, onDismiss: () -> Unit, onDone: (TagAction, kind: String, name: String) -> Unit) {
    var action by rememberSaveable { mutableStateOf(TagAction.ADD) }
    var kind by rememberSaveable { mutableStateOf(TagKind.GENRE) }
    var name by rememberSaveable { mutableStateOf("") }
    val known = if (kind == TagKind.GENRE) genres else moods
    val typed = name.trim().lowercase()
    val suggestions = known.filter { typed in it }.take(24)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.edit_tags_of, count, count)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip(stringResource(R.string.add_tag), action == TagAction.ADD, { action = TagAction.ADD })
                    SelectChip(stringResource(R.string.remove_tag), action == TagAction.REMOVE, { action = TagAction.REMOVE })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip(stringResource(R.string.genre), kind == TagKind.GENRE, { kind = TagKind.GENRE; name = "" })
                    SelectChip(stringResource(R.string.mood), kind == TagKind.MOOD, { kind = TagKind.MOOD; name = "" })
                }
                PillField(
                    name,
                    { name = it },
                    stringResource(if (action == TagAction.ADD) R.string.tag_name_new else R.string.tag_name),
                    imeAction = ImeAction.Done,
                    onDone = { if (typed.isNotEmpty()) onDone(action, kind, name) },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (suggestion in suggestions) SelectChip(suggestion, suggestion == typed, { name = suggestion })
                }
            }
        },
        confirmButton = { TextButton({ onDone(action, kind, name) }, enabled = typed.isNotEmpty()) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Asks which other genre or mood to merge into, or for a new name. */
@Composable
fun MergeDialog(name: String, others: List<LibraryGroup>, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var target by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.merge_title, name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.merge_note), style = MaterialTheme.typography.bodyMedium)
                PillField(target, { target = it }, stringResource(R.string.tag_name_new), imeAction = ImeAction.Done, onDone = { if (target.isNotBlank()) onDone(target) })
                val typed = target.trim().lowercase()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (other in others.filter { it.name != name && typed in it.name }.take(30)) SelectChip(other.name, other.name == typed, { target = other.name })
                }
            }
        },
        confirmButton = { TextButton({ onDone(target) }, enabled = target.isNotBlank()) { Text(stringResource(R.string.merge)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The name of a collection with the ones it sits inside, such as "Focus › Drone". */
fun collectionPath(group: LibraryGroup, all: List<LibraryGroup>): String {
    val names = mutableListOf(group.name)
    var up = group.parentId
    var guard = 0
    while (up != null && guard++ < 8) {
        val parent = all.find { it.id == up } ?: break
        names.add(0, parent.name)
        up = parent.parentId
    }
    return names.joinToString(" › ")
}

/** Where songs can go: a collection, a mood or a genre, each an existing one or a new one. */
private enum class Target(val label: Int) { COLLECTION(R.string.collection), MOOD(R.string.mood), GENRE(R.string.genre) }

/**
 * Asks where to put songs, by hand: pick a collection, mood or genre, or type a name to make a new one.
 * [from] is left out of the list, as the songs are leaving it.
 */
@Composable
fun MoveDialog(
    count: Int,
    collections: List<LibraryGroup>,
    moods: List<LibraryGroup>,
    genres: List<LibraryGroup>,
    from: LibraryEdits.Spot?,
    onDismiss: () -> Unit,
    onMove: (LibraryEdits.Spot, label: String) -> Unit,
) {
    var target by rememberSaveable { mutableStateOf(Target.COLLECTION) }
    var typed by rememberSaveable { mutableStateOf("") }
    val query = typed.trim()
    val options: List<Pair<LibraryEdits.Spot, String>> = when (target) {
        Target.COLLECTION -> collections.map { LibraryEdits.Spot.Collection(it.id) as LibraryEdits.Spot to collectionPath(it, collections) }
        Target.MOOD -> moods.map { LibraryEdits.Spot.Tag(TagKind.MOOD, it.name) as LibraryEdits.Spot to it.name }
        Target.GENRE -> genres.map { LibraryEdits.Spot.Tag(TagKind.GENRE, it.name) as LibraryEdits.Spot to it.name }
    }.filter { it.first != from }.sortedBy { it.second.lowercase() }
    val shown = options.filter { query.isEmpty() || it.second.contains(query, ignoreCase = true) }
    val exact = options.any { it.second.equals(query, ignoreCase = true) }
    val fresh: LibraryEdits.Spot? = when {
        query.isEmpty() || exact -> null
        target == Target.COLLECTION -> LibraryEdits.Spot.NewCollection(query)
        else -> LibraryEdits.Spot.Tag(if (target == Target.MOOD) TagKind.MOOD else TagKind.GENRE, query.lowercase())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.move_songs_to, count, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in Target.entries) SelectChip(stringResource(t.label), target == t, { target = t })
                }
                PillField(
                    typed,
                    { typed = it },
                    stringResource(R.string.search_or_new_name),
                    imeAction = ImeAction.Done,
                    onDone = { fresh?.let { onMove(it, query) } },
                )
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    if (fresh != null) {
                        item {
                            Text(
                                stringResource(R.string.create_and_move, query),
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onMove(fresh, query) }.padding(vertical = 12.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    items(shown, key = { it.first.toString() }) { (spot, label) ->
                        Text(
                            label,
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onMove(spot, label) }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
