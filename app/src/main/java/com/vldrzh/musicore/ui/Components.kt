@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.MusicoreApplication
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.LibrarySong
import com.vldrzh.musicore.manage.LibraryEdits
import com.vldrzh.musicore.sorting.SortPrompt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The prototype's top bar: 64 dp high, title at the start, icon buttons at the end. */
@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    backIcon: ImageVector = Icons.Back,
    backLabel: String = stringResource(R.string.back),
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(backIcon, backLabel, onBack)
        Text(
            title,
            Modifier.weight(1f).padding(start = if (onBack == null) 0.dp else 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, label, tint = tint) }
}

@Composable
fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = if (selected) ({ Icon(Icons.Check, null, Modifier.size(18.dp)) }) else null,
    )
}

/** "All" followed by one chip for each group; nothing when there is no choice to make. */
@Composable
fun ChipRow(groups: List<String>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    if (groups.size < 2) return
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SelectChip(stringResource(R.string.all), selected == null, { onSelect(null) }) }
        items(groups) { SelectChip(it, it == selected, { onSelect(it) }) }
    }
}

/** The groups with the most songs, largest first, for filter chips. Groups of one song aren't worth a chip. */
fun topGroups(songs: List<LibrarySong>, group: (LibrarySong) -> String?): List<String> =
    songs.mapNotNull(group).groupingBy { it }.eachCount().filter { it.value > 1 }
        .entries.sortedByDescending { it.value }.take(8).map { it.key }

/** The 56 dp pill used for search and for the assistant's input. */
@Composable
fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Search,
    onDone: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Surface(modifier.fillMaxWidth().height(56.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(start = if (leading == null) 24.dp else 16.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            BasicTextField(
                value,
                onValueChange,
                Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions { if (onDone != null) onDone() else defaultKeyboardAction(ImeAction.Done) },
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        field()
                    }
                },
            )
            trailing?.invoke()
        }
    }
}

class CoverColors(val background: Color, val ink: Color, val blob: Color)

@Composable
fun coverColors(seed: Int): CoverColors = with(MaterialTheme.colorScheme) {
    when (seed.mod(3)) {
        0 -> CoverColors(primaryContainer, onPrimaryContainer, primary)
        1 -> CoverColors(tertiaryContainer, onTertiaryContainer, tertiary)
        else -> CoverColors(secondaryContainer, onSecondaryContainer, secondary)
    }
}

private val LOBES = intArrayOf(8, 5, 6, 7, 9, 4)
private val DEPTHS = floatArrayOf(0.07f, 0.12f, 0.1f, 0.09f, 0.06f, 0.14f)

