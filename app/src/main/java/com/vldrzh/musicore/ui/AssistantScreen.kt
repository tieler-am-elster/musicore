package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vldrzh.musicore.Links
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.Chat

@Composable
fun AssistantScreen(assistant: AssistantViewModel, player: Player, actions: AppActions) {
    val chat = assistant.current
    var draft by rememberSaveable { mutableStateOf("") }

    Column(Modifier.imePadding()) {
        TopBar(
            stringResource(R.string.assistant),
            onBack = { actions.navigator.open(Route(Place.CHATS)) },
            backIcon = Icons.Menu,
            backLabel = stringResource(R.string.manage_chats),
        ) {
            if (chat != null) IconAction(Icons.Plus, stringResource(R.string.new_chat), assistant::newChat)
            IconAction(Icons.Settings, stringResource(R.string.settings), { actions.navigator.open(Route(Place.SETTINGS)) })
        }
        Box(Modifier.weight(1f)) {
            key(chat?.id) { if (chat == null) NewChat { draft = it } else Conversation(chat, player, actions) }
        }
        val chips = rememberLazyListState()
        val position = assistant.chats.indexOfFirst { it.id == chat?.id }
        LaunchedEffect(chat?.id, position) { if (position >= 0) chips.animateScrollToItem(position) }
        LazyRow(state = chips, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(assistant.chats, key = { it.id }) { ChatChip(it, it.id == chat?.id, assistant, actions, Modifier.animateItem()) }
        }
        val send = { assistant.ask(draft); draft = "" }
        PillField(
            draft,
            { draft = it },
            stringResource(R.string.ask_hint),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            imeAction = ImeAction.Send,
            onDone = send,
            trailing = {
                FilledIconButton(send, Modifier.size(40.dp), enabled = draft.isNotBlank()) {
                    Icon(Icons.Send, stringResource(R.string.send), Modifier.size(20.dp))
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
private fun Conversation(chat: Chat, player: Player, actions: AppActions) {
    val sample = chat.sample
    val list = rememberLazyListState()
    // Goes to the newest message when one is sent, but leaves a chat that was just opened where it is.
    var seen by rememberSaveable { mutableIntStateOf(chat.messages.size) }
    LaunchedEffect(chat.messages.size) {
        if (chat.messages.size > seen) list.animateScrollToItem(list.layoutInfo.totalItemsCount - 1)
        seen = chat.messages.size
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
            Example.PICKS -> {
                item { Answer(stringResource(R.string.example_picks), stringResource(R.string.example_picks_source)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(EXAMPLE_PICKS) { index, pick -> PickCard(index, pick, player, actions) }
                    }
                }
            }
            Example.DISCOVER -> {
                item { Answer(stringResource(R.string.example_discover)) }
                item { DiscoveryCard(player, actions) }
                item {
                    Text(
                        stringResource(R.string.example_discover_note),
                        Modifier.padding(start = 60.dp, end = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Example.CHANGES -> item { ChangePreview() }
            null -> Unit
        }
        for (text in chat.messages.drop(if (sample == null) 0 else 1)) {
            item { UserBubble(text) }
            item { Answer(stringResource(R.string.not_connected)) }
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
private fun Answer(text: String, source: String? = null) {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AssistantAvatar()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            if (source != null) Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PickCard(index: Int, pick: Pick, player: Player, actions: AppActions) {
    // Only for show: these albums are samples, so there is nothing in the library to save.
    var liked by rememberSaveable { mutableStateOf(index == 0) }
    val context = LocalContext.current
    val colors = coverColors(index)
    val link = Links.search("${pick.artist} ${pick.album}")
    val copied = stringResource(R.string.link_copied)
    Surface(Modifier.width(292.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Box(
                Modifier.fillMaxWidth().height(124.dp).clipToBounds().background(colors.background)
                    .cornerBlob(index, colors.blob, 168.dp, 26.dp),
            ) {
                Text(
                    initials(pick.artist),
                    Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 10.dp),
                    color = colors.ink, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp,
                )
                IconToggleButton(
                    liked,
                    { liked = it },
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(40.dp),
                    colors = IconButtonDefaults.iconToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.surface,
                        checkedContentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(if (liked) Icons.HeartFilled else Icons.Heart, stringResource(R.string.save), Modifier.size(22.dp))
                }
            }
            Column(Modifier.padding(16.dp)) {
                RowText(pick.artist, stringResource(R.string.album_of, pick.album))
                Text(pick.reason, Modifier.padding(top = 8.dp).heightIn(min = 60.dp), style = MaterialTheme.typography.bodyMedium)
                SplitAction(
                    stringResource(R.string.open_in, player.label),
                    Icons.Open,
                    onClick = { actions.play(link, null) },
                    choices = listOf(
                        MenuChoice(stringResource(R.string.open_in, player.other.label)) { actions.play(link, player.other) },
                        MenuChoice(stringResource(R.string.copy_link)) { Links.copy(context, link); actions.notify(copied, null) },
                    ),
                    modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DiscoveryCard(player: Player, actions: AppActions) {
    var added by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val link = Links.search("Year of No Light Ausserwelt")
    ReplyCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(scheme.tertiaryContainer)
                    .cornerBlob(2, scheme.tertiary.copy(alpha = .5f), 96.dp, 22.dp),
            ) {
                Text(
                    "Yo",
                    Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 6.dp),
                    color = scheme.onTertiaryContainer, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Badge(stringResource(R.string.not_in_library), scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
                RowText("Ausserwelt", stringResource(R.string.album_of, "Year of No Light"))
            }
        }
        Text(stringResource(R.string.example_discover_reason), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                { added = !added },
                Modifier.height(40.dp),
                colors = if (added) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
                contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
            ) {
                Icon(if (added) Icons.Check else Icons.Plus, null, Modifier.size(18.dp))
                Text(stringResource(if (added) R.string.added else R.string.add_to_library), Modifier.padding(start = 8.dp), maxLines = 1)
            }
            SplitAction(
                stringResource(R.string.search),
                Icons.Search,
                onClick = { actions.play(link, null) },
                choices = listOf(player, player.other).map { choice ->
                    MenuChoice(stringResource(R.string.search_in, choice.label)) { actions.play(link, choice) }
                },
                modifier = Modifier.weight(1f),
            )
        }
        if (added) {
            Text(stringResource(R.string.example_added), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

private enum class Phase(@StringRes val intro: Int, @StringRes val title: Int) {
    PENDING(R.string.example_changes, R.string.example_changes_title),
    APPLIED(R.string.example_applied, R.string.example_applied_title),
    DISCARDED(R.string.example_discarded, R.string.example_changes_title),
}

@Composable
private fun ChangePreview() {
    var phase by rememberSaveable { mutableStateOf(Phase.PENDING) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Answer(stringResource(phase.intro))
        ReplyCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(phase.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Badge(stringResource(R.string.ai_proposal))
            }
            Column(
                Modifier.alpha(if (phase == Phase.DISCARDED) .5f else 1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Change(Icons.Edit, R.string.example_change_1, R.string.example_change_1_detail)
                Change(Icons.Move, R.string.example_change_2, R.string.example_change_2_detail)
                Change(Icons.Refresh, R.string.example_change_3, R.string.example_change_3_detail)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (phase == Phase.PENDING) {
                    TextButton({ phase = Phase.DISCARDED }) { Text(stringResource(R.string.discard)) }
                    Button({ phase = Phase.APPLIED }) { Text(stringResource(R.string.apply)) }
                } else {
                    val applied = phase == Phase.APPLIED
                    Text(
                        stringResource(if (applied) R.string.applied_note else R.string.discarded_note),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton({ phase = Phase.PENDING }) { Text(stringResource(if (applied) R.string.undo else R.string.show_again)) }
                }
            }
        }
    }
}

@Composable
private fun Change(icon: ImageVector, @StringRes title: Int, @StringRes detail: Int) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), scheme.surface) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(scheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = scheme.onSecondaryContainer)
            }
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** A card lined up with the assistant's text. */
@Composable
private fun ReplyCard(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}
