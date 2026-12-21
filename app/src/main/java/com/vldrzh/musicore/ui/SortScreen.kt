@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.SortRun
import com.vldrzh.musicore.SortViewModel
import com.vldrzh.musicore.StructureSection
import com.vldrzh.musicore.StructureViewModel
import com.vldrzh.musicore.data.SortedSong
import java.util.Locale

/** Starts a sorting run and follows it. The run itself goes on in the background. */
@Composable
fun SortScreen(library: LibraryViewModel, sort: SortViewModel, descriptions: DescriptionViewModel, structure: StructureViewModel, actions: AppActions) {
    val total by library.trackCount.collectAsState(initial = 0)
    val sorted by sort.sortedCount.collectAsState(initial = 0)
    val unsure by sort.unsureCount.collectAsState(initial = 0)
    val examples by sort.examples.collectAsState(initial = emptyList())
    val researchedCount by sort.researchedCount.collectAsState(initial = 0)
    val researchedAlbumCount by sort.researchedAlbumCount.collectAsState(initial = 0)
    val researchRun by remember(sort) { sort.researchRun }.collectAsState(initial = null)
    val researching = researchRun?.active == true
    val run by remember(sort) { sort.run }.collectAsState(initial = null)
    val current = run
    val active = current?.active == true
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { descriptions.refresh() }

    Column(Modifier.navigationBarsPadding()) {
        TopBar(stringResource(R.string.sort_with_ai), onBack = actions.navigator::back) {
            IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                when {
                    active -> stringResource(R.string.sort_running, sort.model)
                    total == 0 -> stringResource(R.string.library_empty)
                    sorted >= total -> stringResource(R.string.sort_all_done)
                    else -> stringResource(R.string.sort_intro)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            val bar = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            if (active && current.total == 0) {
                LinearWavyProgressIndicator(bar)
            } else if (total > 0) {
                LinearWavyProgressIndicator({ sorted.toFloat() / total }, bar)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(number(total), stringResource(R.string.songs_label), Modifier.weight(1f))
                Stat(number(sorted), stringResource(R.string.sorted_label), Modifier.weight(1f))
                Stat(money(current?.spent ?: 0.0), stringResource(if (active) R.string.spent_now else R.string.spent_last), Modifier.weight(1f))
            }
            if (active) Text(stringResource(R.string.sort_background), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (current != null && !active) {
                if (current.capReached) Text(stringResource(R.string.sort_capped), style = MaterialTheme.typography.bodyMedium)
                current.error?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            sort.problem?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodyMedium) }
            RefineSection(sort, unsure, researchedCount, researchedAlbumCount, researchRun, enabled = !active && !researching && sort.hasKey)
            DescriptionsSection(descriptions, sorting = active || researching, hasSongs = total > 0)
            if (total > 0) StructureSection(structure)
            if (examples.isNotEmpty()) {
                Text(stringResource(R.string.sorted_latest), style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                examples.forEach { SortedRow(it) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End) {
            when {
                active -> BigButton(stringResource(R.string.stop), onClick = sort::stop)
                !sort.hasKey -> BigButton(stringResource(R.string.add_key)) { actions.navigator.open(settingsRoute(SettingsPage.AI)) }
                else -> BigButton(stringResource(R.string.sort_songs), enabled = !sort.checking && !researching && sorted < total, onClick = sort::prepare)
            }
        }
    }

    sort.offer?.let { offer ->
        AlertDialog(
            onDismissRequest = sort::decline,
            title = { Text(stringResource(if (offer.research) R.string.research_offer_title else if (offer.rescore) R.string.rescore_offer_title else R.string.offer_title, offer.items)) },
            text = { Text(stringResource(if (offer.research) R.string.research_offer_text else if (offer.rescore) R.string.rescore_offer_text else R.string.offer_text, offer.model, money(offer.estimate), money(offer.cap))) },
            confirmButton = { TextButton(onClick = sort::accept) { Text(stringResource(R.string.start)) } },
            dismissButton = { TextButton(onClick = sort::decline) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Re-scores the songs the model was unsure about, and researches artists and albums on the web. */
@Composable
private fun RefineSection(sort: SortViewModel, unsure: Int, artists: Int, albums: Int, research: SortRun?, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.researched_size, artists, albums), style = MaterialTheme.typography.bodyMedium)
        if (research?.active == true) {
            Text(stringResource(R.string.research_progress, research.sorted, research.total, money(research.spent)), style = MaterialTheme.typography.bodySmall)
            TextButton(sort::stopResearch) { Text(stringResource(R.string.stop)) }
        } else if (research != null) {
            research.error?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodyMedium) }
            val ended = if (research.capReached) R.string.research_capped else R.string.research_ended
            Text(stringResource(ended, research.sorted, money(research.spent)), style = MaterialTheme.typography.bodySmall)
        }
        if (unsure > 0) {
            OutlinedButton(sort::prepareRescore, enabled = enabled && !sort.checking) { Text(stringResource(R.string.rescore_songs, unsure)) }
        }
        OutlinedButton(sort::prepareResearch, enabled = enabled && !sort.checking) { Text(stringResource(R.string.research_trial)) }
    }
}

/** Writes the descriptions of collections, artists, genres and moods that have none. */
@Composable
private fun DescriptionsSection(descriptions: DescriptionViewModel, sorting: Boolean, hasSongs: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val run = descriptions.run
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.descriptions), style = MaterialTheme.typography.titleSmall, color = scheme.primary)
        Text(
            when {
                descriptions.running -> stringResource(R.string.describe_running, run?.written ?: 0, run?.total ?: 0)
                descriptions.missing == 0 -> stringResource(R.string.describe_all_done)
                else -> stringResource(R.string.describe_intro, descriptions.missing)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (descriptions.running) {
            val total = run?.total ?: 0
            if (total == 0) LinearWavyProgressIndicator(Modifier.fillMaxWidth()) else LinearWavyProgressIndicator({ (run?.written ?: 0).toFloat() / total }, Modifier.fillMaxWidth())
        }
        if (run != null && !descriptions.running) {
            Text(stringResource(R.string.describe_result, run.written, money(run.spent)), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (run.capReached) Text(stringResource(R.string.sort_capped), style = MaterialTheme.typography.bodyMedium)
        }
        descriptions.problem?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodyMedium) }
        when {
            descriptions.running -> TextButton(descriptions::stop) { Text(stringResource(R.string.stop)) }
            !descriptions.hasKey -> Unit
            else -> TextButton(descriptions::prepare, enabled = !descriptions.checking && !sorting && hasSongs && descriptions.missing > 0) {
                Text(stringResource(R.string.write_descriptions))
            }
        }
    }
    descriptions.offer?.let { offer ->
        AlertDialog(
            onDismissRequest = descriptions::decline,
            title = { Text(stringResource(R.string.describe_offer_title, offer.items)) },
            text = { Text(stringResource(R.string.describe_offer_text, offer.model, money(offer.estimate), money(offer.cap))) },
            confirmButton = { TextButton(onClick = descriptions::accept) { Text(stringResource(R.string.start)) } },
            dismissButton = { TextButton(onClick = descriptions::decline) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SortedRow(song: SortedSong) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallCover(song.title.hashCode(), song.artist, song.videoId)
        Column {
            RowText(song.title, song.artist)
            Text(song.tags.orEmpty(), style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.scales, song.energy, song.tempo, song.complexity, song.variation, song.density) +
                    if (song.certain) "" else stringResource(R.string.guess),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun money(dollars: Double) =
    String.format(Locale.US, if (dollars in 0.0001..<0.01) "$%.4f" else "$%.2f", dollars)
