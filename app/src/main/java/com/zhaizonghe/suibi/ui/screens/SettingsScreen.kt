package com.zhaizonghe.suibi.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.*
import com.zhaizonghe.suibi.data.sync.CloudSync
import com.zhaizonghe.suibi.ui.Transfer
import com.zhaizonghe.suibi.ui.UiState
import com.zhaizonghe.suibi.ui.theme.swatch
import com.zhaizonghe.suibi.util.backupName

@Composable
fun SettingsScreen(
    state: UiState, change: (Settings) -> Unit, export: (Uri) -> Unit, check: (Uri) -> Unit,
    finish: (Boolean?) -> Unit, notify: (Int) -> Unit, bottomPadding: Dp, cloud: CloudSync
) {
    val context = LocalContext.current
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    val create = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(export) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(check) }
    val sync by cloud.state.collectAsStateWithLifecycle()
    val available = state.transfer == null && state.importCount == null
    val enabled = available && !sync.busy
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, bottom = bottomPadding)) {
        Section(R.string.appearance)
        Appearance(state.settings, change)
        HorizontalDivider(Modifier.padding(top = 16.dp))
        Section(R.string.library)
        Text(stringResource(R.string.count, state.notes.size), style = MaterialTheme.typography.titleMedium)
        BackupAction(Icons.Outlined.FileUpload, R.string.export_backup, R.string.export_hint, enabled) {
            runCatching { create.launch(backupName()) }.onFailure { notify(R.string.saf_error) }
        }
        BackupAction(Icons.Outlined.FileDownload, R.string.import_backup, R.string.import_hint, enabled) {
            runCatching {
                open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }.onFailure { notify(R.string.saf_error) }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp))
        Section(R.string.cloud_title)
        CloudSettings(sync, cloud, available, state.notes.isNotEmpty())
        HorizontalDivider(Modifier.padding(top = 12.dp))
        Section(R.string.about)
        Text(stringResource(R.string.version, version), style = MaterialTheme.typography.titleMedium)
        listOf(R.string.privacy, R.string.weather_credit).forEach {
            Text(stringResource(it), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    state.transfer?.let { transfer ->
        AlertDialog(onDismissRequest = {}, confirmButton = {}, text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(when (transfer) {
                    Transfer.EXPORT -> R.string.exporting
                    Transfer.CHECK -> R.string.checking
                    Transfer.IMPORT -> R.string.importing
                }))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        })
    }
    state.importCount?.let { ImportDialog(it, state.notes.size, finish) }
}

@Composable
private fun Section(id: Int) {
    Text(stringResource(id), Modifier.padding(top = 20.dp, bottom = 12.dp),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Appearance(settings: Settings, change: (Settings) -> Unit) {
    Text(stringResource(R.string.seed), style = MaterialTheme.typography.titleMedium)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Seed.entries.forEach { seed ->
            val label = when (seed) {
                Seed.PURPLE -> R.string.purple
                Seed.BLUE -> R.string.blue
                Seed.TEAL -> R.string.teal
                Seed.ORANGE -> R.string.orange
                Seed.PINK -> R.string.pink
                Seed.DYNAMIC -> R.string.dynamic
            }
            val selected = settings.seed == seed
            Row(
                Modifier.selectable(selected, role = Role.RadioButton) { change(settings.copy(seed = seed)) }
                    .heightIn(min = 52.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tint = if (seed == Seed.DYNAMIC && Build.VERSION.SDK_INT >= 31)
                    dynamicLightColorScheme(LocalContext.current).primary else seed.swatch()
                Box(Modifier.size(30.dp).background(tint, CircleShape), Alignment.Center) {
                    if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = Color.White)
                }
                Text(stringResource(label), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (Build.VERSION.SDK_INT < 31 && settings.seed == Seed.DYNAMIC) {
        Text(stringResource(R.string.dynamic_hint), style = MaterialTheme.typography.bodySmall)
    }
    Choices(R.string.night, listOf(Night.SYSTEM to R.string.system, Night.LIGHT to R.string.light,
        Night.DARK to R.string.dark), settings.night) { change(settings.copy(night = it)) }
    Choices(R.string.style, listOf(Style.CARD to R.string.cards, Style.MINIMAL to R.string.minimal,
        Style.PAPER to R.string.paper), settings.style) { change(settings.copy(style = it)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: Int, options: List<Pair<T, Int>>, current: T, choose: (T) -> Unit) {
    Text(stringResource(title), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            Row(Modifier.heightIn(min = 48.dp).selectable(value == current, role = Role.RadioButton) { choose(value) }
                .padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = value == current, onClick = null)
                Text(stringResource(label), Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun BackupAction(icon: ImageVector, title: Int, hint: Int, enabled: Boolean, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = click)
        .padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.Outlined.ChevronRight, null)
    }
}

@Composable
private fun ImportDialog(count: Int, current: Int, finish: (Boolean?) -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { finish(null) },
        title = { Text(if (confirm) stringResource(R.string.replace_confirm) else stringResource(R.string.import_title, count)) },
        text = {
            Column {
                Text(if (confirm) stringResource(R.string.replace_warning, count)
                    else stringResource(R.string.import_detail, current))
                if (!confirm) {
                    TextButton(onClick = { confirm = true }) {
                        Text(stringResource(R.string.replace), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (confirm) {
                TextButton(onClick = { finish(true) }) {
                    Text(stringResource(R.string.replace), color = MaterialTheme.colorScheme.error)
                }
            } else Button(onClick = { finish(false) }) { Text(stringResource(R.string.merge)) }
        },
        dismissButton = { TextButton(onClick = { finish(null) }) { Text(stringResource(R.string.cancel)) } }
    )
}
