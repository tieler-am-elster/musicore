package com.vldrzh.musicore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.data.ResearchedItem
import com.vldrzh.musicore.data.SortedSong
import java.util.Locale

@Composable
fun SortSection(model: SortViewModel, tracks: Int) {
    val sorted by model.sortedCount.collectAsState(initial = 0)
    val unsure by model.unsureCount.collectAsState(initial = 0)
    val examples by model.examples.collectAsState(initial = emptyList())
    val researchedCount by model.researchedCount.collectAsState(initial = 0)
    val researchedAlbumCount by model.researchedAlbumCount.collectAsState(initial = 0)
    val researched by model.researched.collectAsState(initial = emptyList())
    val researchedAlbums by model.researchedAlbums.collectAsState(initial = emptyList())
    val sort by remember(model) { model.run }.collectAsState(initial = null)
    val research by remember(model) { model.researchRun }.collectAsState(initial = null)
    val sortRun = sort
    val researchRun = research

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.sorted_size, sorted, tracks))
        if (sortRun?.active == true) {
            Progress(sortRun, R.string.sort_progress, model::stop)
        } else if (researchRun?.active == true) {
            Progress(researchRun, R.string.research_progress, model::stopResearch)
        } else {
            SortForm(model, canSort = sorted < tracks, unsure = unsure)
        }
        if (sortRun != null && !sortRun.active) {
            Outcome(sortRun, R.string.sort_capped, R.string.sort_ended)
        }
        examples.forEach { Example(it) }

        Text(stringResource(R.string.researched_size, researchedCount, researchedAlbumCount))
        if (researchRun != null && !researchRun.active) {
            Outcome(researchRun, R.string.research_capped, R.string.research_ended)
        }
        researched.forEach { Profile(it) }
        researchedAlbums.forEach { Profile(it) }
    }

    model.offer?.let { offer ->
        val title = when {
            offer.research -> R.string.research_offer_title
            offer.rescore -> R.string.rescore_offer_title
            else -> R.string.offer_title
        }
        val text = when {
            offer.research -> R.string.research_offer_text
            offer.rescore -> R.string.rescore_offer_text
            else -> R.string.offer_text
        }
        AlertDialog(
            onDismissRequest = model::decline,
            title = { Text(stringResource(title, offer.items)) },
            text = { Text(stringResource(text, offer.model, money(offer.estimate), money(offer.cap))) },
            confirmButton = { TextButton(onClick = model::accept) { Text(stringResource(R.string.start)) } },
            dismissButton = { TextButton(onClick = model::decline) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Progress(run: SortRun, label: Int, onStop: () -> Unit) {
    if (run.total > 0) {
        LinearProgressIndicator(progress = { run.sorted.toFloat() / run.total }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    Text(stringResource(label, run.sorted, run.total, money(run.spent)))
    OutlinedButton(onClick = onStop) { Text(stringResource(R.string.stop)) }
}

@Composable
private fun Outcome(run: SortRun, capped: Int, ended: Int) {
    run.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Text(stringResource(if (run.capReached) capped else ended, run.sorted, money(run.spent)))
}

@Composable
private fun SortForm(model: SortViewModel, canSort: Boolean, unsure: Int) {
    OutlinedTextField(
        value = model.keyInput,
        onValueChange = { model.keyInput = it },
        label = { Text(stringResource(if (model.hasKey) R.string.key_saved else R.string.key)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = model.modelInput,
        onValueChange = { model.modelInput = it },
        label = { Text(stringResource(R.string.model)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = model.capInput,
        onValueChange = { model.capInput = it },
        label = { Text(stringResource(R.string.cap)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (canSort) {
        Button(onClick = model::prepare, enabled = !model.checking) { Text(stringResource(R.string.sort_songs)) }
    }
    if (unsure > 0) {
        Button(onClick = model::prepareRescore, enabled = !model.checking) {
            Text(stringResource(R.string.rescore_songs, unsure))
        }
    }
    OutlinedButton(onClick = model::prepareResearch, enabled = !model.checking) {
        Text(stringResource(R.string.research_trial))
    }
    model.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Example(song: SortedSong) {
    Column(Modifier.fillMaxWidth()) {
        Text("${song.artist}: ${song.title}", style = MaterialTheme.typography.titleSmall)
        Text(song.tags.orEmpty(), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.scales, song.energy, song.tempo, song.complexity, song.variation, song.density) +
                if (song.certain) "" else stringResource(R.string.guess),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Profile(artist: ResearchedItem) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(artist.name, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.confidence, artist.confidence, artist.dynamicsConfidence),
            style = MaterialTheme.typography.labelSmall,
        )
        Text(artist.summary, style = MaterialTheme.typography.bodySmall)
        Text(artist.dynamics, style = MaterialTheme.typography.bodySmall)
    }
}

private fun money(dollars: Double) =
    String.format(Locale.US, if (dollars in 0.0001..<0.01) "$%.4f" else "$%.2f", dollars)
