package com.duewise.app.ui.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duewise.app.ui.components.PrimaryButton
import com.duewise.app.ui.components.SecondaryButton
import com.duewise.app.ui.theme.DuewiseTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ViewerBackground = Color(0xFF100E0C)
private val ViewerMuted = Color(0xFFC7BCB0)

@Composable
fun FileViewer(
    target: FileViewerTarget,
    onClose: () -> Unit,
    onOpenExternal: (() -> Unit)? = null,
) {
    val viewModel = hiltViewModel<FileViewerViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var externalBusy by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel, target) { viewModel.open(target) }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }

    fun closeViewer() {
        viewModel.close()
        onClose()
    }
    BackHandler(onBack = ::closeViewer)

    val canOpenExternal = onOpenExternal != null || (state.download != null && !state.externalUnavailable)
    fun openExternal() {
        if (externalBusy || !canOpenExternal) return
        if (onOpenExternal != null) {
            onOpenExternal()
            return
        }
        externalBusy = true
        scope.launch {
            try {
                val handoff = viewModel.prepareExternalFile() ?: return@launch
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", handoff.file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, handoff.mimeType)
                        clipData = ClipData.newUri(context.contentResolver, handoff.title, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                    viewModel.clearExternalError()
                } catch (_: ActivityNotFoundException) {
                    viewModel.reportExternalError("No installed app can open this file type.", unavailable = true)
                } catch (_: IllegalArgumentException) {
                    viewModel.reportExternalError("Duewise could not provide this file to another app. Please try again.")
                } catch (_: SecurityException) {
                    viewModel.reportExternalError("Android did not allow this private file to be opened by another app.")
                }
            } finally {
                externalBusy = false
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        color = ViewerBackground,
        contentColor = Color.White,
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            ViewerHeader(
                title = fileViewerTitle(target.path),
                onClose = ::closeViewer,
                onOpenExternal = ::openExternal,
                externalEnabled = canOpenExternal && !externalBusy,
                externalBusy = externalBusy,
            )
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    state.loading -> ViewerLoading(state.loadingMessage)
                    state.failure != null -> ViewerFailure(
                        failure = state.failure!!,
                        canOpenExternal = canOpenExternal,
                        externalBusy = externalBusy,
                        onRetry = viewModel::retry,
                        onOpenExternal = ::openExternal,
                    )
                    state.content is ImageViewerContent -> {
                        val image = state.content as ImageViewerContent
                        ZoomableBitmap(
                            bitmap = image.bitmap,
                            contentDescription = fileViewerTitle(target.path),
                            resetKey = image.bitmap,
                        )
                    }
                    state.content is PdfViewerContent -> PdfPageViewer(
                        pdf = state.content as PdfViewerContent,
                        title = fileViewerTitle(target.path),
                        viewModel = viewModel,
                    )
                    state.content is UnsupportedViewerContent -> UnsupportedContent(
                        canOpenExternal = canOpenExternal,
                        externalBusy = externalBusy,
                        onOpenExternal = ::openExternal,
                    )
                    else -> ViewerLoading("Preparing secure file preview…")
                }
            }
            when (val content = state.content) {
                is ImageViewerContent -> GestureInstructions()
                is PdfViewerContent -> {
                    PdfPageControls(content, viewModel)
                    GestureInstructions()
                }
                else -> Unit
            }
            state.externalError?.let { message ->
                Text(
                    message,
                    modifier = Modifier.fillMaxWidth().background(DuewiseTheme.colors.dangerSoft).padding(12.dp),
                    color = DuewiseTheme.colors.danger,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ViewerHeader(
    title: String,
    onClose: () -> Unit,
    onOpenExternal: () -> Unit,
    externalEnabled: Boolean,
    externalBusy: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF1D1813)).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Close file viewer", tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text("FILE PREVIEW", color = DuewiseTheme.colors.brand, style = MaterialTheme.typography.labelSmall)
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (externalBusy) {
            CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), color = DuewiseTheme.colors.brand, strokeWidth = 2.dp)
        } else {
            IconButton(onClick = onOpenExternal, enabled = externalEnabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open in another app", tint = if (externalEnabled) DuewiseTheme.colors.brand else ViewerMuted)
            }
        }
    }
}

