package com.example.voiceflow.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * Design kit for the settings screen, modeled on the Google Account menu:
 * - a soft grey page with white blocks;
 * - standalone pills (32dp corners) for single actions;
 * - groups of separate white segments with a 2dp gap between them: 24dp corners at the
 *   group's ends, 4dp in the middle, so the gaps read as thin dividers;
 * - compact rows (≥56dp): [24dp outline icon][title / optional one-line subtitle][native control].
 */

val PillShape = RoundedCornerShape(32.dp)
private val GroupOuter = 24.dp
private val GroupInner = 4.dp
private val SegmentGap = 2.dp

/** Horizontal padding of every row; content under a row's title lines up at [RowTextInset]. */
val RowPadding = 20.dp
val RowTextInset = RowPadding + 24.dp + 18.dp

private val ColorScheme.isLight: Boolean get() = surface.luminance() > 0.5f

/** Page background: soft grey/tinted in light mode, plain surface in dark mode. */
@Composable
fun pageColor(): Color = MaterialTheme.colorScheme.let { if (it.isLight) it.surfaceContainer else it.surface }

/** Block fill: white on the grey page in light mode, a raised tone in dark mode. */
@Composable
fun cardColor(): Color = MaterialTheme.colorScheme.let { if (it.isLight) it.surfaceContainerLowest else it.surfaceContainerHigh }

class GroupScope internal constructor() {
    internal val items = mutableListOf<@Composable () -> Unit>()

    /** One white segment of the group. */
    fun item(content: @Composable () -> Unit) {
        items += content
    }
}

/** A group of segments; a single item becomes a standalone pill. */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    build: GroupScope.() -> Unit,
) {
    val items = GroupScope().apply(build).items
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = RowPadding, top = 8.dp, bottom = 8.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
            items.forEachIndexed { index, content ->
                Surface(
                    shape = segmentShape(index, items.size),
                    color = cardColor(),
                    modifier = Modifier.fillMaxWidth(),
                ) { content() }
            }
        }
    }
}

private fun segmentShape(index: Int, count: Int): Shape = when {
    count == 1 -> PillShape
    index == 0 -> RoundedCornerShape(topStart = GroupOuter, topEnd = GroupOuter, bottomStart = GroupInner, bottomEnd = GroupInner)
    index == count - 1 -> RoundedCornerShape(topStart = GroupInner, topEnd = GroupInner, bottomStart = GroupOuter, bottomEnd = GroupOuter)
    else -> RoundedCornerShape(GroupInner)
}

/** [icon][title / subtitle][trailing]. Clickable when [onClick] is set. */
@Composable
fun SettingsRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(icon, title, subtitle, subtitleColor, iconTint)
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
private fun RowScope.RowText(icon: ImageVector?, title: String, subtitle: String?, subtitleColor: Color, iconTint: Color) {
    if (icon != null) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A row with a trailing switch; the whole row toggles. */
@Composable
fun SwitchRow(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(icon, title, subtitle, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A row that reveals [content] inside the same segment; a subtle chevron turns with it. */
@Composable
fun ExpandableRow(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingExtra: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Column(Modifier.fillMaxWidth()) {
        SettingsRow(
            icon = icon,
            title = title,
            subtitle = subtitle,
            subtitleColor = subtitleColor,
            onClick = { onExpandedChange(!expanded) },
        ) {
            if (trailingExtra != null) {
                trailingExtra()
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotation),
            )
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(
                Modifier.fillMaxWidth().padding(start = RowTextInset, end = RowPadding, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}
