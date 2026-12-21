@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R
import com.vldrzh.musicore.assistant.ChangeKind
import com.vldrzh.musicore.assistant.Proposal
import com.vldrzh.musicore.assistant.ProposalStatus
import com.vldrzh.musicore.data.Chat

@Composable
fun AssistantScreen(assistant: AssistantViewModel, add: AddMusicViewModel, player: Player, actions: AppActions) {
    val chat = assistant.current
    val inLibrary by add.videoIds.collectAsState(initial = emptyList())
    val libraryAlbums by add.albumKeys.collectAsState(initial = emptySet())
    val context = LocalContext.current
    val cards = CardContext(
        player,
        remember(inLibrary) { inLibrary.toHashSet() },
        actions,
        addSong = { song ->
            add.addSuggested(song.toFound()) { undo ->
                actions.notify(context.getString(if (undo == null) R.string.song_known else R.string.song_added, song.title), undo)
            }
        },
        albumsInLibrary = libraryAlbums + add.addedAlbums,
        addAlbum = { title, artist ->
            add.addAlbum(null, title, artist) { added, undo ->
                actions.notify(
                    when {
                        added == null -> context.getString(R.string.album_not_found, title)
                        added == 0 -> context.getString(R.string.album_known, title)
                        else -> context.resources.getQuantityString(R.plurals.album_added, added, title, added)
                    },
                    undo,
                )
            }
        },
        find = { suggestion ->
            add.clearSearch()
            add.query = suggestion.query
            add.search()
            actions.navigator.open(Route(Place.ADD))
        },
    )
    val busy = chat != null && assistant.step(chat) != null

    Column(Modifier.imePadding()) {
        TopBar(
            stringResource(R.string.assistant),
            onBack = { actions.navigator.open(Route(Place.CHATS)) },
            backIcon = Icons.Menu,
            backLabel = stringResource(R.string.manage_chats),
        ) {
            if (chat != null) IconAction(Icons.Plus, stringResource(R.string.new_chat), assistant::newChat)
            IconAction(Icons.Stats, stringResource(R.string.statistics), { actions.navigator.open(Route(Place.STATS)) })
            IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
        }
        Box(Modifier.weight(1f)) {
            key(chat?.id) { if (chat == null) NewChat { assistant.draft = it } else Conversation(chat, assistant, cards, actions) }
        }
        val chips = rememberLazyListState()
        val position = assistant.chats.indexOfFirst { it.id == chat?.id }
        LaunchedEffect(chat?.id, position) { if (position >= 0) chips.animateScrollToItem(position) }
        LazyRow(state = chips, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(assistant.chats, key = { it.id }) { ChatChip(it, it.id == chat?.id, assistant, actions, Modifier.animateItem()) }
        }
        PillField(
            assistant.draft,
            { assistant.draft = it },
            stringResource(R.string.ask_hint),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            imeAction = ImeAction.Send,
            onDone = assistant::send,
            trailing = {
                if (busy) {
                    FilledIconButton({ assistant.stop(chat.id) }, Modifier.size(40.dp)) {
                        Icon(Icons.Close, stringResource(R.string.stop), Modifier.size(20.dp))
                    }
                } else {
                    FilledIconButton(assistant::send, Modifier.size(40.dp), enabled = assistant.draft.isNotBlank()) {
                        Icon(Icons.Send, stringResource(R.string.send), Modifier.size(20.dp))
                    }
                }
            },
        )
    }
}

