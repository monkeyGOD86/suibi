package com.zhaizonghe.suibi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.ui.screens.*
import com.zhaizonghe.suibi.ui.theme.LocalStyle
import com.zhaizonghe.suibi.ui.theme.heading

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuibiApp(model: SuibiViewModel, state: UiState) {
    val editor by model.editor.state.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val busy = state.transfer != null || state.importCount != null
    LaunchedEffect(model, host) {
        model.notices.collect { notice ->
            val message = notice.count?.let { context.getString(notice.message, it) }
                ?: context.getString(notice.message)
            val result = host.showSnackbar(
                message = message,
                actionLabel = notice.deleted?.let { context.getString(R.string.undo) },
                duration = if (notice.deleted == null) SnackbarDuration.Short else SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) notice.deleted?.let(model::undo)
        }
    }

    editor?.let {
        EditorScreen(it, model.editor, model::image, model::notifyUser, host)
        return
    }

    BackHandler(enabled = state.settingsOpen || state.query.isNotEmpty()) {
        if (!busy) {
            if (state.settingsOpen) model.showSettings(false) else model.search("")
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Text(stringResource(if (state.settingsOpen) R.string.settings else R.string.home),
                    style = LocalStyle.current.heading)
            })
        },
        snackbarHost = { SnackbarHost(host) },
        floatingActionButton = {
            if (!state.settingsOpen) {
                ExtendedFloatingActionButton(
                    onClick = { model.editor.open() },
                    modifier = Modifier.heightIn(min = 64.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Outlined.Edit, null, Modifier.size(28.dp)) },
                    text = { Text(stringResource(R.string.new_note), style = MaterialTheme.typography.titleMedium) }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = !state.settingsOpen, enabled = !busy,
                    onClick = { model.showSettings(false) },
                    icon = { Icon(Icons.Outlined.AutoStories, null) },
                    label = { Text(stringResource(R.string.home)) }
                )
                NavigationBarItem(
                    selected = state.settingsOpen, enabled = !busy,
                    onClick = { model.showSettings(true) },
                    icon = { Icon(Icons.Outlined.Settings, null) },
                    label = { Text(stringResource(R.string.settings)) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (state.settingsOpen) {
                SettingsScreen(state, model::changeSettings, model::export, model::checkImport,
                    model::finishImport, model::notifyUser)
            } else {
                HomeScreen(state, listState, model::search, model.editor::open, model::pin,
                    model::delete, model::image)
            }
        }
    }
}
