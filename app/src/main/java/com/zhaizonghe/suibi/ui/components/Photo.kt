package com.zhaizonghe.suibi.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.Style
import com.zhaizonghe.suibi.ui.theme.LocalStyle
import java.io.File

private val paperBorder = 5.dp

private fun Modifier.photoFrame(style: Style) = when (style) {
    Style.PAPER -> clip(RoundedCornerShape(8.dp)).background(Color.White).padding(paperBorder)
    Style.CARD -> clip(RoundedCornerShape(14.dp))
    Style.MINIMAL -> clip(RoundedCornerShape(4.dp))
}

@Composable
fun Photo(file: File, description: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = file, contentDescription = description, contentScale = ContentScale.Crop,
        modifier = modifier.photoFrame(LocalStyle.current).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    )
}

@Composable
internal fun EditorPhoto(file: File, description: String, open: () -> Unit) {
    val style = LocalStyle.current
    val context = LocalContext.current
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val border = if (style == Style.PAPER) paperBorder else 0.dp
    val portraitLimit = with(LocalDensity.current) {
        (windowHeight.toDp() * 0.7f - border * 2).coerceAtLeast(48.dp)
    }
    var ratio by rememberSaveable(file.name) { mutableFloatStateOf(0f) }
    var failed by remember(file) { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().photoFrame(style).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        // 解码尺寸独立于占位高度，避免竖图按较小的占位框采样后再放大。
        val widthPx = constraints.maxWidth.coerceAtLeast(1)
        val heightPx = with(LocalDensity.current) { portraitLimit.roundToPx() }.coerceAtLeast(widthPx)
        val request = remember(context, file, widthPx, heightPx) {
            ImageRequest.Builder(context).data(file).size(widthPx, heightPx).build()
        }
        val target = when {
            ratio <= 0f -> minOf(maxWidth * 0.75f, portraitLimit)
            ratio < 1f -> minOf(maxWidth / ratio, portraitLimit)
            else -> maxWidth / ratio
        }
        val height by animateDpAsState(target, tween(180), label = "图片高度")
        AsyncImage(
            model = request, contentDescription = description, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(height.coerceAtLeast(48.dp)).clickable(onClick = open),
            onSuccess = { state ->
                // 使用 Coil 已按拍摄方向校正的尺寸，避免竖拍照片宽高颠倒。
                val result = state.result.image
                if (result.width > 0 && result.height > 0) ratio = result.width.toFloat() / result.height
                failed = false
            },
            onError = { failed = true }
        )
        if (failed) {
            Text(stringResource(R.string.photo_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        } else if (ratio == 0f) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
        }
    }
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
