package com.vldrzh.musicore.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.ReplyBlock
import com.vldrzh.musicore.data.Suggestion

/**
 * What the assistant answers in the sample chats, built from the same blocks a model will write later.
 * The IDs belong to real songs on YouTube Music, so that the covers and links work.
 */
@Composable
fun Example.reply(): List<ReplyBlock> = when (this) {
    Example.PICKS -> listOf(
        ReplyBlock.Text(stringResource(R.string.example_picks), stringResource(R.string.example_picks_source)),
        ReplyBlock.Carousel(
            listOf(
                Suggestion.Album(
                    "Hymn to the Immortal Wind", "Mono", coverId = "bpWhh6dQZqg", year = 2009,
                    reason = "Orchestral swells that build slowly and never demand attention.",
                ),
                Suggestion.Album(
                    "The Earth Is Not a Cold Dead Place", "Explosions in the Sky", coverId = "SRwKpg8voqI", year = 2003,
                    reason = "Guitar-led and wordless, with long, patient crescendos.",
                ),
                Suggestion.Album(
                    "And Their Refinement of the Decline", "Stars of the Lid", coverId = "GwHg9bboq78", year = 2007,
                    reason = "Drone and ambient washes. Almost no change from bar to bar.",
                ),
            ),
        ),
    )
    Example.DISCOVER -> listOf(
        ReplyBlock.Text(stringResource(R.string.example_discover)),
        ReplyBlock.One(
            Suggestion.Album(
                "Ausserwelt", "Year of No Light", coverId = "Y1g_3ewQBwA", year = 2010,
                reason = stringResource(R.string.example_discover_reason),
            ),
        ),
        ReplyBlock.Text(stringResource(R.string.example_discover_note)),
        ReplyBlock.Text(stringResource(R.string.example_song_intro)),
        ReplyBlock.One(
            Suggestion.Song(
                "Y1g_3ewQBwA", "Hiérophante", "Year Of No Light", "Ausserwelt", durationMs = 797_000,
                reason = "The album's opener. Thirteen minutes that start as a drone and end as a wall of sound.",
            ),
        ),
        ReplyBlock.Text(stringResource(R.string.example_artist_intro)),
        ReplyBlock.One(
            Suggestion.Artist(
                "Pelican", coverId = "hZpcDvxjyvk", channelId = "UCTWUa-nIZgN8rlN1qxgZBew",
                reason = "Instrumental post-metal, heavier on riffs and lighter on drone.",
            ),
        ),
    )
    Example.CHANGES -> emptyList()
}
