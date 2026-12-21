package com.vldrzh.musicore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The prototype's grouped list: rows with 28 dp outer corners and 6 dp corners where they touch,
 * 2 dp apart. Every row is told its shape and colour by the group.
 */
class SettingsGroupScope {
    internal class Entry(val info: Boolean, val content: @Composable (Shape, Color) -> Unit)

    internal val rows = mutableListOf<Entry>()

    fun row(info: Boolean = false, content: @Composable (shape: Shape, color: Color) -> Unit) {
        rows += Entry(info, content)
    }

    /** A row that opens another page. */
    fun nav(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) = row { shape, color ->
        RowSurface(shape, color, onClick = onClick) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
            RowText(title, detail, Modifier.weight(1f), maxLines = 2)
            Icon(Icons.Forward, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    fun switch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) = row { shape, color ->
        RowSurface(shape, color, Modifier.clip(shape).toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
            RowText(title, detail, Modifier.weight(1f), maxLines = 3)
            Switch(checked, onCheckedChange = null)
        }
    }

    fun radio(title: String, detail: String, selected: Boolean, onClick: () -> Unit) = row { shape, color ->
        RowSurface(shape, color, Modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick)) {
            RadioButton(selected, onClick = null)
            RowText(title, detail, Modifier.weight(1f), maxLines = 3)
        }
    }

    /** A setting with a short value on its right. [onClick] changes it, when it can be changed. */
    fun value(title: String, detail: String, value: String, onClick: (() -> Unit)? = null) = row { shape, color ->
        RowSurface(shape, color, onClick = onClick) {
            RowText(title, detail, Modifier.weight(1f), maxLines = 3)
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    value,
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }

    /** A note with an icon, on a stronger background than the settings. */
    fun info(icon: ImageVector, title: String, detail: String) = row(info = true) { shape, color ->
        RowSurface(shape, color, alignment = Alignment.Top) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            RowText(title, detail, Modifier.weight(1f), maxLines = Int.MAX_VALUE)
        }
    }

    /** Anything that needs the full width, such as text fields. */
    fun block(content: @Composable ColumnScope.() -> Unit) = row { shape, color ->
        Surface(Modifier.fillMaxWidth(), shape, color) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
private fun RowSurface(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    alignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    val body: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = alignment,
            content = content,
        )
    }
    if (onClick == null) Surface(modifier.fillMaxWidth(), shape, color, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = color, content = body)
}

private val Outer = 28.dp
private val Inner = 6.dp

private fun shapeAt(index: Int, count: Int) = RoundedCornerShape(
    topStart = if (index == 0) Outer else Inner, topEnd = if (index == 0) Outer else Inner,
    bottomStart = if (index == count - 1) Outer else Inner, bottomEnd = if (index == count - 1) Outer else Inner,
)

/** A titled group of rows. */
@Composable
fun SettingsGroup(@StringRes title: Int?, build: @Composable SettingsGroupScope.() -> Unit) {
    val scope = SettingsGroupScope()
    scope.build()
    val rows = scope.rows
    if (title != null) {
        Text(
            stringResource(title),
            Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row ->
            row.content(
                shapeAt(index, rows.size),
                if (row.info) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
            )
        }
    }
}

/** A full-width pill button below a group. */
@Composable
fun SettingsButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    kind: ButtonKind = ButtonKind.FILLED,
    enabled: Boolean = true,
) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    val label: @Composable RowScope.() -> Unit = {
        Icon(icon, null, Modifier.size(20.dp))
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
    }
    when (kind) {
        ButtonKind.FILLED -> Button(onClick, modifier, enabled, content = label)
        ButtonKind.OUTLINED -> OutlinedButton(onClick, modifier, enabled, content = label)
        ButtonKind.DANGER -> OutlinedButton(
            onClick, modifier, enabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            content = label,
        )
    }
}

enum class ButtonKind { FILLED, OUTLINED, DANGER }

/** Round colour choices. [label] names each one for TalkBack. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Swatches(colors: List<Color>, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        colors.forEachIndexed { index, color ->
            val on = index == selected
            Box(
                Modifier.size(48.dp)
                    .border(3.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .padding(4.dp)
                    .background(color, CircleShape)
                    .selectable(on, role = Role.RadioButton, onClick = { onSelect(index) })
                    .semantics { contentDescription = labels[index] },
                contentAlignment = Alignment.Center,
            ) {
                if (on) Icon(Icons.Check, null, Modifier.size(22.dp), tint = Color(0xFF00131F))
            }
        }
    }
}
