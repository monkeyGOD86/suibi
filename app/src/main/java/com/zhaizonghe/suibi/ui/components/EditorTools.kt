package com.zhaizonghe.suibi.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.NoteEntity
import com.zhaizonghe.suibi.ui.EditorController
import com.zhaizonghe.suibi.ui.EditorState
import com.zhaizonghe.suibi.util.formatDate
import kotlinx.coroutines.launch

fun share(context: Context, note: NoteEntity, notify: (Int) -> Unit) {
    val text = listOfNotNull(
        note.title, note.body, context.getString(R.string.created, formatDate(note.createdAt)),
        context.getString(R.string.updated, formatDate(note.updatedAt)), note.place(), note.weather(full = true)
    ).filter(String::isNotBlank).joinToString("\n\n")
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_title))) }
        .onFailure { notify(R.string.share_error) }
}

@Composable
fun EditorTools(state: EditorState, editor: EditorController, notify: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var explain by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris -> editor.attach(uris) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { success ->
        val uri = cameraUri
        cameraUri = null
        if (success && uri != null) editor.attach(listOf(uri), camera = true)
    }
    val permission = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        if (editor.authorized()) editor.locate() else notify(R.string.denied)
    }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text(stringResource(R.string.location_reason)) },
            text = { Text(stringResource(R.string.location_detail)) },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION))
                }) { Text(stringResource(R.string.continue_action)) }
            },
            dismissButton = {
                TextButton(onClick = { explain = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    val ready = !state.closing && !state.copying
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            Tool(Icons.Outlined.PhotoLibrary, R.string.add_photo, ready) {
                runCatching { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    .onFailure { notify(R.string.picker_error) }
            }
            Tool(Icons.Outlined.PhotoCamera, R.string.camera, ready) {
                scope.launch {
                    val uri = editor.cameraUri() ?: return@launch
                    cameraUri = uri
                    runCatching { camera.launch(uri) }.onFailure {
                        cameraUri = null
                        notify(R.string.camera_error)
                    }
                }
            }
            Tool(Icons.Outlined.MyLocation, R.string.location, !state.locating && !state.closing) {
                if (editor.authorized()) editor.locate() else explain = true
            }
            Tool(Icons.Outlined.WbSunny, R.string.weather, !state.fetching && !state.locating && !state.closing,
                editor::weather)
        }
    }
}

@Composable
private fun RowScope.Tool(icon: ImageVector, label: Int, enabled: Boolean, action: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
    Column(
        Modifier.weight(1f).heightIn(min = 64.dp).clickable(enabled = enabled, onClick = action)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = tint)
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = tint)
    }
}
