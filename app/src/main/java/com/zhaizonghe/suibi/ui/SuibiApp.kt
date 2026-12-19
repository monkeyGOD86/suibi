package com.zhaizonghe.suibi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.ui.components.FloatingTabs
import com.zhaizonghe.suibi.ui.screens.*
import com.zhaizonghe.suibi.ui.theme.LocalStyle
import com.zhaizonghe.suibi.ui.theme.heading
import kotlinx.coroutines.delay

internal class PendingDelete(val id: Long) {
    var bounds = Rect.Zero
    var reachedThreshold = false
}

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

    var pending by remember { mutableStateOf<PendingDelete?>(null) }
    LaunchedEffect(pending) {
        if (pending != null) {
            delay(4_000)
            pending = null
        }
    }
    BackHandler(enabled = pending != null || state.settingsOpen || state.query.isNotEmpty()) {
        when {
            pending != null -> pending = null
            busy -> Unit
            state.settingsOpen -> model.showSettings(false)
            else -> model.search("")
        }
    }
    val density = LocalDensity.current
    var fabHeight by remember { mutableStateOf(64.dp) }
    Scaffold(
        // 从页面根部观察按下事件，不消费触摸，保留搜索、滚动及其他控件的手势。
        modifier = Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val target = pending
                if (target != null && down.position !in target.bounds) pending = null
            }
        },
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
                    modifier = Modifier.heightIn(min = 64.dp).onSizeChanged {
                        fabHeight = with(density) { it.height.toDp() }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Outlined.Edit, null, Modifier.size(28.dp)) },
                    text = { Text(stringResource(R.string.new_note), style = MaterialTheme.typography.titleMedium) }
                )
            }
        },
        bottomBar = {
            FloatingTabs(state.settingsOpen, enabled = !busy) {
                pending = null
                model.showSettings(it)
            }
        }
    ) { padding ->
        // 内容在悬浮控件下方滚动，底部留白放到滚动区域内部。
        val direction = LocalLayoutDirection.current
        val edges = PaddingValues(
            top = padding.calculateTopPadding(),
            start = padding.calculateStartPadding(direction),
            end = padding.calculateEndPadding(direction)
        )
        val bottom = padding.calculateBottomPadding()
        Box(Modifier.fillMaxSize().padding(edges).consumeWindowInsets(edges)) {
            if (state.settingsOpen) {
                SettingsScreen(state, model::changeSettings, model::export, model::checkImport,
                    model::finishImport, model::notifyUser, bottom + 16.dp, model.cloud)
            } else {
                HomeScreen(state, listState, model::search, model.editor::open, model::pin,
                    model::delete, model::image, bottom + fabHeight + 32.dp, pending,
                    onPendingChange = { pending = it })
            }
        }
    }
}
