package com.zhaizonghe.suibi.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.R

@Composable
internal fun FloatingTabs(settingsOpen: Boolean, enabled: Boolean, select: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        ).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.width(248.dp),
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 4.dp
        ) {
            BoxWithConstraints(Modifier.padding(4.dp)) {
                val tabWidth = maxWidth / 2
                val offset by animateDpAsState(
                    targetValue = if (settingsOpen) tabWidth else 0.dp,
                    animationSpec = tween(250), label = "底部导航滑块"
                )
                Box(Modifier.matchParentSize()) {
                    Spacer(Modifier.offset { IntOffset(offset.roundToPx(), 0) }
                        .width(tabWidth).fillMaxHeight().background(colors.primaryContainer, CircleShape))
                }
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    TabOption(!settingsOpen, enabled, Icons.Outlined.AutoStories, R.string.home) { select(false) }
                    TabOption(settingsOpen, enabled, Icons.Outlined.Settings, R.string.settings) { select(true) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TabOption(
    selected: Boolean, enabled: Boolean, icon: ImageVector, label: Int, click: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        Modifier.weight(1f).clip(CircleShape)
            .selectable(selected, enabled = enabled, role = Role.Tab, onClick = click)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint)
        Text(stringResource(label), color = tint, style = MaterialTheme.typography.labelLarge)
    }
}
