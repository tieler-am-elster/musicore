package com.vldrzh.musicore.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.Chat

/** All chats, with keyword search. [preselected] is a chat that starts out selected, or 0. */
@Composable
fun ChatsScreen(assistant: AssistantViewModel, preselected: Long, actions: AppActions) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(listOf(preselected).filter { it != 0L }) }
    var selecting by rememberSaveable { mutableStateOf(preselected != 0L) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    val chats = assistant.chats
    val shown = remember(chats, query) { chats.filter { it.matches(query) } }
    // Only chats in view count, so a delete never takes one that the search hides.
    val selected = shown.filter { it.id in picked }
    val stopSelecting = { selecting = false; picked = emptyList() }
    val toggle = { chat: Chat -> picked = if (chat.id in picked) picked - chat.id else picked + chat.id }
    val newChat = { assistant.newChat(); actions.navigator.back() }

    val message = if (selected.size == 1) {
        stringResource(R.string.chat_deleted, selected.first().title)
    } else {
        pluralStringResource(R.plurals.chats_deleted, selected.size, selected.size)
    }
    val delete = {
        actions.notify(message, assistant.delete(selected.map { it.id }))
        stopSelecting()
    }

    BackHandler(selecting, stopSelecting)

    Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Column {
            TopBar(stringResource(R.string.chats), onBack = actions.navigator::back) {
                if (chats.isNotEmpty() && !selecting) IconAction(Icons.SelectAll, stringResource(R.string.select_chats), { selecting = true })
                IconAction(Icons.Plus, stringResource(R.string.new_chat), newChat)
            }
            PillField(
                query,
                { query = it },
                stringResource(R.string.search_chats),
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                leading = { Icon(Icons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailing = if (query.isEmpty()) null else ({ IconAction(Icons.Close, stringResource(R.string.clear_search), { query = "" }) }),
            )
            when {
                chats.isEmpty() -> EmptyState(stringResource(R.string.no_chats)) { Button(newChat) { Text(stringResource(R.string.new_chat)) } }
                shown.isEmpty() -> EmptyState(stringResource(R.string.no_chat_matches, query.trim()))
            }
            LazyColumn(
                // Room for the selection bar, so it never covers the last chat.
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(shown, key = { it.id }) { chat ->
                    ChatRow(
                        chat,
                        query,
                        selecting = selecting,
                        isSelected = selecting && chat.id in picked,
                        onClick = {
                            if (selecting) {
                                toggle(chat)
                            } else {
                                assistant.open(chat.id)
                                actions.navigator.back()
                            }
                        },
                        onSelect = { selecting = true; toggle(chat) },
                        assistant,
                        actions,
                        Modifier.animateItem(),
                    )
                }
            }
        }
        AnimatedVisibility(
            selecting,
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            val unpin = selected.isNotEmpty() && selected.all { it.pinned }
            SelectionBar(selected.size, stopSelecting) { tint ->
                val all = selected.size == shown.size
                IconAction(
                    Icons.SelectAll,
                    stringResource(if (all) R.string.select_none else R.string.select_all),
                    { picked = if (all) emptyList() else shown.map { it.id } },
                    tint,
                )
                if (selected.isNotEmpty()) {
                    IconAction(
                        Icons.Pin,
                        stringResource(if (unpin) R.string.unpin else R.string.pin),
                        { assistant.setPinned(selected.map { it.id }, !unpin); stopSelecting() },
                        tint,
                    )
                    IconAction(Icons.Delete, stringResource(R.string.delete), { if (selected.size > 1) confirming = true else delete() }, tint)
                }
            }
        }
    }

    if (confirming && selected.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(pluralStringResource(R.plurals.delete_chats, selected.size, selected.size)) },
            text = { Text(stringResource(R.string.delete_chats_note)) },
            confirmButton = { TextButton({ confirming = false; delete() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ChatRow(
    chat: Chat,
    query: String,
    selecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onSelect: () -> Unit,
    assistant: AssistantViewModel,
    actions: AppActions,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) scheme.surfaceContainer else Color.Transparent)
            .combinedClickable(onLongClickLabel = stringResource(R.string.select_chats), onLongClick = onSelect, onClick = onClick)
            .semantics { if (selecting) selected = isSelected }
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(if (isSelected) scheme.primary else scheme.secondaryContainer, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isSelected) Icons.Check else Icons.Chat, null, Modifier.size(22.dp),
                tint = if (isSelected) scheme.onPrimary else scheme.onSecondaryContainer,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (chat.pinned) Icon(Icons.Pin, stringResource(R.string.pinned), Modifier.size(16.dp), tint = scheme.primary)
                Text(chat.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                chat.preview(query),
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            DateUtils.getRelativeTimeSpanString(LocalContext.current, chat.updatedAt).toString(),
            Modifier.padding(end = if (selecting) 16.dp else 0.dp),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        if (!selecting) {
            var menu by remember { mutableStateOf(false) }
            Box {
                IconAction(Icons.More, stringResource(R.string.options_for, chat.title), { menu = true })
                ChatMenu(chat, menu, { menu = false }, onSelect, assistant, actions)
            }
        }
    }
}