/** A chat without messages, with a few requests to start from. */
@Composable
private fun NewChat(onSuggestion: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        AssistantAvatar()
        Text(stringResource(R.string.new_chat_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.new_chat_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (example in Example.entries) {
            Surface({ onSuggestion(example.request) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Text(example.request, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Conversation(chat: Chat, assistant: AssistantViewModel, cards: CardContext, actions: AppActions) {
    val sample = chat.sample
    val blocks = sample?.reply().orEmpty()
    val list = rememberLazyListState()
    val first = if (sample == null) 0 else 1
    val last = chat.messages.lastIndex
    // Where the newest message is in the list: below the sample and the earlier messages with their answers.
    val sampleItems = when (sample) {
        null -> 0
        Example.CHANGES -> 3
        else -> 2 + blocks.size
    }
    val newest = sampleItems + (first until last).sumOf { at -> 1 + (chat.replies[at]?.let { it.blocks.size + if (it.proposal == null) 0 else 1 } ?: 0) }
    // Goes to the newest message when one is sent or answered, but leaves a chat that was just opened where it is.
    val progress = chat.messages.size + chat.replies.size
    var seen by rememberSaveable { mutableIntStateOf(progress) }
    LaunchedEffect(progress) { assistant.findPictures(chat.id) }
    LaunchedEffect(progress) {
        if (progress > seen) list.animateScrollToItem(newest)
        seen = progress
    }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (sample != null) {
            item {
                Text(
                    stringResource(R.string.example_note),
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { UserBubble(sample.request) }
        }
        when (sample) {
            Example.PICKS, Example.DISCOVER -> reply(blocks, cards)
            Example.CHANGES -> item { ChangePreview() }
            null -> Unit
        }
        for (at in first..last) {
            item { UserBubble(chat.messages[at]) }
            val answer = chat.replies[at]
            if (answer != null) {
                reply(answer.blocks, cards)
                answer.proposal?.let { item { ProposalCard(it, chat.id, at, assistant, actions) } }
            } else if (at == last) {
                val step = assistant.step(chat)
                item { if (step != null) Working(step) else Unanswered(assistant.problem(chat), { assistant.answer(chat.id) }, actions) }
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterEnd) {
        Surface(
            Modifier.widthIn(max = 300.dp),
            RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun Answer(text: String, source: String? = null) {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AssistantAvatar()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            if (source != null) Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shown until the answer is there. [step] is what is being searched for, or empty. */
@Composable
private fun Working(step: String) {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LoadingIndicator(Modifier.size(32.dp))
        Text(
            if (step.isEmpty()) stringResource(R.string.thinking) else stringResource(R.string.searching_library, step),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Unanswered(problem: String?, onRetry: () -> Unit, actions: AppActions) {
    Column {
        Answer(problem ?: stringResource(R.string.no_answer))
        Row(Modifier.padding(start = 48.dp, top = 4.dp)) {
            TextButton(onRetry) { Text(stringResource(R.string.try_again)) }
            if (problem != null) TextButton({ actions.navigator.open(settingsRoute(SettingsPage.AI)) }) { Text(stringResource(R.string.ai_models)) }
        }
    }
}

private val ChangeKind.icon: ImageVector
    get() = when (this) {
        ChangeKind.NEW, ChangeKind.ADD, ChangeKind.LIBRARY -> Icons.Plus
        ChangeKind.RENAME, ChangeKind.TAG, ChangeKind.SCORE -> Icons.Edit
        ChangeKind.REMOVE, ChangeKind.DELETE -> Icons.Close
        ChangeKind.MOVE, ChangeKind.ORDER -> Icons.Move
        ChangeKind.SAVE -> Icons.Heart
    }

/** The changes the assistant proposes. They happen when the user applies them, and can be undone from here. */
@Composable
private fun ProposalCard(proposal: Proposal, chatId: Long, at: Int, assistant: AssistantViewModel, actions: AppActions) {
    val applied = proposal.status == ProposalStatus.APPLIED
    val changed = stringResource(R.string.library_changed)
    val failed = { actions.notify(changed, null) }
    val count = proposal.lines.size
    ChangeCard(
        title = pluralStringResource(if (applied) R.plurals.changes_applied else R.plurals.changes, count, count),
        status = proposal.status,
        onApply = { assistant.apply(chatId, at, failed) },
        onDiscard = { assistant.discard(chatId, at) },
        onBack = { if (applied) assistant.undo(chatId, at, failed) else assistant.showAgain(chatId, at) },
    ) {
        for (line in proposal.lines) Change(line.kind.icon, line.title, line.detail)
    }
}

/** [onBack] undoes applied changes, or brings discarded ones back. */
@Composable
private fun ChangeCard(title: String, status: ProposalStatus, onApply: () -> Unit, onDiscard: () -> Unit, onBack: () -> Unit, lines: @Composable () -> Unit) {
    ReplyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Badge(stringResource(R.string.ai_proposal))
        }
        Column(Modifier.alpha(if (status == ProposalStatus.DISCARDED) .5f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { lines() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            if (status == ProposalStatus.PENDING) {
                TextButton(onDiscard) { Text(stringResource(R.string.discard)) }
                Button(onApply) { Text(stringResource(R.string.apply)) }
            } else {
                val applied = status == ProposalStatus.APPLIED
                Text(
                    stringResource(if (applied) R.string.applied_note else R.string.discarded_note),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(onBack) { Text(stringResource(if (applied) R.string.undo else R.string.show_again)) }
            }
        }
    }
}

/** The sample's changes. They only change the card itself. */
@Composable
private fun ChangePreview() {
    var status by rememberSaveable { mutableStateOf(ProposalStatus.PENDING) }
    val (intro, title) = when (status) {
        ProposalStatus.PENDING -> R.string.example_changes to R.string.example_changes_title
        ProposalStatus.APPLIED -> R.string.example_applied to R.string.example_applied_title
        ProposalStatus.DISCARDED -> R.string.example_discarded to R.string.example_changes_title
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Answer(stringResource(intro))
        ChangeCard(
            stringResource(title),
            status,
            onApply = { status = ProposalStatus.APPLIED },
            onDiscard = { status = ProposalStatus.DISCARDED },
            onBack = { status = ProposalStatus.PENDING },
        ) {
            Change(Icons.Edit, stringResource(R.string.example_change_1), stringResource(R.string.example_change_1_detail))
            Change(Icons.Move, stringResource(R.string.example_change_2), stringResource(R.string.example_change_2_detail))
            Change(Icons.Refresh, stringResource(R.string.example_change_3), stringResource(R.string.example_change_3_detail))
        }
    }
}

@Composable
private fun Change(icon: ImageVector, title: String, detail: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), scheme.surface) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(scheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = scheme.onSecondaryContainer)
            }
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** A card lined up with the assistant's text. */
@Composable
internal fun ReplyCard(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}
