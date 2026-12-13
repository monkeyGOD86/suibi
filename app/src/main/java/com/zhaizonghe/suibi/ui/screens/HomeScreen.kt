package com.zhaizonghe.suibi.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.NoteEntity
import com.zhaizonghe.suibi.data.Style
import com.zhaizonghe.suibi.ui.PendingDelete
import com.zhaizonghe.suibi.ui.UiState
import com.zhaizonghe.suibi.ui.components.*
import com.zhaizonghe.suibi.ui.theme.*
import com.zhaizonghe.suibi.util.relativeTime
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DeleteThreshold = 0.48f

@Composable
internal fun HomeScreen(
    state: UiState, list: LazyListState, search: (String) -> Unit, open: (NoteEntity) -> Unit,
    pin: (Long) -> Unit, delete: (Long) -> Unit, image: (String) -> File,
    bottomPadding: Dp, pending: PendingDelete?, onPendingChange: (PendingDelete?) -> Unit,
) {
    val compact = LocalStyle.current == Style.MINIMAL
    val notes = remember(state.notes, state.query) {
        val query = state.query.trim()
        if (query.isEmpty()) state.notes else state.notes.filter {
            it.title.contains(query, ignoreCase = true) || it.body.contains(query, ignoreCase = true)
        }
    }
    var previousQuery by remember { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (previousQuery != state.query) list.scrollToItem(0)
        previousQuery = state.query
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            value = state.query, onValueChange = search, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(32.dp),
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            placeholder = { Text(stringResource(R.string.search)) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = { search("") }) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.clear_search))
                }
            }
        )
        when {
            state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            notes.isEmpty() -> EmptyNotes(state.query.isNotBlank())
            else -> LazyColumn(
                state = list, modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = if (compact) 0.dp else 16.dp,
                    end = if (compact) 0.dp else 16.dp, top = 10.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 14.dp)
            ) {
                items(notes, key = { it.id }) { note ->
                    SwipeNote(
                        note, now, image, pending?.takeIf { it.id == note.id }, onPendingChange,
                        open = { open(note) },
                        pin = { onPendingChange(null); pin(note.id) },
                        delete = { onPendingChange(null); delete(note.id) }
                    )
                    if (compact) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyNotes(searching: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).padding(bottom = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(if (searching) Icons.Outlined.Search else Icons.Outlined.AutoStories, null,
                Modifier.padding(24.dp).size(48.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(if (searching) R.string.no_matches else R.string.empty_title),
            style = LocalStyle.current.heading, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(if (searching) R.string.try_search else R.string.empty_body),
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// 惯性滑动可能在位移不足时也触发 Material 的 onDismiss，因此还要核对松手时的位置。
private fun Modifier.observeSwipe(target: PendingDelete, dismiss: SwipeToDismissBoxState) =
    onGloballyPositioned { target.bounds = it.boundsInRoot() }.pointerInput(target) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            target.reachedThreshold = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            target.reachedThreshold = dismiss.requireOffset() <= -size.width * DeleteThreshold
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeNote(
    note: NoteEntity, now: Long, image: (String) -> File,
    pending: PendingDelete?, onPendingChange: (PendingDelete?) -> Unit,
    open: () -> Unit, pin: () -> Unit, delete: () -> Unit
) {
    val style = LocalStyle.current
    val compact = style == Style.MINIMAL
    val armed = pending != null
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // 解锁、取消和超时都使用新的滑动状态，避免残留位移或恢复上一次删除。
    val dismiss = remember(pending) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { distance -> distance * DeleteThreshold }
    }
    val shake = remember(pending) { Animatable(0f) }
    LaunchedEffect(pending) {
        if (armed) shake.animateTo(0f, keyframes {
            durationMillis = 400
            0f at 0
            -4f at 55
            4f at 125
            -3f at 195
            2f at 265
            -1f at 335
            0f at 400
        })
    }
    val colors = MaterialTheme.colorScheme
    val pinLabel = stringResource(if (note.pinned) R.string.unpin else R.string.pin)
    val deleteLabel = stringResource(R.string.delete)
    val pendingLabel = stringResource(R.string.delete_pending)
    var menu by remember { mutableStateOf(false) }
    SwipeToDismissBox(
        state = dismiss,
        modifier = if (pending == null) Modifier else Modifier.observeSwipe(pending, dismiss),
        gesturesEnabled = armed,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = armed,
        onDismiss = { direction ->
            if (direction == SwipeToDismissBoxValue.EndToStart && pending?.reachedThreshold == true) {
                pending.reachedThreshold = false
                delete()
            } else {
                scope.launch { dismiss.reset() }
            }
        },
        backgroundContent = {
            if (dismiss.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(Modifier.fillMaxSize().background(colors.errorContainer, style.corner)
                    .padding(end = 20.dp), Alignment.CenterEnd) {
                    Icon(Icons.Outlined.Delete, deleteLabel, tint = colors.onErrorContainer)
                }
            }
        }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = shake.value.dp.toPx() },
            border = if (armed) BorderStroke(2.dp, colors.error) else null,
            shape = style.corner, shadowElevation = if (style == Style.CARD) 3.dp else 0.dp,
            color = if (compact) colors.surface else colors.surfaceContainerLow
        ) {
            Column(
                Modifier.combinedClickable(
                    onClickLabel = if (armed) stringResource(R.string.cancel_swipe_delete) else null,
                    onClick = { if (armed) onPendingChange(null) else open() },
                    onLongClickLabel = stringResource(R.string.unlock_swipe_delete),
                    hapticFeedbackEnabled = false,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPendingChange(PendingDelete(note.id))
                    }
                ).semantics {
                    if (armed) stateDescription = pendingLabel
                    customActions = listOf(
                        CustomAccessibilityAction(pinLabel) { pin(); true },
                        CustomAccessibilityAction(deleteLabel) { delete(); true }
                    )
                }.padding(start = 16.dp, end = 6.dp, top = if (compact) 0.dp else 6.dp,
                    bottom = if (compact) 10.dp else 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.pinned) {
                        Icon(Icons.Outlined.PushPin, stringResource(R.string.pinned),
                            Modifier.size(19.dp), tint = colors.primary)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(relativeTime(note.updatedAt, now),
                        style = MaterialTheme.typography.labelMedium, color = colors.primary,
                        modifier = Modifier.weight(1f))
                    if (armed) {
                        Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), colors.error)
                        Text(stringResource(R.string.swipe_delete), Modifier.padding(start = 4.dp),
                            color = colors.error, style = MaterialTheme.typography.labelLarge)
                    }
                    Box {
                        IconButton(onClick = { onPendingChange(null); menu = true }) {
                            Icon(Icons.Outlined.MoreVert, stringResource(R.string.more))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(pinLabel) }, onClick = { menu = false; pin() })
                            DropdownMenuItem(text = { Text(deleteLabel, color = colors.error) },
                                onClick = { menu = false; delete() })
                        }
                    }
                }
                Row(Modifier.padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val body = note.body.trim()
                        val summary = if (note.title.isBlank()) body.substringAfter('\n', "").trimStart() else body
                        Text(note.title.ifBlank { body.substringBefore('\n') }.ifBlank { stringResource(R.string.photo_title) },
                            style = if (compact) MaterialTheme.typography.titleMedium else style.heading,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (summary.isNotEmpty()) {
                            Text(summary, Modifier.padding(top = 4.dp), maxLines = if (compact) 1 else 3,
                                overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    note.imageNames.firstOrNull()?.let {
                        Spacer(Modifier.width(12.dp))
                        Photo(image(it), stringResource(R.string.thumbnail), Modifier.size(if (compact) 60.dp else 84.dp))
                    }
                }
                val place = note.place()
                val weather = note.weather()
                if (place != null || weather.isNotEmpty()) {
                    Row(Modifier.padding(top = 10.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (place != null) {
                            Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), colors.onSurfaceVariant)
                            Text(place, Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (weather.isNotEmpty()) {
                            Icon(note.weatherIcon(), null, Modifier.size(16.dp), colors.onSurfaceVariant)
                            Text(weather, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
