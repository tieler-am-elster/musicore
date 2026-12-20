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
import com.vldrzh.musicore.data.SortedSong
import java.util.Locale

@Composable
fun SortSection(model: SortViewModel, tracks: Int) {
    val sorted by model.sortedCount.collectAsState(initial = 0)
    val examples by model.examples.collectAsState(initial = emptyList())
    val run by remember(model) { model.run }.collectAsState(initial = null)
    val current = run

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.sorted_size, sorted, tracks))
        if (current?.active == true) {
            if (current.total > 0) {
                LinearProgressIndicator(progress = { current.sorted.toFloat() / current.total }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(stringResource(R.string.sort_progress, current.sorted, current.total, money(current.spent)))
            OutlinedButton(onClick = model::stop) { Text(stringResource(R.string.stop)) }
        } else if (sorted < tracks) {
            SortForm(model)
        }
        if (current != null && !current.active) {
            current.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val ended = if (current.capReached) R.string.sort_capped else R.string.sort_ended
            Text(stringResource(ended, current.sorted, money(current.spent)))
        }
        examples.forEach { Example(it) }
    }

    model.offer?.let { offer ->
        AlertDialog(
            onDismissRequest = model::decline,
            title = { Text(stringResource(R.string.offer_title, offer.songs)) },
            text = { Text(stringResource(R.string.offer_text, offer.model, money(offer.estimate), money(offer.cap))) },
            confirmButton = { TextButton(onClick = model::accept) { Text(stringResource(R.string.start)) } },
            dismissButton = { TextButton(onClick = model::decline) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SortForm(model: SortViewModel) {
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
    Button(onClick = model::prepare, enabled = !model.checking) { Text(stringResource(R.string.sort_songs)) }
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

private fun money(dollars: Double) =
    String.format(Locale.US, if (dollars in 0.0001..<0.01) "$%.4f" else "$%.2f", dollars)
