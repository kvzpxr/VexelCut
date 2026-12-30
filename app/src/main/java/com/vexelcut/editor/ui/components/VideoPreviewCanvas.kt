package com.vexelcut.editor.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.vexelcut.editor.media.ColorFilterEngine
import com.vexelcut.editor.media.IconRemoverEngine
import com.vexelcut.editor.media.MediaUtils
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.HighlightInputMode
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaOverlay
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.NormalizedPoint
import com.vexelcut.editor.model.ProjectMode
import com.vexelcut.editor.model.RemovalStroke
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.WatermarkMaskType
import com.vexelcut.editor.ui.theme.VexelColors
import com.vexelcut.editor.viewmodel.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Size of a picture of shape [aspect] that fits inside, or else covers, a box. */
private fun pictureSize(boxW: Float, boxH: Float, aspect: Float, fit: Boolean): Pair<Float, Float> {
    val wider = aspect > boxW / boxH.coerceAtLeast(1f)
    return if (wider == fit) boxW to boxW / aspect else boxH * aspect to boxH
}

/**
 * The picture at the line. Video, transitions, effects, overlays and captions are
 * layered here in the same order, and mostly by the same drawing code, as in the
 * exported file.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPreviewCanvas(
    viewModel: EditorViewModel,
    playhead: State<Long>,
    trimPreview: TrimPreview?,
    isRemoveToolActive: Boolean,
    onAddMediaClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val projectState = viewModel.project.collectAsState()
    val project = projectState.value
    val isPlaying by viewModel.isPlaying.collectAsState()
    val selectedTextId by viewModel.selectedTextId.collectAsState()
    val selectedStickerId by viewModel.selectedStickerId.collectAsState()
    val selectedOverlayId by viewModel.selectedOverlayId.collectAsState()
    val selectedWatermarkId by viewModel.selectedWatermarkId.collectAsState()
    val pendingStrokes by viewModel.pendingRemovalStrokes.collectAsState()
    val inputMode by viewModel.highlightInputMode.collectAsState()
    val brushRadius by viewModel.removalBrushRadius.collectAsState()
    val selectedRemovalId by viewModel.selectedRemovalId.collectAsState()

    val isImageMode = project.mode == ProjectMode.IMAGE_EDIT
    val playing = isPlaying && !isImageMode
    val fit = project.canvasBackground.mode == CanvasBackgroundMode.FIT_BG
    val spans = remember(project.clips) { TimelineMath.layout(project.clips) }
    val totalMs = spans.lastOrNull()?.endMs ?: 0L

    val shownIndex by remember(project.clips, trimPreview?.clipId) {
        derivedStateOf {
            if (trimPreview != null) project.clips.indexOfFirst { it.id == trimPreview.clipId }
            else TimelineMath.spanAt(spans, playhead.value)?.index ?: -1
        }
    }
    val clip = project.clips.getOrNull(shownIndex)
    val videoClip = clip?.takeIf { it.type == MediaType.VIDEO }

    // ------------------------------------------------------------- players

    val mainPlayer = remember { buildPreviewPlayer(context) }
    val controller = remember { PreviewController(mainPlayer) }
    val music = remember { buildPreviewPlayer(context) }
    val videoShapes = remember { mutableStateMapOf<String, Float>() }
    var renderedUri by remember { mutableStateOf<String?>(null) }
    var frameStamp by remember { mutableIntStateOf(0) }
    var buffering by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var textureView by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) errorText = null
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val uri = controller.loadedUri ?: return
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoShapes[uri] = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onRenderedFirstFrame() {
                renderedUri = controller.loadedUri
                errorText = null
                frameStamp++
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                errorText = "This video can't be played (${error.errorCodeName})."
            }
        }
        mainPlayer.addListener(listener)
        onDispose {
            mainPlayer.removeListener(listener)
            mainPlayer.release()
            music.release()
        }
    }

    val audioUri = project.backgroundAudio.uriString
    LaunchedEffect(audioUri) {
        if (audioUri.isNullOrBlank()) {
            music.stop()
            music.clearMediaItems()
        } else {
            music.setMediaItem(MediaItem.fromUri(Uri.parse(audioUri)))
            music.prepare()
        }
    }
    LaunchedEffect(project.backgroundAudio.volume) {
        music.volume = project.backgroundAudio.volume.coerceIn(0f, 1f)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.setPlaying(false)
                viewModel.saveNow()
            }
            // Coming back gives the video a new surface, which needs the frame drawn again.
            if (event == Lifecycle.Event.ON_RESUME) mainPlayer.seekTo(mainPlayer.currentPosition)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // While playing, the player drives the line. While paused, the line drives the player.
    val latestTrim by rememberUpdatedState(trimPreview)
    LaunchedEffect(playing) {
        if (playing) {
            runPlayback(
                controller = controller,
                music = music,
                project = { viewModel.project.value },
                linePosition = { viewModel.playheadMs.value },
                onPosition = viewModel::onPlaybackPosition,
                onEnded = viewModel::onPlaybackEnded
            )
        } else {
            controller.pause()
            music.playWhenReady = false
            snapshotFlow {
                val current = projectState.value
                val trim = latestTrim
                if (trim != null) {
                    current.clips.firstOrNull { it.id == trim.clipId }?.let { ShownFrame(it, trim.sourceMs) }
                } else {
                    current.clipAtTimelinePosition(playhead.value)?.let { ShownFrame(it.clip, it.sourcePositionMs) }
                }
            }.conflate().collect { frame ->
                if (frame == null || frame.clip.type != MediaType.VIDEO) {
                    controller.pause()
                } else {
                    controller.showFrame(frame.clip, frame.sourceMs)
                    // Let this frame arrive before asking for the next, so fast dragging keeps updating.
                    withTimeoutOrNull(600L) {
                        while (mainPlayer.playbackState == Player.STATE_BUFFERING) delay(10L)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------ removed objects

    val removals = remember(project.iconRemovals, clip?.id) { project.activeRemovalsForClip(clip?.id) }

    var cleanedImage by remember { mutableStateOf<Pair<String, Bitmap>?>(null) }
    val imageKey = if (clip != null && clip.type == MediaType.IMAGE && removals.isNotEmpty()) {
        "${clip.uriString}|${clip.rotationDegrees}|${project.aspectRatio.name}|" +
            "${project.canvasBackground.mode}|${project.canvasBackground.preset}|${removals.hashCode()}"
    } else null
    LaunchedEffect(imageKey) {
        if (imageKey == null || clip == null) return@LaunchedEffect
        val cached = IconRemoverEngine.getCachedPreview(imageKey)
        if (cached != null) {
            cleanedImage = imageKey to cached
            return@LaunchedEffect
        }
        val background = project.canvasBackground
        val width = (project.aspectRatio.width * 0.85f).roundToInt().coerceAtLeast(540)
        val height = (project.aspectRatio.height * 0.85f).roundToInt().coerceAtLeast(540)
        val computed = withContext(Dispatchers.Default) {
            val raw = MediaUtils.extractFrameBitmap(context, clip, 0L) ?: return@withContext null
            val composed = MediaUtils.composeFrame(raw, width, height, clip.rotationDegrees, fit, background)
            raw.recycle()
            IconRemoverEngine.applyRemovalsInPlace(composed, removals)
            composed
        }
        if (computed != null) {
            IconRemoverEngine.putCachedPreview(imageKey, computed)
            cleanedImage = imageKey to computed
        }
    }
    // Keep showing the last cleaned picture of this photo while a new one is being worked out.
    val cleanedPicture = cleanedImage?.takeIf { imageKey != null && clip != null && it.first.startsWith("${clip.uriString}|") }?.second

    var videoPatch by remember { mutableStateOf<Bitmap?>(null) }
    val shownSourceMs by remember(project.clips, trimPreview, playing) {
        derivedStateOf {
            if (playing) -1L
            else trimPreview?.sourceMs ?: project.clipAtTimelinePosition(playhead.value)?.sourcePositionMs ?: -1L
        }
    }
    val patchSource = videoClip?.takeIf { removals.isNotEmpty() }
    LaunchedEffect(
        patchSource?.id, removals, playing, project.aspectRatio, project.canvasBackground,
        patchSource?.rotationDegrees, if (patchSource != null) shownSourceMs else 0L,
        if (patchSource != null && !playing) frameStamp else 0
    ) {
        val target = patchSource
        if (target == null) {
            videoPatch = null
            return@LaunchedEffect
        }
        val background = project.canvasBackground
        val ratio = project.aspectRatio.ratio

        suspend fun cleanedPatch(shortSide: Float): Bitmap? {
            val width = if (ratio <= 1f) shortSide.roundToInt() else (shortSide * ratio).roundToInt()
            val height = if (ratio <= 1f) (shortSide / ratio).roundToInt() else shortSide.roundToInt()
            val view = textureView
            val shape = videoShapes[target.uriString]
            val frame = if (view != null && view.isAvailable && shape != null && renderedUri == target.uriString) {
                val sideways = target.rotationDegrees % 180 != 0
                val (w, h) = pictureSize(
                    (if (sideways) height else width).toFloat(),
                    (if (sideways) width else height).toFloat(),
                    shape, fit
                )
                view.getBitmap(w.roundToInt().coerceAtLeast(2), h.roundToInt().coerceAtLeast(2))
            } else {
                MediaUtils.extractFrameBitmap(context, target, viewModel.project.value
                    .clipAtTimelinePosition(viewModel.playheadMs.value)?.sourcePositionMs ?: target.trimStartMs)
            } ?: return null
            return withContext(Dispatchers.Default) {
                val composed = MediaUtils.composeFrame(frame, width, height, target.rotationDegrees, fit, background)
                frame.recycle()
                val patch = IconRemoverEngine.buildOverlayPatchBitmap(composed, removals)
                composed.recycle()
                patch
            }
        }

        if (playing) {
            while (true) {
                videoPatch = cleanedPatch(480f)
                delay(55L)
            }
        } else {
            delay(40L)
            videoPatch = cleanedPatch(720f)
        }
    }

    // ------------------------------------------------- pictures and visibility

    val maskPictures = remember { mutableStateMapOf<String, Bitmap>() }
    val pictureUris = project.watermarkMasks
        .filter { it.type == WatermarkMaskType.CUSTOM_PIC }
        .mapNotNull { it.customImageUri }
    LaunchedEffect(pictureUris) {
        for (uri in pictureUris) {
            if (maskPictures.containsKey(uri)) continue
            val bitmap = withContext(Dispatchers.IO) { MediaUtils.decodeImageUpright(context, Uri.parse(uri), 2048) }
            if (bitmap != null) maskPictures[uri] = bitmap
        }
    }

    fun shownAt(start: Long, end: Long): Boolean =
        isImageMode || MediaUtils.isShownAt(playhead.value, start, end, totalMs)

    val visibleOverlays by remember(project.mediaOverlays, totalMs, isImageMode) {
        derivedStateOf { project.mediaOverlays.filter { shownAt(it.startTimeMs, it.endTimeMs) } }
    }
    val visibleStickers by remember(project.stickerOverlays, totalMs, isImageMode) {
        derivedStateOf { project.stickerOverlays.filter { shownAt(it.startTimeMs, it.endTimeMs) } }
    }
    val visibleTexts by remember(project.textOverlays, totalMs, isImageMode) {
        derivedStateOf { project.textOverlays.filter { shownAt(it.startTimeMs, it.endTimeMs) } }
    }
    val look = remember(project.clips, trimPreview != null, isImageMode) {
        derivedStateOf {
            val span = if (isImageMode || trimPreview != null) null else TimelineMath.spanAt(spans, playhead.value)
            if (span == null) TimelineMath.TransitionLook()
            else TimelineMath.transitionLook(project.clips, span, playhead.value)
        }
    }

    // The item being dragged and where it currently is, as fractions of the frame.
    var dragged by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    fun placed(id: String, x: Float, y: Float): Offset =
        dragged?.takeIf { it.first == id }?.second ?: Offset(x, y)

    val adjustments = clip?.adjustments
    val colorFilter = remember(adjustments) { adjustments?.let { ColorFilterEngine.toComposeColorFilter(it) } }
    val vignette = remember(adjustments) {
        adjustments?.let { ColorFilterEngine.resolveEffectiveAdjustments(it).vignette } ?: 0f
    }

    // -------------------------------------------------------------- layout

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val background = Brush.linearGradient(
            listOf(
                Color(project.canvasBackground.preset.startArgb),
                Color(project.canvasBackground.preset.endArgb)
            )
        )
        BoxWithConstraints(
            modifier = Modifier
                .aspectRatio(project.aspectRatio.ratio, matchHeightConstraintsFirst = project.aspectRatio.ratio < 1f)
                .clip(RoundedCornerShape(4.dp))
                .background(background)
                .clipToBounds()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { viewModel.clearSelection() },
            contentAlignment = Alignment.Center
        ) {
            val density = LocalDensity.current
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()

            if (clip == null) {
                Box(Modifier.fillMaxSize().clickable { onAddMediaClick() }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = "Add media",
                            tint = VexelColors.Accent,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Tap to add videos and photos",
                            color = VexelColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
                return@BoxWithConstraints
            }

            val rotation = clip.rotationDegrees
            val sideways = rotation % 180 != 0
            val boxW = if (sideways) heightPx else widthPx
            val boxH = if (sideways) widthPx else heightPx

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val now = look.value
                        scaleX = now.videoScale
                        scaleY = now.videoScale
                        translationX = now.videoShift * size.width
                    },
                contentAlignment = Alignment.Center
            ) {
                // The video surface stays in place while photos show, so it never has to be rebuilt.
                if (project.clips.any { it.type == MediaType.VIDEO }) {
                    val shape = videoClip?.let { videoShapes[it.uriString] }
                    val (contentW, contentH) = if (shape != null) pictureSize(boxW, boxH, shape, fit) else boxW to boxH
                    val contentModifier = with(density) { Modifier.requiredSize(contentW.toDp(), contentH.toDp()) }
                        .graphicsLayer { rotationZ = if (videoClip != null) rotation.toFloat() else 0f }
                    val layerPaint = remember(videoClip?.adjustments) {
                        videoClip?.adjustments?.takeUnless { it.isDefault }?.let {
                            Paint().apply {
                                this.colorFilter = ColorMatrixColorFilter(ColorFilterEngine.toAndroidColorMatrix(it))
                            }
                        }
                    }
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also {
                                it.isOpaque = false
                                textureView = it
                                mainPlayer.setVideoTextureView(it)
                            }
                        },
                        update = { view ->
                            view.alpha = if (videoClip != null && renderedUri == videoClip.uriString) 1f else 0f
                            view.setLayerPaint(layerPaint)
                        },
                        modifier = contentModifier
                    )
                    // A still from the file until the player has drawn its first frame.
                    if (videoClip != null && renderedUri != videoClip.uriString) {
                        StillFrame(videoClip, fit, colorFilter, contentModifier)
                    }
                }

                if (clip.type == MediaType.IMAGE) {
                    if (cleanedPicture != null) {
                        Image(
                            bitmap = cleanedPicture.asImageBitmap(),
                            contentDescription = clip.name,
                            contentScale = ContentScale.FillBounds,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AsyncImage(
                            model = Uri.parse(clip.uriString),
                            contentDescription = clip.name,
                            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = with(density) { Modifier.requiredSize(boxW.toDp(), boxH.toDp()) }
                                .graphicsLayer { rotationZ = rotation.toFloat() }
                        )
                    }
                }

                val patch = videoPatch
                if (videoClip != null && removals.isNotEmpty() && patch != null && !patch.isRecycled) {
                    Image(
                        bitmap = patch.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Fade, flash and wipe, then the effect and the vignette.
            Canvas(Modifier.fillMaxSize()) {
                val now = look.value
                val w = size.width.toInt()
                val h = size.height.toInt()
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    MediaUtils.drawTransitionCover(native, w, h, now, project.canvasBackground)
                    MediaUtils.drawVideoEffectOnCanvas(native, w, h, clip.effectPreset, clip.effectIntensity)
                    MediaUtils.drawVignetteOnCanvas(native, w, h, vignette)
                }
            }

            visibleOverlays.forEach { overlay ->
                key(overlay.id) {
                    PictureInPicture(
                        overlay = overlay,
                        position = placed(overlay.id, overlay.xFraction, overlay.yFraction),
                        selected = overlay.id == selectedOverlayId,
                        playing = playing,
                        playhead = playhead,
                        frameWidthPx = widthPx,
                        frameHeightPx = heightPx,
                        onSelect = { viewModel.selectOverlay(overlay.id) },
                        onDrag = { dragged = overlay.id to it },
                        onDrop = { to ->
                            viewModel.updateMediaOverlay(overlay.id) { it.copy(xFraction = to.x, yFraction = to.y) }
                            dragged = null
                        },
                        onCancel = { dragged = null }
                    )
                }
            }

            // Covers, stickers and captions are drawn by the export code itself.
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width.toInt()
                val h = size.height.toInt()
                val masks = project.watermarkMasks
                    .filter {
                        it.type != WatermarkMaskType.CUSTOM_PIC || maskPictures.containsKey(it.customImageUri)
                    }
                    .map {
                        val at = placed(it.id, it.xFraction, it.yFraction)
                        it.copy(xFraction = at.x, yFraction = at.y)
                    }
                val stickers = visibleStickers.map {
                    val at = placed(it.id, it.xFraction, it.yFraction)
                    it.copy(xFraction = at.x, yFraction = at.y)
                }
                val texts = visibleTexts.map {
                    val at = placed(it.id, it.xFraction, it.yFraction)
                    it.copy(xFraction = at.x, yFraction = at.y)
                }
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    MediaUtils.drawWatermarkMasksOnCanvas(context, native, w, h, masks, maskPictures)
                    MediaUtils.drawStickersOnCanvas(native, w, h, stickers)
                    MediaUtils.drawTextOverlaysOnCanvas(native, w, h, texts)
                }
            }

            // Invisible touch areas over what was just drawn.
            val frameW = constraints.maxWidth
            val frameH = constraints.maxHeight
            project.watermarkMasks.forEach { mask ->
                key(mask.id) {
                    val at = placed(mask.id, mask.xFraction, mask.yFraction)
                    TouchArea(
                        itemKey = mask.id,
                        bounds = MediaUtils.watermarkBounds(
                            mask.copy(xFraction = at.x, yFraction = at.y), frameW, frameH,
                            mask.customImageUri?.let { maskPictures[it] }
                        ),
                        rotation = 0f,
                        position = at,
                        selected = mask.id == selectedWatermarkId,
                        frameWidthPx = widthPx,
                        frameHeightPx = heightPx,
                        onSelect = { viewModel.selectWatermarkMask(mask.id) },
                        onDrag = { dragged = mask.id to it },
                        onDrop = { to ->
                            viewModel.updateWatermarkMask(mask.id) { it.copy(xFraction = to.x, yFraction = to.y) }
                            dragged = null
                        },
                        onCancel = { dragged = null }
                    )
                }
            }
            visibleStickers.forEach { sticker ->
                key(sticker.id) {
                    val at = placed(sticker.id, sticker.xFraction, sticker.yFraction)
                    TouchArea(
                        itemKey = sticker.id,
                        bounds = MediaUtils.stickerBounds(sticker.copy(xFraction = at.x, yFraction = at.y), frameW, frameH),
                        rotation = sticker.rotationDegrees,
                        position = at,
                        selected = sticker.id == selectedStickerId,
                        frameWidthPx = widthPx,
                        frameHeightPx = heightPx,
                        onSelect = { viewModel.selectSticker(sticker.id) },
                        onDrag = { dragged = sticker.id to it },
                        onDrop = { to ->
                            viewModel.updateSticker(sticker.id) { it.copy(xFraction = to.x, yFraction = to.y) }
                            dragged = null
                        },
                        onCancel = { dragged = null }
                    )
                }
            }
            visibleTexts.forEach { text ->
                key(text.id) {
                    val at = placed(text.id, text.xFraction, text.yFraction)
                    TouchArea(
                        itemKey = text.id,
                        bounds = MediaUtils.textOverlayBounds(text.copy(xFraction = at.x, yFraction = at.y), frameW, frameH),
                        rotation = text.rotationDegrees,
                        position = at,
                        selected = text.id == selectedTextId,
                        frameWidthPx = widthPx,
                        frameHeightPx = heightPx,
                        onSelect = { viewModel.selectText(text.id) },
                        onDrag = { dragged = text.id to it },
                        onDrop = { to ->
                            viewModel.updateTextOverlay(text.id) { it.copy(xFraction = to.x, yFraction = to.y) }
                            dragged = null
                        },
                        onCancel = { dragged = null }
                    )
                }
            }

            if (isRemoveToolActive || pendingStrokes.isNotEmpty()) {
                IconRemovalHighlightCanvas(
                    interactive = isRemoveToolActive,
                    inputMode = inputMode,
                    brushRadiusFraction = brushRadius,
                    pendingStrokes = pendingStrokes,
                    inspectedRegion = if (isRemoveToolActive) removals.firstOrNull { it.id == selectedRemovalId } else null,
                    onStrokeComplete = viewModel::addPendingRemovalStroke
                )
            }

            if (videoClip != null) {
                val message = errorText
                if (message != null) {
                    Text(
                        text = message,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.82f))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                } else if (buffering && renderedUri != videoClip.uriString) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = VexelColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Loading", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StillFrame(clip: MediaClip, fit: Boolean, colorFilter: ColorFilter?, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(clip.uriString, clip.trimStartMs) {
        ImageRequest.Builder(context)
            .data(Uri.parse(clip.uriString))
            .videoFrameMillis(clip.trimStartMs)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = clip.name,
        contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
        colorFilter = colorFilter,
        modifier = modifier
    )
}

/** Tap to select, drag to move. Positions are fractions of the frame. */
private fun Modifier.movable(
    itemKey: String,
    frameWidthPx: Float,
    frameHeightPx: Float,
    position: () -> Offset,
    onSelect: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (Offset) -> Unit,
    onCancel: () -> Unit
): Modifier = this
    .pointerInput(itemKey) { detectTapGestures { onSelect() } }
    .pointerInput(itemKey, frameWidthPx, frameHeightPx) {
        var at = Offset.Zero
        detectDragGestures(
            onDragStart = {
                at = position()
                onSelect()
            },
            onDrag = { change, amount ->
                change.consume()
                at = Offset(
                    (at.x + amount.x / frameWidthPx.coerceAtLeast(1f)).coerceIn(0.03f, 0.97f),
                    (at.y + amount.y / frameHeightPx.coerceAtLeast(1f)).coerceIn(0.03f, 0.97f)
                )
                onDrag(at)
            },
            onDragEnd = { onDrop(at) },
            onDragCancel = onCancel
        )
    }