@Composable
private fun ViewerLoading(message: String) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DuewiseTheme.colors.brand)
        Spacer(Modifier.height(18.dp))
        Text(message, color = ViewerMuted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ViewerFailure(
    failure: FileViewerFailure,
    canOpenExternal: Boolean,
    externalBusy: Boolean,
    onRetry: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    ViewerMessagePanel(
        title = "Couldn't open this file",
        message = failure.message,
        warning = true,
    ) {
        PrimaryButton("Try again", onClick = onRetry, modifier = Modifier.fillMaxWidth())
        if (failure.download != null || canOpenExternal) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                if (externalBusy) "Preparing file…" else "Open in another app",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                enabled = canOpenExternal && !externalBusy,
                onClick = onOpenExternal,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!canOpenExternal && failure.download == null) {
            Spacer(Modifier.height(8.dp))
            Text(
                "No external handler was provided and no complete download is available.",
                color = ViewerMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun UnsupportedContent(canOpenExternal: Boolean, externalBusy: Boolean, onOpenExternal: () -> Unit) {
    ViewerMessagePanel(
        title = "Preview unavailable",
        message = "This file is not a supported image or PDF. Its bytes were checked; no preview has been substituted.",
        warning = false,
    ) {
        SecondaryButton(
            if (externalBusy) "Preparing file…" else "Open in another app",
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            enabled = canOpenExternal && !externalBusy,
            onClick = onOpenExternal,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!canOpenExternal) {
            Spacer(Modifier.height(8.dp))
            Text(
                "No external handler is available for this file.",
                color = ViewerMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ViewerMessagePanel(
    title: String,
    message: String,
    warning: Boolean,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                if (warning) Icons.Rounded.WarningAmber else Icons.Rounded.Description,
                contentDescription = null,
                tint = DuewiseTheme.colors.brand,
                modifier = Modifier.size(52.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(message, color = ViewerMuted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            content()
        }
    }
}

@Composable
private fun PdfPageViewer(pdf: PdfViewerContent, title: String, viewModel: FileViewerViewModel) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(pdf.document, pdf.pageIndex, viewport) {
        if (viewport.width > 0 && viewport.height > 0) viewModel.renderPdfPage(viewport.width, viewport.height)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
        val currentPage = pdf.page?.takeIf { it.index == pdf.pageIndex }
        if (currentPage != null) {
            ZoomableBitmap(
                bitmap = currentPage.bitmap,
                contentDescription = "$title, page ${pdf.pageIndex + 1} of ${pdf.pageCount}",
                resetKey = currentPage.bitmap,
            )
        } else if (pdf.pageError != null && !pdf.renderingPage) {
            ViewerMessagePanel("Couldn't render this page", pdf.pageError, warning = true) {
                SecondaryButton("Render page again", onClick = { viewModel.renderPdfPage(viewport.width, viewport.height) })
            }
        } else {
            ViewerLoading("Rendering page ${pdf.pageIndex + 1} of ${pdf.pageCount}…")
        }
        if (currentPage != null && pdf.renderingPage) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xE6211B15)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(15.dp), color = DuewiseTheme.colors.brand, strokeWidth = 2.dp)
                Text("Rendering page ${pdf.pageIndex + 1} / ${pdf.pageCount}", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (currentPage != null && pdf.pageError != null && !pdf.renderingPage) {
            Column(
                Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 480.dp).clip(RoundedCornerShape(18.dp)).background(DuewiseTheme.colors.dangerSoft).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(pdf.pageError, color = DuewiseTheme.colors.danger, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                SecondaryButton("Render page again", onClick = { viewModel.renderPdfPage(viewport.width, viewport.height) })
            }
        }
    }
}

@Composable
private fun PdfPageControls(pdf: PdfViewerContent, viewModel: FileViewerViewModel) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF1D1813)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecondaryButton(
            "Previous",
            icon = Icons.Rounded.ChevronLeft,
            enabled = pdf.pageIndex > 0 && !pdf.renderingPage,
            onClick = { viewModel.selectPage(pdf.pageIndex - 1) },
            modifier = Modifier.weight(1f),
        )
        Text(
            "Page ${pdf.pageIndex + 1} / ${pdf.pageCount}",
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        SecondaryButton(
            "Next",
            icon = Icons.Rounded.ChevronRight,
            enabled = pdf.pageIndex + 1 < pdf.pageCount && !pdf.renderingPage,
            onClick = { viewModel.selectPage(pdf.pageIndex + 1) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun GestureInstructions() {
    Text(
        "Pinch to zoom • Double-tap for fit or 200% • Drag to pan",
        modifier = Modifier.fillMaxWidth().background(Color(0xFF1D1813)).padding(horizontal = 12.dp, vertical = 9.dp),
        color = ViewerMuted,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ZoomableBitmap(
    bitmap: android.graphics.Bitmap,
    contentDescription: String,
    resetKey: Any,
) {
    var viewport by remember { mutableStateOf(ViewerSize(0f, 0f)) }
    var transform by remember(resetKey) { mutableStateOf(ViewerTransform()) }
    val content = remember(bitmap) { ViewerSize(bitmap.width.toFloat(), bitmap.height.toFloat()) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val fit = ViewerTransforms.fittedScale(viewport, content)
    val density = LocalDensity.current

    LaunchedEffect(viewport, content) {
        transform = ViewerTransforms.constrain(transform, viewport, content)
    }
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewport = ViewerSize(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(resetKey, viewport) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val zoomed = ViewerTransforms.zoom(transform, viewport, content, zoom, centroid.x, centroid.y)
                    transform = ViewerTransforms.pan(zoomed, viewport, content, pan.x, pan.y)
                }
            }
            .pointerInput(resetKey, viewport) {
                detectTapGestures(
                    onDoubleTap = { tap: Offset ->
                        transform = ViewerTransforms.doubleTap(transform, viewport, content, tap.x, tap.y)
                    },
                )
            },
    ) {
        if (fit > 0f) {
            val width = content.width * fit * transform.scale
            val height = content.height * fit * transform.scale
            androidx.compose.foundation.Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(transform.offsetX.roundToInt(), transform.offsetY.roundToInt()) }
                    .size(with(density) { width.toDp() }, with(density) { height.toDp() }),
                contentScale = ContentScale.FillBounds,
            )
        }
        Text(
            "${ViewerTransforms.percent(transform)}%",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xD9211B15))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            color = DuewiseTheme.colors.brand,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}
