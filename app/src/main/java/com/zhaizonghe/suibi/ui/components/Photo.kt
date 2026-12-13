package com.zhaizonghe.suibi.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.Style
import com.zhaizonghe.suibi.ui.theme.LocalStyle
import java.io.File

@Composable
fun Photo(file: File, description: String, modifier: Modifier = Modifier) {
    val frame = when (LocalStyle.current) {
        Style.PAPER -> Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(5.dp)
        Style.CARD -> Modifier.clip(RoundedCornerShape(14.dp))
        Style.MINIMAL -> Modifier.clip(RoundedCornerShape(4.dp))
    }
    AsyncImage(
        model = file, contentDescription = description, contentScale = ContentScale.Crop,
        modifier = modifier.then(frame).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    )
}

@Composable
fun FullPhoto(file: File, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val width = with(LocalDensity.current) { maxWidth.toPx() }
            val height = with(LocalDensity.current) { maxHeight.toPx() }
            val gesture = rememberTransformableState { zoom, pan, _ ->
                scale = (scale * zoom).coerceIn(1f, 6f)
                val x = width * (scale - 1) / 2
                val y = height * (scale - 1) / 2
                offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
            }
            AsyncImage(
                model = file, contentDescription = stringResource(R.string.preview),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(gesture).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
            )
            FilledIconButton(onClick = close, modifier = Modifier.align(Alignment.TopEnd)
                .safeDrawingPadding().padding(12.dp).size(48.dp)) {
                Icon(Icons.Outlined.Close, stringResource(R.string.close_preview))
            }
        }
    }
}
