package com.zhaizonghe.suibi.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.sync.CloudState
import com.zhaizonghe.suibi.data.sync.CloudSync
import com.zhaizonghe.suibi.data.sync.SyncAction
import com.zhaizonghe.suibi.data.sync.SyncRecord
import com.zhaizonghe.suibi.util.formatDate
import kotlinx.coroutines.flow.drop

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudSettings(state: CloudState, cloud: CloudSync, available: Boolean, hasNotes: Boolean) {
    val config = state.config
    val enabled = available && state.ready && !state.busy
    val focus = LocalFocusManager.current
    var visible by remember(config.server) { mutableStateOf(false) }
    // 密码不进入界面实例状态，重新创建页面时从同步配置取值。
    val password = remember(state.ready, config.server) { TextFieldState(config.password) }
    LaunchedEffect(password) {
        snapshotFlow { password.text.toString() }.drop(1).collect { text ->
            val latest = cloud.state.value.config
            if (latest.server == config.server && text != latest.password) {
                cloud.configure(latest.copy(password = text))
            }
        }
    }
    val record = remember(state.record, config.server, config.account, hasNotes) {
        runCatching { state.record.forAccount(config.identity(), hasNotes) }.getOrDefault(SyncRecord())
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = config.server, singleLine = true, enabled = enabled,
            onValueChange = { cloud.configure(config.copy(server = it)) },
            label = { Text(stringResource(R.string.cloud_server)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = config.account, singleLine = true, enabled = enabled,
            onValueChange = { cloud.configure(config.copy(account = it)) },
            label = { Text(stringResource(R.string.cloud_account)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedSecureTextField(
            state = password, enabled = enabled,
            label = { Text(stringResource(R.string.cloud_password)) },
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            trailingIcon = {
                IconButton(onClick = { visible = !visible }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                    Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        stringResource(if (visible) R.string.cloud_hide else R.string.cloud_show))
                }
            },
            supportingText = { Text(stringResource(R.string.cloud_password_hint)) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                value = config.automatic, enabled = enabled, role = Role.Switch,
                onValueChange = { cloud.configure(config.copy(automatic = it)) }
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.cloud_automatic), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.cloud_auto_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = config.automatic, enabled = enabled, onCheckedChange = null)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(8.dp), onClick = {
                    focus.clearFocus()
                    visible = false
                    cloud.test()
                }) { Text(stringResource(R.string.cloud_test)) }
            Button(enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(8.dp), onClick = {
                    focus.clearFocus()
                    visible = false
                    cloud.sync()
                }) { Text(stringResource(R.string.cloud_now)) }
        }
        if (state.progress != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val time = if (record.lastSuccess > 0) formatDate(record.lastSuccess) else stringResource(R.string.cloud_never)
            Text(stringResource(R.string.cloud_last, time), style = MaterialTheme.typography.bodyMedium)
            val message = state.progress ?: state.feedback
            if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary)
            if (message != record.result && record.result.isNotBlank()) {
                Text(stringResource(R.string.cloud_result, record.result), style = MaterialTheme.typography.bodyMedium)
            }
            if (record.dirty) Text(stringResource(R.string.cloud_dirty),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (state.conflict != null) {
        AlertDialog(
            onDismissRequest = { cloud.resolve(null) },
            title = { Text(stringResource(R.string.cloud_conflict)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cloud_warning))
                    Button(onClick = { cloud.resolve(SyncAction.UPLOAD) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.cloud_keep_local))
                    }
                    OutlinedButton(onClick = { cloud.resolve(SyncAction.DOWNLOAD) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.cloud_keep_remote), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { cloud.resolve(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
