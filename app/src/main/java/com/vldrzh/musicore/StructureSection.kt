package com.vldrzh.musicore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.structure.Proposal
import com.vldrzh.musicore.structure.ProposedCategory
import java.util.Locale

private sealed interface Rename {
    val current: String

    data class OfCollection(val collection: Int, override val current: String) : Rename

    data class OfCategory(val collection: Int, val category: Int, override val current: String) : Rename
}

@Composable
fun StructureSection(model: StructureViewModel) {
    val summaries by model.summaries.collectAsState(initial = emptyList())
    val last by remember(model) { model.lastApplied }.collectAsState(initial = null)
    val proposal = model.proposal

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.structure_title), style = MaterialTheme.typography.titleMedium)
        summaries.forEach {
            Text(stringResource(R.string.collection_summary, it.name, it.categories, it.entries), style = MaterialTheme.typography.bodySmall)
        }
        last?.let { set ->
            OutlinedButton(onClick = { model.undo(set.id) }) { Text(stringResource(R.string.undo_structure, set.summary)) }
        }
        if (proposal == null) {
            Button(onClick = model::prepare, enabled = !model.checking && !model.working) {
                Text(stringResource(R.string.propose_structure))
            }
            if (model.working || model.checking) CircularProgressIndicator()
        } else {
            Preview(model, proposal)
        }
        model.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    model.estimate?.let { estimate ->
        AlertDialog(
            onDismissRequest = model::decline,
            title = { Text(stringResource(R.string.structure_offer_title)) },
            text = { Text(stringResource(R.string.structure_offer_text, model.model, money(estimate))) },
            confirmButton = { TextButton(onClick = model::propose) { Text(stringResource(R.string.start)) } },
            dismissButton = { TextButton(onClick = model::decline) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Preview(model: StructureViewModel, proposal: Proposal) {
    var rename by remember { mutableStateOf<Rename?>(null) }

    Text(
        stringResource(R.string.structure_preview, proposal.collections.size, proposal.items, proposal.inbox.size, money(model.cost ?: 0.0)),
        style = MaterialTheme.typography.titleSmall,
    )
    proposal.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    model.missing.forEach { Text(stringResource(R.string.missing_need, it), style = MaterialTheme.typography.bodySmall) }
    if (proposal.uncoveredSongs > 0) {
        Text(stringResource(R.string.uncovered_songs, proposal.uncoveredSongs), style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = model::accept) { Text(stringResource(R.string.accept)) }
        OutlinedButton(onClick = model::discard) { Text(stringResource(R.string.discard)) }
    }

    proposal.collections.forEachIndexed { c, collection ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(collection.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { rename = Rename.OfCollection(c, collection.name) }) { Text(stringResource(R.string.rename)) }
            }
            Text(collection.description, style = MaterialTheme.typography.bodySmall)
            collection.categories.forEachIndexed { k, category ->
                Category(model, proposal, c, k, category) { rename = Rename.OfCategory(c, k, category.name) }
            }
        }
    }

    rename?.let { pending ->
        var text by remember(pending) { mutableStateOf(pending.current) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (pending) {
                            is Rename.OfCollection -> model.renameCollection(pending.collection, text)
                            is Rename.OfCategory -> model.renameCategory(pending.collection, pending.category, text)
                        }
                        rename = null
                    },
                ) { Text(stringResource(R.string.save_name)) }
            },
            dismissButton = { TextButton(onClick = { rename = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Category(model: StructureViewModel, proposal: Proposal, c: Int, k: Int, category: ProposedCategory, onRename: () -> Unit) {
    val siblings = proposal.collections[c].categories
    val others = siblings.indices.filter { it != k }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${category.name} (${category.entries.size})",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRename) { Text(stringResource(R.string.rename)) }
            if (others.isNotEmpty()) {
                Choose(stringResource(R.string.merge_into), others.map { siblings[it].name }) { model.mergeCategory(c, k, others[it]) }
            }
        }
        Text(category.description, style = MaterialTheme.typography.bodySmall)
        Text(category.rule.describe(), style = MaterialTheme.typography.labelSmall)
        category.entries.take(SHOWN_ENTRIES).forEachIndexed { index, entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.target.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                if (others.isNotEmpty()) {
                    Choose(stringResource(R.string.move), others.map { siblings[it].name }) { model.moveEntry(c, k, index, others[it]) }
                }
            }
        }
        if (category.entries.size > SHOWN_ENTRIES) {
            Text(stringResource(R.string.and_more, category.entries.size - SHOWN_ENTRIES), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** A button that opens a menu of [options] and reports the index picked. */
@Composable
private fun Choose(label: String, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, name ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(index) })
            }
        }
    }
}

private const val SHOWN_ENTRIES = 5

private fun money(dollars: Double) =
    String.format(Locale.US, if (dollars in 0.0001..<0.01) "$%.4f" else "$%.2f", dollars)