@Composable
private fun TouchArea(
    itemKey: String,
    bounds: RectF,
    rotation: Float,
    position: Offset,
    selected: Boolean,
    frameWidthPx: Float,
    frameHeightPx: Float,
    onSelect: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (Offset) -> Unit,
    onCancel: () -> Unit
) {
    val density = LocalDensity.current
    val latestPosition by rememberUpdatedState(position)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDrop by rememberUpdatedState(onDrop)
    val latestCancel by rememberUpdatedState(onCancel)
    val smallest = with(density) { 40.dp.toPx() }
    val width = max(bounds.width(), smallest)
    val height = max(bounds.height(), smallest)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
        Box(
            Modifier
                .offset {
                    IntOffset((bounds.centerX() - width / 2f).roundToInt(), (bounds.centerY() - height / 2f).roundToInt())
                }
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .size(with(density) { width.toDp() }, with(density) { height.toDp() })
                .movable(
                    itemKey, frameWidthPx, frameHeightPx, { latestPosition },
                    { latestSelect() }, { latestDrag(it) }, { latestDrop(it) }, { latestCancel() }
                )
                .graphicsLayer { rotationZ = rotation }
                .then(
                    if (selected) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(4.dp))
                    else Modifier
                )
        )
    }
}

/** A second picture or video placed on top of the main one. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PictureInPicture(
    overlay: MediaOverlay,
    position: Offset,
    selected: Boolean,
    playing: Boolean,
    playhead: State<Long>,
    frameWidthPx: Float,
    frameHeightPx: Float,
    onSelect: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (Offset) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val latestPosition by rememberUpdatedState(position)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDrop by rememberUpdatedState(onDrop)
    val latestCancel by rememberUpdatedState(onCancel)
    val width = with(density) { (frameWidthPx * overlay.scaleFraction.coerceIn(0.15f, 1f)).toDp() }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .offset {
                    IntOffset(
                        ((position.x - 0.5f) * frameWidthPx).roundToInt(),
                        ((position.y - 0.5f) * frameHeightPx).roundToInt()
                    )
                }
                .width(width)
                .movable(
                    overlay.id, frameWidthPx, frameHeightPx, { latestPosition },
                    { latestSelect() }, { latestDrag(it) }, { latestDrop(it) }, { latestCancel() }
                )
                .graphicsLayer {
                    alpha = overlay.opacity.coerceIn(0.15f, 1f)
                    rotationZ = overlay.rotationDegrees
                }
                .then(
                    if (selected) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(4.dp))
                    else Modifier
                )
        ) {
            if (overlay.type == MediaType.VIDEO) {
                OverlayVideo(overlay, playing, playhead)
            } else {
                AsyncImage(
                    model = Uri.parse(overlay.uriString),
                    contentDescription = overlay.name,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.width(width)
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BoxScope.OverlayVideo(overlay: MediaOverlay, playing: Boolean, playhead: State<Long>) {
    val context = LocalContext.current
    var shape by remember(overlay.uriString) { mutableStateOf(9f / 16f) }
    val player = remember(overlay.uriString) {
        buildPreviewPlayer(context).apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(overlay.uriString)))
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    shape = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, overlay.isMuted) { player.volume = if (overlay.isMuted) 0f else 1f }
    LaunchedEffect(player, playing, overlay.startTimeMs) {
        val local = { (playhead.value - overlay.startTimeMs).coerceAtLeast(0L) }
        if (playing) {
            while (true) {
                val adrift = player.playbackState == Player.STATE_READY && abs(player.currentPosition - local()) > 300L
                if (!player.playWhenReady || adrift) {
                    player.seekTo(local())
                    player.play()
                }
                delay(100L)
            }
        } else {
            player.pause()
            snapshotFlow(local).conflate().collect {
                player.seekTo(it)
                delay(50L)
            }
        }
    }
    AndroidView(
        factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
        modifier = Modifier
            .align(Alignment.Center)
            .fillMaxSize()
            .aspectRatio(shape)
    )
}

@Composable
private fun IconRemovalHighlightCanvas(
    interactive: Boolean,
    inputMode: HighlightInputMode,
    brushRadiusFraction: Float,
    pendingStrokes: List<RemovalStroke>,
    inspectedRegion: IconRemovalRegion?,
    onStrokeComplete: (RemovalStroke) -> Unit
) {
    val livePoints = remember { mutableStateListOf<NormalizedPoint>() }
    var isDrawing by remember { mutableStateOf(false) }
    val currentInputMode by rememberUpdatedState(inputMode)
    val currentBrushRadius by rememberUpdatedState(brushRadiusFraction)
    val currentOnStrokeComplete by rememberUpdatedState(onStrokeComplete)

    val gestureModifier = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val startPt = NormalizedPoint(
                    (down.position.x / w).coerceIn(0f, 1f),
                    (down.position.y / h).coerceIn(0f, 1f)
                )
                val isBoxMode = currentInputMode == HighlightInputMode.BOX
                val capturedRadius = currentBrushRadius

                livePoints.clear()
                livePoints.add(startPt)
                if (isBoxMode) {
                    livePoints.add(startPt)
                }
                isDrawing = true
                var lastPx = down.position

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                        break
                    }
                    change.consume()
                    val pos = change.position
                    val normPt = NormalizedPoint(
                        (pos.x / w).coerceIn(0f, 1f),
                        (pos.y / h).coerceIn(0f, 1f)
                    )
                    if (isBoxMode) {
                        if (livePoints.size >= 2) {
                            livePoints[1] = normPt
                        } else {
                            livePoints.add(normPt)
                        }
                    } else {
                        val moved = hypot(pos.x - lastPx.x, pos.y - lastPx.y)
                        if (moved >= 2.5f) {
                            livePoints.add(normPt)
                            lastPx = pos
                        }
                    }
                }

                isDrawing = false
                val snapshot = livePoints.toList()
                livePoints.clear()
                if (snapshot.isNotEmpty()) {
                    if (isBoxMode) {
                        val p0 = snapshot.first()
                        val p1 = snapshot.last()
                        val boxW = kotlin.math.abs(p1.x - p0.x) * w
                        val boxH = kotlin.math.abs(p1.y - p0.y) * h
                        if (boxW >= 4f && boxH >= 4f) {
                            currentOnStrokeComplete(
                                RemovalStroke(points = listOf(p0, p1), isBox = true)
                            )
                        }
                    } else {
                        currentOnStrokeComplete(
                            RemovalStroke(
                                points = snapshot,
                                isBox = false,
                                brushRadiusFraction = capturedRadius
                            )
                        )
                    }
                }
            }
        }
    } else Modifier

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .then(gestureModifier)
    ) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)

        // Draw subtle dashed cyan outline for currently selected already-removed region
        inspectedRegion?.strokes?.forEach { s ->
            if (s.points.isEmpty()) return@forEach
            if (s.isBox) {
                val p0 = s.points.first()
                val p1 = s.points.last()
                val left = min(p0.x, p1.x) * w
                val top = min(p0.y, p1.y) * h
                val rw = max(4f, kotlin.math.abs(p1.x - p0.x) * w)
                val rh = max(4f, kotlin.math.abs(p1.y - p0.y) * h)
                drawRoundRect(
                    color = VexelColors.Accent.copy(alpha = 0.85f),
                    topLeft = Offset(left, top),
                    size = Size(rw, rh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )
            } else {
                var minX = 1f; var minY = 1f; var maxX = 0f; var maxY = 0f
                s.points.forEach { pt ->
                    if (pt.x < minX) minX = pt.x
                    if (pt.x > maxX) maxX = pt.x
                    if (pt.y < minY) minY = pt.y
                    if (pt.y > maxY) maxY = pt.y
                }
                val pad = s.brushRadiusFraction * minDim
                val left = (minX * w - pad).coerceAtLeast(0f)
                val top = (minY * h - pad).coerceAtLeast(0f)
                val right = (maxX * w + pad).coerceAtMost(w)
                val bottom = (maxY * h + pad).coerceAtMost(h)
                drawRoundRect(
                    color = VexelColors.Accent.copy(alpha = 0.85f),
                    topLeft = Offset(left, top),
                    size = Size(max(4f, right - left), max(4f, bottom - top)),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )
            }
        }

        val highlightFill = Color(0x78FF2E63)
        val highlightBorder = Color(0xFFFF94B2)

        fun drawRemovalStroke(s: RemovalStroke) {
            if (s.points.isEmpty()) return
            if (s.isBox) {
                val p0 = s.points.first()
                val p1 = s.points.last()
                val left = min(p0.x, p1.x) * w
                val top = min(p0.y, p1.y) * h
                val rw = kotlin.math.abs(p1.x - p0.x) * w
                val rh = kotlin.math.abs(p1.y - p0.y) * h
                if (rw >= 2f && rh >= 2f) {
                    drawRoundRect(
                        color = highlightFill,
                        topLeft = Offset(left, top),
                        size = Size(rw, rh),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = highlightBorder,
                        topLeft = Offset(left, top),
                        size = Size(rw, rh),
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            } else {
                val radiusPx = (s.brushRadiusFraction * minDim).coerceAtLeast(3f)
                if (s.points.size == 1) {
                    val pt = s.points[0]
                    drawCircle(
                        color = highlightFill,
                        radius = radiusPx,
                        center = Offset(pt.x * w, pt.y * h)
                    )
                    drawCircle(
                        color = highlightBorder,
                        radius = radiusPx,
                        center = Offset(pt.x * w, pt.y * h),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                } else {
                    val path = Path().apply {
                        val first = s.points[0]
                        moveTo(first.x * w, first.y * h)
                        for (i in 1 until s.points.size) {
                            val prev = s.points[i - 1]
                            val curr = s.points[i]
                            quadraticTo(
                                prev.x * w, prev.y * h,
                                (prev.x + curr.x) * 0.5f * w, (prev.y + curr.y) * 0.5f * h
                            )
                        }
                        val last = s.points.last()
                        lineTo(last.x * w, last.y * h)
                    }
                    drawPath(
                        path = path,
                        color = highlightFill,
                        style = Stroke(
                            width = radiusPx * 2f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }

        pendingStrokes.forEach { drawRemovalStroke(it) }

        if (isDrawing && livePoints.isNotEmpty()) {
            drawRemovalStroke(
                RemovalStroke(
                    points = livePoints.toList(),
                    isBox = inputMode == HighlightInputMode.BOX,
                    brushRadiusFraction = brushRadiusFraction
                )
            )
        }
    }
}