/** Adds the prototype's flower shape, inside a square of [side] whose top left corner is at [left], [top]. */
private fun Path.addBlob(lobes: Int, depth: Float, turn: Float, left: Float, top: Float, side: Float) {
    for (i in 0..72) {
        val angle = i / 72f * 2 * PI.toFloat()
        val radius = 0.44f * (1 + depth * cos(lobes * angle + turn)) / (1 + depth)
        val x = left + side * (0.5f + radius * cos(angle))
        val y = top + side * (0.5f + radius * sin(angle))
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** A flower shape that runs off the top right corner by [overhang]. */
fun Modifier.cornerBlob(seed: Int, color: Color, diameter: Dp, overhang: Dp): Modifier = drawWithCache {
    val side = diameter.toPx()
    val over = overhang.toPx()
    val shape = seed.mod(6)
    val path = Path().apply { addBlob(LOBES[shape], DEPTHS[shape], seed.mod(16) * 0.4f, size.width - side + over, -over, side) }
    onDrawBehind { drawPath(path, color) }
}

/** Two letters standing in for a cover. */
fun initials(name: String): String =
    name.filter { it.isLetterOrDigit() }.take(2).lowercase().replaceFirstChar { it.uppercase() }.ifEmpty { "♪" }

/** The cover of a song, over whatever stands in for it until it has loaded or while there is no connection. */
@Composable
fun BoxScope.Cover(videoId: String, large: Boolean = false) {
    var missing by remember(videoId) { mutableStateOf(false) }
    val covers = (LocalContext.current.applicationContext as MusicoreApplication).covers
    AsyncImage(
        Links.cover(videoId, large && !missing),
        contentDescription = null,
        imageLoader = if (large) covers.tiles else covers.songs,
        modifier = Modifier.matchParentSize(),
        contentScale = ContentScale.Crop,
        onError = { if (large) missing = true },
    )
}

/** A picture from the web, over whatever stands in for it like a [Cover]. */
@Composable
fun BoxScope.Picture(address: String) {
    val covers = (LocalContext.current.applicationContext as MusicoreApplication).covers
    AsyncImage(address, contentDescription = null, imageLoader = covers.tiles, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
}

/** The 56 dp cover in song rows. */
@Composable
fun SmallCover(seed: Int, name: String, videoId: String, picture: String? = null) {
    val colors = coverColors(seed)
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(colors.background)
            .cornerBlob(seed, colors.blob.copy(alpha = .55f), 72.dp, 16.dp)
            .clearAndSetSemantics {},
    ) {
        Text(
            initials(name),
            Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 4.dp),
            color = colors.ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
        )
        if (picture != null) Picture(picture) else Cover(videoId)
    }
}

@Composable
fun AssistantAvatar() {
    val color = MaterialTheme.colorScheme.tertiaryContainer
    Box(
        Modifier.size(32.dp).drawWithCache {
            val path = Path().apply { addBlob(8, 0.07f, 0f, 0f, 0f, size.width) }
            onDrawBehind { drawPath(path, color) }
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Spark, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

/** A small rounded label, such as "AI" or "Not in your library". */
@Composable
fun Badge(
    text: String,
    color: Color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onTertiaryContainer,
    icon: ImageVector? = null,
) {
    Surface(shape = RoundedCornerShape(8.dp), color = color, contentColor = contentColor) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** A centered message for a screen or tab with nothing in it yet. */
@Composable
fun EmptyState(text: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

/** Title and supporting text of a list row. */
@Composable
fun RowText(title: String, detail: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The text of a song row, which opens the song's tags. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun SongText(song: LibrarySong, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    Box(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClickLabel = stringResource(R.string.edit_tags),
                onLongClickLabel = stringResource(R.string.track_options),
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) { RowText(song.title, detail) }
}

fun LibrarySong.detail(): String = if (album == null) artist else "$artist · $album"

fun number(value: Int): String = "%,d".format(value)

/** A figure with its label, in a row of such tiles. */
@Composable
fun Stat(value: String, label: String, modifier: Modifier) {
    Surface(modifier, RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The main button at the bottom of a step-by-step screen. */
@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.height(56.dp), enabled, contentPadding = PaddingValues(horizontal = 32.dp)) { Text(text, fontSize = 16.sp) }
}

/** Floats over a list while rows are selected. [actions] get the colour for their icons. */
@Composable
fun SelectionBar(count: Int, onClear: () -> Unit, actions: @Composable RowScope.(tint: Color) -> Unit) {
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
            actions(scheme.onTertiaryContainer)
            IconAction(Icons.Close, stringResource(R.string.clear_selection), onClear, scheme.onTertiaryContainer)
        }
    }
}

/** A song with a heart that puts it in Saved or takes it out, and a button that opens it in a player. */
@Composable
fun HeartSongRow(song: LibrarySong, library: LibraryViewModel, descriptions: DescriptionViewModel, actions: AppActions, modifier: Modifier = Modifier) {
    val message = stringResource(if (song.liked) R.string.removed else R.string.added_label, song.title)
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val resources = LocalContext.current.resources
    Row(modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallCover(song.id.toInt(), song.artist, song.videoId)
        SongText(song, song.detail(), { actions.navigator.open(Route(Place.TAGS, song.id)) }, Modifier.weight(1f), onLongClick = { dialog = "track" })
        IconAction(
            if (song.liked) Icons.HeartFilled else Icons.Heart,
            stringResource(if (song.liked) R.string.remove_label else R.string.add_label, song.title),
            {
                library.setSaved(listOf(song), !song.liked)
                actions.notify(message) { library.setSaved(listOf(song), song.liked) }
            },
            tint = if (song.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconAction(Icons.Open, stringResource(R.string.open_label, song.title), { actions.play(Links.song(song.videoId), null) })
    }
    if (dialog != null) {
        val collections by library.playlists.collectAsState()
        val moods by library.moods.collectAsState()
        val genres by library.genres.collectAsState()
        val failed = { text: String -> actions.notify(text, null) }
        val close = { dialog = null }
        when (dialog) {
            "track" -> TrackMenuDialog(song, false, close) { choice ->
                when (choice) {
                    TrackChoice.OPEN -> { close(); actions.play(Links.song(song.videoId), null) }
                    TrackChoice.MOVE -> dialog = "move"
                    TrackChoice.ADD -> dialog = "pick"
                    TrackChoice.TAGS -> dialog = "tags"
                    TrackChoice.DESCRIBE -> dialog = "describe"
                    TrackChoice.DETAILS -> { close(); actions.navigator.open(Route(Place.TAGS, song.id)) }
                    TrackChoice.SAVED, TrackChoice.REMOVE -> {
                        close()
                        library.setSaved(listOf(song), !song.liked)
                        actions.notify(message) { library.setSaved(listOf(song), song.liked) }
                    }
                }
            }
            "describe" -> TrackDescriptionDialog(song, descriptions, close)
            "move" -> MoveDialog(1, collections.orEmpty(), moods.orEmpty(), genres.orEmpty(), null, close) { spot, label ->
                close()
                library.edit({ LibraryEdits.moveSongs(it, null, spot, listOf(song.id)) }, failed) { undo -> actions.notify(resources.getString(R.string.moved_to, label), undo) }
            }
            "pick" -> CollectionPickerDialog(
                collections.orEmpty(),
                null,
                close,
                { target ->
                    close()
                    val label = collections?.find { it.id == target }?.name.orEmpty()
                    library.edit({ LibraryEdits.addToCollection(it, target, listOf(song.id)) }, failed) { undo -> actions.notify(resources.getString(R.string.added_to_collection, label), undo) }
                },
                { text ->
                    close()
                    library.edit({ LibraryEdits.createCollection(it, text, listOf(song.id)) }, failed) { undo -> actions.notify(resources.getString(R.string.collection_made, text.trim()), undo) }
                },
            )
            "tags" -> TagEditDialog(1, genres.orEmpty().map { it.name }, (SortPrompt.MOODS + moods.orEmpty().map { it.name }).distinct(), close) { action, kind, text ->
                close()
                val clean = text.trim().lowercase()
                when (action) {
                    TagAction.ADD -> library.edit({ LibraryEdits.addTag(it, kind, text, listOf(song.id)) }, failed) { undo -> actions.notify(resources.getString(R.string.tag_added, clean), undo) }
                    TagAction.REMOVE -> library.edit({ LibraryEdits.removeTag(it, kind, text, listOf(song.id)) }, failed) { undo -> actions.notify(resources.getString(R.string.tag_removed, clean), undo) }
                }
            }
        }
    }
}
