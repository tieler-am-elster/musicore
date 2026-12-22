package com.vldrzh.musicore.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.vldrzh.musicore.R
import com.vldrzh.musicore.StatsViewModel
import com.vldrzh.musicore.data.DayCount
import com.vldrzh.musicore.data.LabelCount
import com.vldrzh.musicore.data.Stats
import com.vldrzh.musicore.data.libraryGrowth
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen(actions: AppActions) {
    // Kept by the activity like the other view models, so it survives leaving the screen.
    val activity = LocalContext.current as ComponentActivity
    val model = remember(activity) { ViewModelProvider(activity)[StatsViewModel::class.java] }
    LaunchedEffect(Unit) { model.refresh() }
    val stats = model.stats

    Column(Modifier.navigationBarsPadding()) {
        TopBar(stringResource(R.string.statistics), onBack = actions.navigator::back) {
            IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
        }
        if (stats == null) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(number(stats.songs), stringResource(R.string.stats_songs), Modifier.weight(1f))
                Stat(number(stats.artists), stringResource(R.string.stats_artists), Modifier.weight(1f))
                Stat(number(stats.albums), stringResource(R.string.stats_albums), Modifier.weight(1f))
                Stat(number(stats.playlists), stringResource(R.string.stats_playlists), Modifier.weight(1f))
            }
            if (stats.songs == 0) {
                Text(stringResource(R.string.stats_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Sound(stats)
                Favourites(stats)
                Collections(stats)
                Growth(stats)
            }
            Spending(stats)
            Opens(stats)
        }
    }
}

@Composable
private fun Sound(stats: Stats) {
    Section(stringResource(R.string.stats_genres), stringResource(R.string.stats_tagged, number(stats.genreTagged), number(stats.songs))) {
        Bars(stats.genres.map { Bar(it.label, it.n.toDouble(), number(it.n)) })
    }
    Section(stringResource(R.string.stats_moods), stringResource(R.string.stats_tagged, number(stats.moodTagged), number(stats.songs))) {
        Bars(stats.moods.map { Bar(it.label, it.n.toDouble(), number(it.n)) })
    }
    if (stats.scored > 0) {
        Section(stringResource(R.string.stats_feel), stringResource(R.string.stats_feel_intro, number(stats.scored), number(stats.songs))) {
            Spread(stringResource(R.string.stats_energy), stats.energy)
            Spread(stringResource(R.string.stats_tempo), stats.tempo)
            Spread(stringResource(R.string.stats_complexity), stats.complexity)
        }
    }
}

@Composable
private fun Favourites(stats: Stats) {
    Section(stringResource(R.string.stats_top_artists)) { Bars(stats.topArtists.toBars()) }
    if (stats.topAlbums.isNotEmpty()) Section(stringResource(R.string.stats_top_albums)) { Bars(stats.topAlbums.toBars()) }
}

@Composable
private fun Collections(stats: Stats) {
    if (stats.playlistSizes.isEmpty() && stats.collectionSizes.isEmpty()) return
    Section(stringResource(R.string.stats_collections)) {
        if (stats.playlistSizes.isNotEmpty()) {
            Caption(stringResource(R.string.stats_playlist_sizes))
            Bars(stats.playlistSizes.toBars())
        }
        if (stats.collectionSizes.isNotEmpty()) {
            Caption(stringResource(R.string.stats_collection_sizes))
            Bars(stats.collectionSizes.toBars())
        }
    }
}

@Composable
private fun Growth(stats: Stats) {
    val months = libraryGrowth(stats.growth)
    val undated = stats.growth.firstOrNull { it.month.isEmpty() }?.n ?: 0
    Section(stringResource(R.string.stats_growth), if (months.isEmpty()) stringResource(R.string.stats_growth_none) else null) {
        if (months.isNotEmpty()) {
            Columns(months.map { it.n.toDouble() }, months.first().month, months.last().month)
            Text(
                stringResource(R.string.stats_growth_since, months.first().month, number(undated)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Spending(stats: Stats) {
    Section(stringResource(R.string.stats_spend), if (stats.spendRequests == 0) stringResource(R.string.stats_spend_none) else null) {
        if (stats.spendRequests == 0) return@Section
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(dollars(stats.spendTotal), stringResource(R.string.stats_spend_total), Modifier.weight(1f))
            Stat(number(stats.spendRequests), stringResource(R.string.stats_spend_requests), Modifier.weight(1f))
        }
        Caption(stringResource(R.string.stats_per_month))
        Bars(stats.spendMonths.map { Bar(it.month, it.usd, dollars(it.usd)) })
        if (stats.spendModels.size > 1) {
            Caption(stringResource(R.string.stats_per_model))
            Bars(stats.spendModels.map { Bar(it.model, it.usd, dollars(it.usd)) })
        }
        stats.spendSince?.let {
            Text(
                stringResource(R.string.stats_spend_note, date(it)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Opens(stats: Stats) {
    Section(stringResource(R.string.stats_opens), stringResource(R.string.stats_opens_intro)) {
        val since = stats.opensSince
        if (stats.opens == 0 || since == null) {
            Text(stringResource(R.string.stats_opens_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Section
        }
        Text(stringResource(R.string.stats_opens_total, number(stats.opens), date(since)), style = MaterialTheme.typography.titleMedium)
        Caption(stringResource(R.string.stats_opens_days))
        Columns(stats.opensByDay.map { it.n.toDouble() }, stats.opensByDay.first().day, stats.opensByDay.last().day)
        OpenList(R.string.stats_opened_songs, stats.openedTracks)
        OpenList(R.string.stats_opened_albums, stats.openedAlbums)
        OpenList(R.string.stats_opened_artists, stats.openedArtists)
        OpenList(R.string.stats_opened_playlists, stats.openedPlaylists)
    }
}

@Composable
private fun OpenList(title: Int, items: List<LabelCount>) {
    if (items.isEmpty()) return
    Caption(stringResource(title))
    Bars(items.map { Bar(it.label, it.n.toDouble(), stringResource(R.string.stats_opens_count, number(it.n)), it.sublabel) })
}

@Composable
private fun Section(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
}

private class Bar(val label: String, val value: Double, val shown: String, val sublabel: String? = null)

@Composable
private fun List<LabelCount>.toBars(): List<Bar> =
    map { Bar(it.label, it.n.toDouble(), stringResource(R.string.stats_songs_count, number(it.n)), it.sublabel) }

/** Horizontal bars, each as long as its share of the biggest. */
@Composable
private fun Bars(bars: List<Bar>) {
    val biggest = bars.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (bar in bars) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        bar.label + (bar.sublabel?.let { " · $it" } ?: ""),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(bar.shown, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth((bar.value / biggest).toFloat().coerceIn(0.02f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

/** One row of five columns for the scores 1 to 5. */
@Composable
private fun Spread(title: String, counts: List<Int>) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Columns(counts.map { it.toDouble() }, "1", "5", height = 56)
    }
}

/** Vertical columns, one per value, with the first and last label under the ends. */
@Composable
private fun Columns(values: List<Double>, first: String, last: String, height: Int = 96) {
    val biggest = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column {
        Row(Modifier.fillMaxWidth().height(height.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            for (value in values) {
                Box(Modifier.weight(1f).fillMaxHeight((value / biggest).toFloat().coerceAtLeast(0.02f)).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Text(first, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(last, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun dollars(amount: Double) = String.format(Locale.US, if (amount in 0.0001..<0.01) "$%.4f" else "$%.2f", amount)

private fun date(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
