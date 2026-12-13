package com.zhaizonghe.suibi.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.Style
import com.zhaizonghe.suibi.ui.EditorController
import com.zhaizonghe.suibi.ui.EditorState
import com.zhaizonghe.suibi.ui.components.*
import com.zhaizonghe.suibi.ui.theme.*
import com.zhaizonghe.suibi.util.formatDate
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: EditorState, editor: EditorController, image: (String) -> File,
    notify: (Int) -> Unit, host: SnackbarHostState
) {
    val note = state.note
    val context = LocalContext.current
    val style = LocalStyle.current
    val compact = style == Style.MINIMAL
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    var photoCount by remember { mutableIntStateOf(note.imageNames.size) }
    LaunchedEffect(note.imageNames.size) {
        if (note.imageNames.size > photoCount) {
            withFrameNanos { }
            scroll.animateScrollTo(scroll.maxValue)
        }
        photoCount = note.imageNames.size
    }
    BackHandler { editor.exit() }
    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(when {
                        note.id == 0L -> R.string.editor_new
                        state.dirty -> R.string.pending
                        else -> R.string.saved
                    }), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = editor::exit) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { share(context, note, notify) }, enabled = !note.isBlankNote()) {
                        Icon(Icons.Outlined.Share, stringResource(R.string.share))
                    }
                    TextButton(onClick = editor::exit, enabled = !state.closing && !state.copying) {
                        Text(stringResource(R.string.save))
                    }
                }
            )
        },
        bottomBar = { EditorTools(state, editor, notify) }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            val minHeight = (maxHeight - 24.dp).coerceAtLeast(280.dp)
            Column(Modifier.fillMaxSize().verticalScroll(scroll)
                .padding(horizontal = if (compact) 0.dp else 12.dp, vertical = 8.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
                    shape = style.corner,
                    color = if (compact) colors.surface else colors.surfaceContainerLow,
                    shadowElevation = if (style == Style.CARD) 3.dp else 0.dp
                ) {
                    Column(Modifier.padding(if (style == Style.PAPER) 22.dp else 16.dp)) {
                        Text(stringResource(R.string.created, formatDate(note.createdAt)),
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        if (note.id != 0L) {
                            Text(stringResource(R.string.updated, formatDate(note.updatedAt)),
                                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                        Metadata(state, editor::clearPlace)
                        WritingField(note.title, editor::title, R.string.title_hint, style.heading,
                            enabled = !state.closing, title = true)
                        HorizontalDivider(color = colors.outlineVariant)
                        val hasPhotos = note.imageNames.isNotEmpty()
                        WritingField(note.body, editor::body, R.string.body_hint,
                            MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 30.sp),
                            enabled = !state.closing, minLines = if (hasPhotos) 1 else 8,
                            modifier = if (hasPhotos) Modifier else
                                Modifier.heightIn(min = (minHeight - 170.dp).coerceAtLeast(0.dp)))
                        if (state.copying) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Gallery(note.imageNames, image, editor::remove)
                    }
                }
            }
        }
    }
    if (state.confirmDelete) {
        AlertDialog(
            onDismissRequest = { editor.resolveEmpty(false) },
            title = { Text(stringResource(R.string.empty_delete)) },
            confirmButton = {
                TextButton(onClick = { editor.resolveEmpty(true) }) {
                    Text(stringResource(R.string.delete), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { editor.resolveEmpty(false) }) { Text(stringResource(R.string.recover)) }
            }
        )
    }
}

@Composable
private fun Metadata(state: EditorState, clear: () -> Unit) {
    val note = state.note
    val colors = MaterialTheme.colorScheme
    if (state.fetching || state.locating) {
        Text(stringResource(if (state.locating) R.string.locating else R.string.fetching),
            modifier = Modifier.padding(top = 8.dp), color = colors.primary, style = MaterialTheme.typography.bodySmall)
    }
    note.place()?.let { place ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Place, null, Modifier.size(18.dp), colors.primary)
            Text(place, Modifier.weight(1f).padding(horizontal = 6.dp), color = colors.primary,
                style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = clear) {
                Icon(Icons.Outlined.Close, stringResource(R.string.clear_place))
            }
        }
    }
    val weather = note.weather(full = true)
    if (weather.isNotBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(note.weatherIcon(), null, Modifier.size(18.dp), colors.primary)
            Text(weather, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun WritingField(
    value: String, change: (String) -> Unit, hint: Int, style: TextStyle, enabled: Boolean,
    title: Boolean = false, minLines: Int = 1, modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(hint)
    BasicTextField(
        value = value, onValueChange = change, enabled = enabled, singleLine = title,
        minLines = minLines, textStyle = style.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = label },
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                if (value.isEmpty()) Text(label, style = style, color = colors.onSurfaceVariant)
                input()
            }
        }
    )
}

@Composable
private fun Gallery(names: List<String>, image: (String) -> File, remove: (String) -> Unit) {
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        names.forEachIndexed { index, name ->
            key(name) {
                Box(Modifier.fillMaxWidth()) {
                    EditorPhoto(image(name), stringResource(R.string.photo, index + 1)) { preview = name }
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(40.dp).clip(CircleShape)
                            .clickable(role = Role.Button) { remove(name) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Close, stringResource(R.string.remove_photo),
                            Modifier.size(32.dp).background(Color.Black.copy(alpha = 0.58f), CircleShape)
                                .padding(6.dp),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
    preview?.let { FullPhoto(image(it)) { preview = null } }
}
