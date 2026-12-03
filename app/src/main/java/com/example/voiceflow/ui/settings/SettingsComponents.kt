package com.example.voiceflow.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropCard
import com.example.voiceflow.ui.drop.DropEnter
import com.example.voiceflow.ui.drop.DropExit
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropMark
import com.example.voiceflow.ui.drop.DropSwitch
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.DropTile
import com.example.voiceflow.ui.drop.dropPress
import com.example.voiceflow.ui.drop.settleSpring

/*
 * Building blocks of the settings screen: drop cards holding rows, with inset hairlines between them.
 * Rows (≥56dp): [38dp teardrop with an icon][title / optional subtitle][control].
 */

/** Horizontal padding of every row; content under a row's title lines up at [RowTextInset]. */
val RowPadding = 20.dp
val RowTextInset = RowPadding + 38.dp + 14.dp

class GroupScope internal constructor() {
    internal val items = mutableListOf<@Composable () -> Unit>()

    /** One section of the card. */
    fun item(content: @Composable () -> Unit) {
        items += content
    }
}

/** A titled card; hairlines separate its sections. */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    build: GroupScope.() -> Unit,
) {
    val items = GroupScope().apply(build).items
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Row(Modifier.padding(start = 10.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                DropMark(Modifier.size(9.dp, 13.dp))
                Spacer(Modifier.width(8.dp))
                DropText(title, style = Drop.type.heading, modifier = Modifier.semantics { heading() })
            }
        }
        DropCard {
            Column {
                items.forEachIndexed { index, content ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .padding(start = RowTextInset, end = RowPadding)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Drop.colors.line),
                        )
                    }
                    content()
                }
            }
        }
    }
}

/** [icon][title / subtitle][trailing]. Clickable when [onClick] is set. */
@Composable
fun SettingsRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = Drop.colors.inkSoft,
    iconTint: Color = Drop.colors.onWash,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(interaction, LocalIndication.current, onClick = onClick).dropPress(interaction) else Modifier)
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
        DropTile(size = 38.dp) {
            DropIcon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        DropText(title, style = Drop.type.body, color = Drop.colors.ink)
        if (subtitle != null) {
            DropText(
                subtitle,
                style = Drop.type.note,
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
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(checked, interaction, LocalIndication.current, enabled, Role.Switch, onCheckedChange)
            .dropPress(interaction)
            .padding(horizontal = RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(icon, title, subtitle, Drop.colors.inkSoft, Drop.colors.onWash)
        Spacer(Modifier.width(12.dp))
        DropSwitch(checked, enabled)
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
    subtitleColor: Color = Drop.colors.inkSoft,
    trailingExtra: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, settleSpring(), label = "chevron")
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
            DropIcon(
                Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = Drop.colors.inkSoft,
                modifier = Modifier.rotate(rotation),
            )
        }
        AnimatedVisibility(visible = expanded, enter = DropEnter, exit = DropExit) {
            Column(
                Modifier.fillMaxWidth().padding(start = RowTextInset, end = RowPadding, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}
