package com.vldrzh.musicore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.ReplyBlock
import com.vldrzh.musicore.data.albumKey
import com.vldrzh.musicore.data.Suggestion
import com.vldrzh.musicore.youtube.FoundSong

/** What the cards in a reply can do: open a song in a player, and add it to the library. */
class CardContext(
    val player: Player,
    /** The video IDs of the songs the library has. */
    val inLibrary: Set<String>,
    val actions: AppActions,
    val addSong: (Suggestion.Song) -> Unit,
    /** Looks for music from outside the library, so that the user can pick the right songs to add. */
    val find: (Suggestion.Outside) -> Unit,
    /** Adds every song of an album the library may lack, by the album's title and artist. */
    val addAlbum: (title: String, artist: String) -> Unit,
    /** The albums the library has, by [albumKey]. */
    val albumsInLibrary: Set<String>,
)

fun Suggestion.Song.toFound() = FoundSong(videoId, title, artist, channelId = null, album = album, albumId = null, year = null, durationMs = durationMs)

/** Adds the blocks of an assistant reply to a list: text lined up with the assistant's avatar, and cards. */
fun LazyListScope.reply(blocks: List<ReplyBlock>, cards: CardContext) {
    for (block in blocks) {
        when (block) {
            is ReplyBlock.Text -> item { Answer(block.text, block.source) }
            is ReplyBlock.One -> item { ReplyCard { SuggestionRow(block.suggestion, cards) } }
            is ReplyBlock.Carousel -> item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(block.items) { SuggestionTile(it, cards) }
                }
            }
        }
    }
}

private val Suggestion.name: String
    get() = when (this) {
        is Suggestion.Song -> title
        is Suggestion.Album -> title
        is Suggestion.Artist -> name
        is Suggestion.Outside -> title ?: artist
    }

private val Suggestion.isArtist: Boolean get() = this is Suggestion.Artist || this is Suggestion.Outside && kind == Suggestion.Kind.ARTIST

/** What to type into a search to find it. */
val Suggestion.Outside.query: String get() = listOfNotNull(artist, title).joinToString(" ")

private fun Suggestion.detail(): String = when (this) {
    is Suggestion.Song -> listOfNotNull(artist, album).joinToString(" · ")
    is Suggestion.Album -> listOfNotNull(artist, year?.toString()).joinToString(" · ")
    is Suggestion.Artist -> ""
    is Suggestion.Outside -> listOfNotNull(artist.takeIf { title != null }, year?.toString()).joinToString(" · ")
}

private fun Suggestion.link(): Uri = when (this) {
    is Suggestion.Song -> Links.song(videoId)
    is Suggestion.Album -> Links.search("$artist $title")
    is Suggestion.Artist -> channelId?.let(Links::artist) ?: Links.search(name)
    is Suggestion.Outside -> Links.search(query)
}

/** 5:55, or 1:02:03 for a long one. */
private fun playtime(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}

/** A suggestion next to a few lines of text, for when it is the only one. */
@Composable
private fun SuggestionRow(suggestion: Suggestion, cards: CardContext) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SuggestionCover(suggestion, Modifier.size(88.dp), if (suggestion.isArtist) CircleShape else RoundedCornerShape(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Badges(suggestion, cards)
            RowText(suggestion.name, suggestion.detail())
        }
    }
    suggestion.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    SuggestionActions(suggestion, cards, stacked = suggestion is Suggestion.Song || suggestion is Suggestion.Outside)
}

