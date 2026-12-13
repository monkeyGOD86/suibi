package com.zhaizonghe.suibi.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.NoteEntity
import com.zhaizonghe.suibi.data.Style
import com.zhaizonghe.suibi.ui.UiState
import com.zhaizonghe.suibi.ui.components.*
import com.zhaizonghe.suibi.ui.theme.*
import com.zhaizonghe.suibi.util.relativeTime
import java.io.File
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    state: UiState, list: LazyListState, search: (String) -> Unit, open: (NoteEntity) -> Unit,
    pin: (Long) -> Unit, delete: (Long) -> Unit, image: (String) -> File,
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
                    end = if (compact) 0.dp else 16.dp, top = 10.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 14.dp)
            ) {
                items(notes, key = { it.id }) { note ->
                    SwipeNote(note, now, image, { open(note) }, { pin(note.id) }, { delete(note.id) })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeNote(
    note: NoteEntity, now: Long, image: (String) -> File, open: () -> Unit, pin: () -> Unit, delete: () -> Unit
) {
    val style = LocalStyle.current
    val compact = style == Style.MINIMAL
    val dismiss = rememberSwipeToDismissBoxState()
    val latestDelete by rememberUpdatedState(delete)
    LaunchedEffect(dismiss) {
        snapshotFlow { dismiss.currentValue }.collect { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                latestDelete()
                dismiss.reset()
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val pinLabel = stringResource(if (note.pinned) R.string.unpin else R.string.pin)
    val deleteLabel = stringResource(R.string.delete)
    var menu by remember { mutableStateOf(false) }
    SwipeToDismissBox(
        state = dismiss, enableDismissFromStartToEnd = false,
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
            modifier = Modifier.fillMaxWidth().semantics {
                customActions = listOf(
                    CustomAccessibilityAction(pinLabel) { pin(); true },
                    CustomAccessibilityAction(deleteLabel) { delete(); true }
                )
            },
            shape = style.corner, shadowElevation = if (style == Style.CARD) 3.dp else 0.dp,
            color = if (compact) colors.surface else colors.surfaceContainerLow
        ) {
            Column(Modifier.clickable(onClick = open).padding(start = 16.dp, end = 6.dp,
                top = if (compact) 0.dp else 6.dp, bottom = if (compact) 10.dp else 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.pinned) {
                        Icon(Icons.Outlined.PushPin, stringResource(R.string.pinned),
                            Modifier.size(19.dp), tint = colors.primary)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(relativeTime(note.updatedAt, now),
                        style = MaterialTheme.typography.labelMedium, color = colors.primary,
                        modifier = Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menu = true }) {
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
