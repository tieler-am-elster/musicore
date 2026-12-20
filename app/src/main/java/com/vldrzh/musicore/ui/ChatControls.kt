package com.vldrzh.musicore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.R
import com.vldrzh.musicore.data.Chat

/** A chat's button above the input. Tapping opens the chat; holding shows its menu. */
@Composable
fun ChatChip(chat: Chat, open: Boolean, assistant: AssistantViewModel, actions: AppActions, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Box(modifier) {
        // Material's chips can't be held, so this one copies their look.
        Surface(
            Modifier.minimumInteractiveComponentSize().height(32.dp).clip(shape)
                .combinedClickable(
                    role = Role.Tab,
                    onLongClickLabel = stringResource(R.string.chat_options),
                    onLongClick = { menu = true },
                    onClick = { assistant.open(chat.id) },
                )
                .semantics { selected = open },
            shape,
            if (open) scheme.secondaryContainer else Color.Transparent,
            if (open) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
            border = if (open) null else BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Row(
                Modifier.padding(start = if (chat.pinned) 8.dp else 16.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (chat.pinned) Icon(Icons.Pin, stringResource(R.string.pinned), Modifier.size(16.dp))
                Text(
                    chat.title,
                    Modifier.widthIn(max = 200.dp),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ChatMenu(chat, menu, { menu = false }, { actions.navigator.open(Route(Place.CHATS, chat.id)) }, assistant, actions)
    }
}

/** What can be done with one chat. [onSelect] starts choosing several. */
@Composable
fun ChatMenu(chat: Chat, open: Boolean, onClose: () -> Unit, onSelect: () -> Unit, assistant: AssistantViewModel, actions: AppActions) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    val deleted = stringResource(R.string.chat_deleted, chat.title)

    @Composable
    fun Choice(icon: ImageVector, label: String, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.labelLarge) },
        onClick = { onClose(); onClick() },
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp)) },
    )

    DropdownMenu(open, onClose, shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Choice(Icons.Edit, stringResource(R.string.rename)) { renaming = true }
        Choice(Icons.Pin, stringResource(if (chat.pinned) R.string.unpin else R.string.pin)) {
            assistant.setPinned(listOf(chat.id), !chat.pinned)
        }
        Choice(Icons.SelectAll, stringResource(R.string.select_chats), onSelect)
        Choice(Icons.Delete, stringResource(R.string.delete)) { actions.notify(deleted, assistant.delete(listOf(chat.id))) }
    }
    if (renaming) RenameDialog(chat.title, { renaming = false }) { assistant.rename(chat.id, it) }
}

@Composable
private fun RenameDialog(title: String, onClose: () -> Unit, onRename: (String) -> Unit) {
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(title, TextRange(0, title.length))) }
    val focus = remember { FocusRequester() }
    val save = {
        if (name.text.isNotBlank()) {
            onRename(name.text)
            onClose()
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rename_chat)) },
        text = {
            OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, shape = RoundedCornerShape(12.dp),
                label = { Text(stringResource(R.string.chat_name)) },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { save() },
            )
        },
        confirmButton = { TextButton(save, enabled = name.text.isNotBlank()) { Text(stringResource(R.string.rename)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