/** A suggestion as a card of a fixed width, for a carousel. */
@Composable
private fun SuggestionTile(suggestion: Suggestion, cards: CardContext) {
    Surface(Modifier.width(232.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            if (suggestion.isArtist) {
                Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    SuggestionCover(suggestion, Modifier.size(148.dp), CircleShape, 32.sp)
                }
            } else {
                SuggestionCover(suggestion, Modifier.fillMaxWidth().aspectRatio(1f), RectangleShape, 32.sp)
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Badges(suggestion, cards)
                // Two lines for the name, so that cards in a row start their text in the same place.
                Column {
                    Text(suggestion.name, style = MaterialTheme.typography.titleMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        suggestion.detail(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Cards in a row stay the same height whatever the length of the reason.
                Box(Modifier.height(80.dp)) {
                    suggestion.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                }
                SuggestionActions(suggestion, cards, stacked = true)
            }
        }
    }
}

@Composable
private fun Badges(suggestion: Suggestion, cards: CardContext) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val kind = when {
            suggestion.isArtist -> R.string.kind_artist
            suggestion is Suggestion.Song || suggestion is Suggestion.Outside && suggestion.kind == Suggestion.Kind.SONG -> R.string.kind_song
            else -> R.string.kind_album
        }
        Badge(stringResource(kind), scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
        if (suggestion is Suggestion.Song && suggestion.videoId in cards.inLibrary) Badge(stringResource(R.string.in_library), icon = Icons.Check)
        if (suggestion is Suggestion.Outside) Badge(stringResource(R.string.not_in_library))
    }
}

/** The cover, over a coloured shape with letters until it has loaded. A song's playtime sits on its corner. */
@Composable
private fun SuggestionCover(suggestion: Suggestion, modifier: Modifier, shape: Shape, initialsSize: TextUnit = 24.sp) {
    val seed = suggestion.name.hashCode()
    val colors = coverColors(seed)
    Box(
        modifier.clip(shape).background(colors.background).cornerBlob(seed, colors.blob.copy(alpha = .55f), 96.dp, 22.dp).clearAndSetSemantics {},
    ) {
        Text(
            initials(suggestion.name),
            Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 6.dp),
            color = colors.ink, fontSize = initialsSize, lineHeight = initialsSize * 1.25f, fontWeight = FontWeight.Bold,
        )
        suggestion.coverId?.let { Cover(it, large = true) }
        if (suggestion is Suggestion.Outside) suggestion.picture?.let { Picture(it) }
        if (suggestion is Suggestion.Song && suggestion.durationMs != null) {
            // Like the chip on a YouTube thumbnail: the same white on dark in both themes, whatever the picture.
            Surface(Modifier.align(Alignment.BottomEnd).padding(6.dp), RoundedCornerShape(6.dp), Color.Black.copy(alpha = .75f), Color.White) {
                Text(playtime(suggestion.durationMs), Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** Opens the suggestion in a player, or a search for it when it is from outside the library; also adds it to the library. */
@Composable
private fun SuggestionActions(suggestion: Suggestion, cards: CardContext, stacked: Boolean) {
    val context = LocalContext.current
    val player = cards.player
    val link = suggestion.link()
    val copied = stringResource(R.string.link_copied)
    val outside = suggestion is Suggestion.Outside
    val openLabel = if (outside) R.string.search_in else R.string.open_in
    val open = @Composable { modifier: Modifier ->
        SplitAction(
            stringResource(openLabel, player.label),
            if (outside) Icons.Search else Icons.Open,
            onClick = { cards.actions.play(link, null) },
            choices = listOf(
                MenuChoice(stringResource(openLabel, player.other.label)) { cards.actions.play(link, player.other) },
                MenuChoice(stringResource(R.string.copy_link)) { Links.copy(context, link); cards.actions.notify(copied, null) },
            ),
            modifier = modifier,
        )
    }
    val add = @Composable { modifier: Modifier ->
        if (suggestion is Suggestion.Song) {
            val known = suggestion.videoId in cards.inLibrary
            Button(
                { cards.addSong(suggestion) },
                modifier.height(40.dp),
                enabled = !known,
                colors = ButtonDefaults.buttonColors(),
                contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
            ) {
                Icon(if (known) Icons.Check else Icons.Plus, null, Modifier.size(18.dp))
                Text(stringResource(if (known) R.string.in_library else R.string.add_to_library), Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }
        val album = when {
            suggestion is Suggestion.Outside && suggestion.kind == Suggestion.Kind.ALBUM && suggestion.title != null -> suggestion.title to suggestion.artist
            else -> null
        }
        if (album != null) {
            val known = albumKey(album.first, album.second) in cards.albumsInLibrary
            Button(
                { cards.addAlbum(album.first, album.second) },
                modifier.height(40.dp),
                enabled = !known,
                colors = ButtonDefaults.buttonColors(),
                contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
            ) {
                Icon(if (known) Icons.Check else Icons.Plus, null, Modifier.size(18.dp))
                Text(stringResource(if (known) R.string.in_library else R.string.add_album), Modifier.padding(start = 8.dp), maxLines = 1)
            }
        } else if (suggestion is Suggestion.Outside && !suggestion.isArtist) {
            Button({ cards.find(suggestion) }, modifier.height(40.dp), contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) {
                Icon(Icons.Plus, null, Modifier.size(18.dp))
                Text(stringResource(R.string.add_to_library), Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }
    }
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            add(Modifier.fillMaxWidth())
            open(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            add(Modifier)
            open(Modifier.weight(1f))
        }
    }
}
