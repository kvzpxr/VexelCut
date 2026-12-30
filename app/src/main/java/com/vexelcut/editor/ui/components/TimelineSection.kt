package com.vexelcut.editor.ui.components

import android.net.Uri
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.TransitionType
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.ui.theme.VexelColors
import com.vexelcut.editor.viewmodel.EditorViewModel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Source frame the preview should show while a trim handle is held. */
data class TrimPreview(val clipId: String, val sourceMs: Long)

fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100).roundToInt() / 100f
    return if (rounded == rounded.toInt().toFloat()) "${rounded.toInt()}x" else "${rounded}x"
}

/** How far the timeline is zoomed in. Kept by the screen so that closing a tool sheet does not reset it. */
@Composable
fun rememberTimelineZoom(): MutableFloatState = remember { mutableFloatStateOf(DEFAULT_DP_PER_SECOND) }

private const val DEFAULT_DP_PER_SECOND = 60f
private const val MIN_DP_PER_SECOND = 8f
private const val MAX_DP_PER_SECOND = 320f

private val TIMELINE_HEIGHT = 196.dp
private val RULER_HEIGHT = 22.dp
private val TRACK_TOP = 26.dp
private val TRACK_HEIGHT = 56.dp
private val TILE_WIDTH = 52.dp
private val HANDLE_WIDTH = 16.dp
private val LANE_HEIGHT = 26.dp
private val LANE_GAP = 4.dp

/** Time <-> horizontal pixel mapping. The playhead is always the middle of the screen. */
private class TimelineScale(
    private val viewMs: State<Double>,
    val pxPerMs: Float,
    val widthPx: Int
) {
    val centerPx = widthPx / 2f
    private val margin = widthPx * 0.25f
    val now: Double get() = viewMs.value

    fun xOf(ms: Long): Float = centerPx + ((ms - viewMs.value) * pxPerMs).toFloat()

    /** [xOf] limited to just off screen, so a very long clip stays cheap to lay out. */
    fun edgeOf(ms: Long): Int = xOf(ms).coerceIn(-margin, widthPx + margin).roundToInt()

    fun isNearScreen(startMs: Long, endMs: Long): Boolean =
        xOf(endMs) > -margin && xOf(startMs) < widthPx + margin
}

/** Keeps the fraction of a millisecond so that a slow drag is not lost to rounding. */
private class Scrubber {
    private var position = 0.0

    fun from(playheadMs: Long): Double {
        if (abs(position - playheadMs) > 1.0) position = playheadMs.toDouble()
        return position
    }

    fun moveTo(value: Double) {
        position = value
    }
}

private class Handle(val clip: MediaClip, val span: TimelineMath.ClipSpan, val isStart: Boolean)

private class TrackSnapshot(
    val clips: List<MediaClip>,
    val spans: List<TimelineMath.ClipSpan>,
    val scale: TimelineScale,
    val selectedIndex: Int
) {
    fun handleAt(x: Float, outerPx: Float, innerPx: Float): Handle? {
        val span = spans.getOrNull(selectedIndex) ?: return null
        val left = scale.xOf(span.startMs)
        val right = scale.xOf(span.endMs)
        val inner = min(innerPx, (right - left) / 3f).coerceAtLeast(0f)
        val onLeft = x >= left - outerPx && x <= left + inner
        val onRight = x >= right - inner && x <= right + outerPx
        if (!onLeft && !onRight) return null
        val isStart = onLeft && (!onRight || abs(x - left) <= abs(x - right))
        return Handle(clips[selectedIndex], span, isStart)
    }

    fun indexAt(x: Float): Int = spans.indexOfFirst { x >= scale.xOf(it.startMs) && x < scale.xOf(it.endMs) }
}

private data class ReorderState(val from: Int, val fingerX: Float, val rowStart: Float)

private class LaneItem(val id: String, val range: TimelineMath.Range, val label: String)

private enum class BarPart { START, MOVE, END }

/**
 * CapCut-style timeline: the line stays in the middle and the tracks move under it,
 * so what is under the line is exactly what gets split, and what the preview shows.
 */
@Composable
fun TimelineSection(
    viewModel: EditorViewModel,
    project: VideoProject,
    playhead: State<Long>,
    isPlaying: Boolean,
    selectedClipId: String?,
    selectedTextId: String?,
    selectedStickerId: String?,
    selectedOverlayId: String?,
    onTrimPreview: (TrimPreview?) -> Unit,
    onSelectTransition: (Int) -> Unit,
    onAddMedia: () -> Unit,
    onAddAudio: () -> Unit,
    onOpenAudio: () -> Unit,
    onAddText: () -> Unit,
    onOpenCover: () -> Unit,
    modifier: Modifier = Modifier,
    zoom: MutableFloatState = rememberTimelineZoom()
) {
    var dpPerSecond by zoom
    // Set only while a left trim is held, so that the clip's right edge stays put.
    val viewOverride = remember { mutableStateOf<Double?>(null) }
    val viewMs = remember(playhead) { derivedStateOf { viewOverride.value ?: playhead.value.toDouble() } }
    val spans = remember(project.clips) { TimelineMath.layout(project.clips) }
    val totalMs = spans.lastOrNull()?.endMs ?: 0L

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .height(TIMELINE_HEIGHT)
                .background(VexelColors.Surface)
                .clipToBounds()
        ) {
            val density = LocalDensity.current
            val widthPx = constraints.maxWidth
            val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f
            val scale = remember(viewMs, pxPerMs, widthPx) { TimelineScale(viewMs, pxPerMs, widthPx) }

            val scrubber = remember { Scrubber() }
            val currentPxPerMs by rememberUpdatedState(pxPerMs)
            val currentTotalMs by rememberUpdatedState(totalMs)
            val scrollState = rememberScrollableState { delta ->
                viewModel.setPlaying(false)
                val from = scrubber.from(viewModel.playheadMs.value)
                val to = TimelineMath.scrub(from, delta, currentPxPerMs, currentTotalMs)
                scrubber.moveTo(to)
                viewModel.seekTo(to.roundToLong())
                ((to - from) * currentPxPerMs).toFloat()
            }
            LaunchedEffect(isPlaying) {
                if (isPlaying) scrollState.stopScroll(MutatePriority.UserInput)
            }
            val baseFling = ScrollableDefaults.flingBehavior()
            val minFlingPx = with(density) { 600.dp.toPx() }
            val fling = remember(baseFling, minFlingPx) { precisionFling(baseFling, minFlingPx) }

            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectPinch { zoom ->
                            dpPerSecond = (dpPerSecond * zoom).coerceIn(MIN_DP_PER_SECOND, MAX_DP_PER_SECOND)
                        }
                    }
                    .scrollable(scrollState, Orientation.Horizontal, reverseDirection = true, flingBehavior = fling)
            ) {
                Ruler(scale, totalMs)

                ClipTrack(
                    viewModel = viewModel,
                    project = project,
                    spans = spans,
                    scale = scale,
                    selectedClipId = selectedClipId,
                    viewOverride = viewOverride,
                    onTrimPreview = onTrimPreview,
                    onSelectTransition = onSelectTransition,
                    onOpenCover = onOpenCover,
                    modifier = Modifier.padding(top = TRACK_TOP)
                )

                if (project.clips.isNotEmpty()) {
                    Lanes(
                        viewModel = viewModel,
                        project = project,
                        spans = spans,
                        scale = scale,
                        totalMs = totalMs,
                        selectedTextId = selectedTextId,
                        selectedStickerId = selectedStickerId,
                        selectedOverlayId = selectedOverlayId,
                        onAddAudio = onAddAudio,
                        onOpenAudio = onOpenAudio,
                        onAddText = onAddText,
                        modifier = Modifier
                            .padding(top = TRACK_TOP + TRACK_HEIGHT + 8.dp)
                            .fillMaxSize()
                    )
                }

                // The fixed line
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = RULER_HEIGHT - 6.dp, bottom = 4.dp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(Color.White, RoundedCornerShape(1.dp))
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = TRACK_TOP + 8.dp, end = 10.dp)
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .clickable(onClick = onAddMedia),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add videos or photos", tint = Color.Black)
                }
            }
        }
    }
}

/** Momentum only for a real flick: a careful drag stops exactly where the finger lifts. */
private fun precisionFling(base: FlingBehavior, minVelocity: Float): FlingBehavior = object : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < minVelocity) return 0f
        return with(base) { performFling(initialVelocity) }
    }
}

private suspend fun PointerInputScope.detectPinch(onZoom: (Float) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                val zoom = event.calculateZoom()
                if (zoom != 1f) onZoom(zoom)
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Sizes and places the element over [startMs]..[endMs] of its full-width parent. */
private fun Modifier.timeSegment(scale: TimelineScale, startMs: Long, endMs: Long): Modifier =
    layout { measurable, constraints ->
        val from = scale.edgeOf(startMs)
        val width = (scale.edgeOf(endMs) - from).coerceAtLeast(0)
        val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(from, 0) }
    }

// ------------------------------------------------------------------- ruler

@Composable
private fun Ruler(scale: TimelineScale, totalMs: Long) {
    val density = LocalDensity.current
    val step = TimelineMath.rulerStepMs(scale.pxPerMs, with(density) { 64.dp.toPx() })
    val first by remember(scale, step) {
        derivedStateOf {
            floor((scale.now - scale.centerPx / scale.pxPerMs) / step).toLong().coerceAtLeast(0L)
        }
    }
    val count = ceil(scale.widthPx / (step * scale.pxPerMs)).toInt() + 2
    val halfLabelPx = with(density) { 24.dp.toPx() }
    val dotPx = with(density) { 1.5.dp.toPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT)
    ) {
        for (k in 0 until count) {
            val time = (first + k) * step
            if (time <= totalMs) {
                Text(
                    text = TimelineMath.formatRuler(time),
                    color = VexelColors.TextMuted,
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .offset { IntOffset((scale.xOf(time) - halfLabelPx).roundToInt(), 0) }
                        .padding(top = 3.dp)
                        .width(48.dp)
                )
                val middle = time + step / 2
                if (middle <= totalMs) {
                    Box(
                        Modifier
                            .offset { IntOffset((scale.xOf(middle) - dotPx).roundToInt(), 0) }
                            .padding(top = 9.dp)
                            .size(3.dp)
                            .background(VexelColors.TextMuted, CircleShape)
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------- clip track

@Composable
private fun ClipTrack(
    viewModel: EditorViewModel,
    project: VideoProject,
    spans: List<TimelineMath.ClipSpan>,
    scale: TimelineScale,
    selectedClipId: String?,
    viewOverride: MutableState<Double?>,
    onTrimPreview: (TrimPreview?) -> Unit,
    onSelectTransition: (Int) -> Unit,
    onOpenCover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = spans.indexOfFirst { it.clipId == selectedClipId }
    val reorder = remember { mutableStateOf<ReorderState?>(null) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val squarePx = with(density) { TRACK_HEIGHT.toPx() }
    val gapPx = with(density) { 4.dp.toPx() }
    // The gesture detector outlives recompositions, so it reads the latest values from here.
    val latest = rememberUpdatedState(TrackSnapshot(project.clips, spans, scale, selectedIndex))
    val trimPreview by rememberUpdatedState(onTrimPreview)

    // Scrolls the reorder strip when the dragged clip is held near an edge.
    val reordering = reorder.value != null
    LaunchedEffect(reordering) {
        while (reordering) {
            withFrameNanos { }
            val state = reorder.value ?: break
            val width = latest.value.scale.widthPx
            val edge = width * 0.14f
            val rowWidth = latest.value.clips.size * (squarePx + gapPx)
            val push = when {
                state.fingerX < edge && state.rowStart < edge -> squarePx * 0.12f
                state.fingerX > width - edge && state.rowStart + rowWidth > width - edge -> -squarePx * 0.12f
                else -> 0f
            }
            if (push != 0f) reorder.value = state.copy(rowStart = state.rowStart + push)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(TRACK_HEIGHT)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture // a button on the track took it
                    val now = latest.value
                    val x = down.position.x

                    val handle = now.handleAt(x, 28.dp.toPx(), 12.dp.toPx())
                    if (handle != null) {
                        down.consume()
                        val startViewMs = now.scale.now
                        viewModel.setPlaying(false)
                        viewModel.beginGesture()
                        try {
                            trimGesture(
                                pointer = down.id,
                                handle = handle,
                                startViewMs = startViewMs,
                                pxPerMs = now.scale.pxPerMs,
                                snapPx = 8.dp.toPx(),
                                onSnap = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            ) { trim ->
                                viewModel.trimClip(handle.clip.id, trim)
                                if (handle.isStart) {
                                    val trimmed = TimelineMath.withTrim(handle.clip, trim)
                                    viewOverride.value =
                                        startViewMs - (handle.clip.trimmedDurationMs - trimmed.trimmedDurationMs)
                                    trimPreview(TrimPreview(handle.clip.id, trim.trimStartMs))
                                } else {
                                    val lastFrame = (trim.trimEndMs - 40L).coerceAtLeast(trim.trimStartMs)
                                    trimPreview(TrimPreview(handle.clip.id, lastFrame))
                                }
                            }
                        } finally {
                            val landed = viewOverride.value
                            viewOverride.value = null
                            viewModel.seekTo(landed?.roundToLong() ?: viewModel.playheadMs.value)
                            viewModel.endGesture()
                            trimPreview(null)
                        }
                        return@awaitEachGesture
                    }

                    // A tap selects, a drag scrolls (handled by the parent), a long press reorders.
                    val index = now.indexAt(x)
                    val resolved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                ?: return@withTimeoutOrNull
                            if (change.isConsumed) return@withTimeoutOrNull
                            if (!change.pressed) {
                                if (index >= 0 && index != now.selectedIndex) {
                                    viewModel.selectClip(now.spans[index].clipId)
                                } else {
                                    viewModel.clearSelection()
                                }
                                return@withTimeoutOrNull
                            }
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                return@withTimeoutOrNull
                            }
                        }
                    }
                    if (resolved == null && index >= 0 && now.clips.size > 1) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.setPlaying(false)
                        val square = TRACK_HEIGHT.toPx()
                        val gap = 4.dp.toPx()
                        reorder.value = ReorderState(index, x, x - index * (square + gap) - square / 2f)
                        try {
                            if (reorderGesture(down.id, reorder)) {
                                reorder.value?.let {
                                    viewModel.reorderClip(it.from, reorderTarget(it, square, gap, now.clips.size))
                                }
                            }
                        } finally {
                            reorder.value = null
                        }
                    }
                }
            }
    ) {
        val moving = reorder.value
        if (moving != null) {
            ReorderStrip(project.clips, moving, squarePx, gapPx)
        } else {
            spans.forEach { span ->
                val clip = project.clips.getOrNull(span.index)
                if (clip != null) {
                    key(span.clipId) {
                        val near by remember(scale, span) {
                            derivedStateOf { scale.isNearScreen(span.startMs, span.endMs) }
                        }
                        if (near) ClipStrip(clip, span, scale, span.index == selectedIndex)
                    }
                }
            }

            for (i in 0 until spans.lastIndex) {
                if (selectedIndex < 0 || (i != selectedIndex && i != selectedIndex - 1)) {
                    TransitionButton(
                        scale = scale,
                        atMs = spans[i].endMs,
                        active = project.clips.getOrNull(i)?.transitionAfter?.type != TransitionType.NONE,
                        onClick = { onSelectTransition(i) },
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                }
            }

            spans.getOrNull(selectedIndex)?.let { SelectionFrame(it, scale) }

            if (project.clips.isNotEmpty()) {
                val videos = project.clips.filter { it.type == MediaType.VIDEO }
                StartButtons(
                    scale = scale,
                    muted = videos.isNotEmpty() && videos.all { it.isMuted },
                    onMute = viewModel::toggleMuteAllClips,
                    onCover = onOpenCover
                )
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.trimGesture(
    pointer: PointerId,
    handle: Handle,
    startViewMs: Double,
    pxPerMs: Float,
    snapPx: Float,
    onSnap: () -> Unit,
    onTrim: (TimelineMath.Trim) -> Unit
) {
    val edgeMs = if (handle.isStart) handle.span.startMs else handle.span.endMs
    // Snap the edge to the line, unless it is already sitting on it.
    val toLine = (startViewMs - edgeMs).takeIf { abs(it) * pxPerMs > 2f }
    val snapRangeMs = (snapPx / pxPerMs).toDouble()
    var dragPx = 0f
    var wasSnapped = false
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer } ?: return
        if (change.isConsumed) return // a second finger started a pinch
        if (!change.pressed) {
            change.consume()
            return
        }
        val step = change.positionChange().x
        change.consume()
        if (step == 0f) continue
        dragPx += step
        val deltaMs = (dragPx / pxPerMs).toDouble()
        val trim = if (handle.isStart) {
            TimelineMath.trimStart(handle.clip, deltaMs, toLine, snapRangeMs)
        } else {
            TimelineMath.trimEnd(handle.clip, deltaMs, toLine, snapRangeMs)
        }
        if (trim.snapped && !wasSnapped) onSnap()
        wasSnapped = trim.snapped
        onTrim(trim)
    }
}

/** Returns true when the finger was lifted, false when the gesture was lost. */
private suspend fun AwaitPointerEventScope.reorderGesture(
    pointer: PointerId,
    state: MutableState<ReorderState?>
): Boolean {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer } ?: return false
        if (change.isConsumed) return false
        change.consume()
        if (!change.pressed) return true
        state.value = state.value?.copy(fingerX = change.position.x)
    }
}

private fun reorderTarget(state: ReorderState, squarePx: Float, gapPx: Float, count: Int): Int =
    floor((state.fingerX - state.rowStart) / (squarePx + gapPx)).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))

@Composable
private fun ReorderStrip(clips: List<MediaClip>, state: ReorderState, squarePx: Float, gapPx: Float) {
    if (state.from !in clips.indices) return
    val target = reorderTarget(state, squarePx, gapPx, clips.size)
    val order = clips.indices.toMutableList()
    order.removeAt(state.from)
    order.add(target, state.from)
    order.forEachIndexed { slot, index ->
        val clip = clips[index]
        val dragged = index == state.from
        val x = if (dragged) state.fingerX - squarePx / 2f else state.rowStart + slot * (squarePx + gapPx)
        key(clip.id) {
            FrameTile(
                clip = clip,
                frameMs = clip.trimStartMs,
                modifier = Modifier
                    .zIndex(if (dragged) 1f else 0f)
                    .offset { IntOffset(x.roundToInt(), 0) }
                    .size(TRACK_HEIGHT)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VexelColors.TrackVideo)
                    .border(2.dp, if (dragged) Color.White else VexelColors.Border, RoundedCornerShape(8.dp))
            )
        }
    }
}

@Composable
private fun ClipStrip(clip: MediaClip, span: TimelineMath.ClipSpan, scale: TimelineScale, selected: Boolean) {
    val tilePx = with(LocalDensity.current) { TILE_WIDTH.toPx() }
    val tiles by remember(scale, span) {
        derivedStateOf {
            TimelineMath.visibleTiles(
                clipLeftPx = scale.xOf(span.startMs),
                clipWidthPx = span.durationMs * scale.pxPerMs,
                tilePx = tilePx,
                viewportPx = scale.widthPx.toFloat()
            )
        }
    }
    Box(
        Modifier
            .timeSegment(scale, span.startMs, span.endMs)
            .padding(horizontal = 0.75.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(VexelColors.TrackVideo)
    ) {
        for (i in tiles) {
            key(i) {
                FrameTile(
                    clip = clip,
                    frameMs = TimelineMath.tileSourceMs(clip, i, tilePx, scale.pxPerMs),
                    modifier = Modifier
                        .offset {
                            val x = (scale.xOf(span.startMs) + i * tilePx).roundToInt()
                            IntOffset(x - scale.edgeOf(span.startMs), 0)
                        }
                        .width(TILE_WIDTH)
                        .fillMaxHeight()
                )
            }
        }
        if (selected) {
            Badge(
                text = String.format(java.util.Locale.US, "%.1fs", span.durationMs / 1000f),
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
        Row(
            modifier = Modifier.align(Alignment.BottomStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (clip.speed != 1f) Badge(text = formatSpeed(clip.speed))
            if (clip.isMuted && clip.type == MediaType.VIDEO) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "Muted",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(3.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        .padding(2.dp)
                        .size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .padding(3.dp)
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    )
}

@Composable
private fun FrameTile(clip: MediaClip, frameMs: Long, modifier: Modifier) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { TRACK_HEIGHT.roundToPx() }
    val time = if (clip.type == MediaType.VIDEO) frameMs else 0L
    val request = remember(clip.uriString, clip.type, time, sizePx) {
        ImageRequest.Builder(context)
            .data(Uri.parse(clip.uriString))
            .apply { if (clip.type == MediaType.VIDEO) videoFrameMillis(time) }
            .size(sizePx)
            .crossfade(false)
            .build()
    }
    Box(modifier) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = clip.rotationDegrees.toFloat() }
        )
    }
}

@Composable
private fun TransitionButton(
    scale: TimelineScale,
    atMs: Long,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val halfPx = with(LocalDensity.current) { 11.dp.toPx() }
    Box(
        modifier = modifier
            .offset { IntOffset((scale.xOf(atMs) - halfPx).roundToInt(), 0) }
            .size(22.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (active) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesomeMotion,
                contentDescription = "Transition",
                tint = Color.Black,
                modifier = Modifier.size(15.dp)
            )
        } else {
            Box(
                Modifier
                    .width(2.dp)
                    .height(10.dp)
                    .background(Color.Black, RoundedCornerShape(1.dp))
            )
        }
    }
}

/** White frame and the two trim handles. The touch handling lives in the track. */
@Composable
private fun SelectionFrame(span: TimelineMath.ClipSpan, scale: TimelineScale) {
    val handlePx = with(LocalDensity.current) { HANDLE_WIDTH.roundToPx() }
    Box(
        Modifier
            .timeSegment(scale, span.startMs, span.endMs)
            .border(2.dp, Color.White)
    )
    TrimHandle(
        Modifier
            .offset { IntOffset(scale.xOf(span.startMs).roundToInt() - handlePx, 0) }
            .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
    )
    TrimHandle(
        Modifier
            .offset { IntOffset(scale.xOf(span.endMs).roundToInt(), 0) }
            .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
    )
}

@Composable
private fun TrimHandle(modifier: Modifier) {
    Box(
        modifier
            .width(HANDLE_WIDTH)
            .height(TRACK_HEIGHT)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(18.dp)
                .background(Color(0xFF111116), RoundedCornerShape(2.dp))
        )
    }
}

/** "Mute" and "Cover", just left of the start of the video. */
@Composable
private fun StartButtons(scale: TimelineScale, muted: Boolean, onMute: () -> Unit, onCover: () -> Unit) {
    val leftPx = with(LocalDensity.current) { 76.dp.toPx() }
    Column(
        modifier = Modifier
            .offset { IntOffset((scale.xOf(0L) - leftPx).roundToInt(), 0) }
            .width(54.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        StartButton(
            icon = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            label = if (muted) "Unmute" else "Mute",
            onClick = onMute
        )
        StartButton(icon = Icons.Rounded.Image, label = "Cover", onClick = onCover)
    }
}

@Composable
private fun StartButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(VexelColors.SurfaceElevated)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = Color.White, fontSize = 9.sp, maxLines = 1)
    }
}

// ------------------------------------------- music, text, sticker, overlay

@Composable
private fun Lanes(
    viewModel: EditorViewModel,
    project: VideoProject,
    spans: List<TimelineMath.ClipSpan>,
    scale: TimelineScale,
    totalMs: Long,
    selectedTextId: String?,
    selectedStickerId: String?,
    selectedOverlayId: String?,
    onAddAudio: () -> Unit,
    onOpenAudio: () -> Unit,
    onAddText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSpans by rememberUpdatedState(spans)
    val snapTargets: () -> List<Long> = {
        buildList {
            latestSpans.forEach {
                add(it.startMs)
                add(it.endMs)
            }
            add(viewModel.playheadMs.value)
        }
    }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(LANE_GAP)
    ) {
        val music = project.backgroundAudio
        if (music.uriString.isNullOrBlank()) {
            AddLane(scale, totalMs, "+ Add audio", onAddAudio)
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(LANE_HEIGHT)
            ) {
                LaneBar(
                    scale = scale,
                    range = TimelineMath.Range(
                        0L,
                        if (music.durationMs > 0L) min(music.durationMs, totalMs) else totalMs
                    ),
                    color = VexelColors.TrackAudio,
                    icon = Icons.Rounded.MusicNote,
                    label = music.name,
                    selected = false,
                    gesture = Modifier.clickable(onClick = onOpenAudio)
                )
            }
        }

        if (project.textOverlays.isEmpty()) {
            AddLane(scale, totalMs, "+ Add text", onAddText)
        } else {
            TimedLanes(
                viewModel = viewModel,
                items = project.textOverlays.map {
                    LaneItem(it.id, TimelineMath.Range(it.startTimeMs, it.endTimeMs), it.text)
                },
                selectedId = selectedTextId,
                color = VexelColors.TrackText,
                icon = Icons.Rounded.TextFields,
                scale = scale,
                totalMs = totalMs,
                snapTargets = snapTargets,
                onSelect = viewModel::selectText,
                onRetime = viewModel::retimeText
            )
        }

        TimedLanes(
            viewModel = viewModel,
            items = project.stickerOverlays.map {
                LaneItem(it.id, TimelineMath.Range(it.startTimeMs, it.endTimeMs), "${it.emoji} Sticker")
            },
            selectedId = selectedStickerId,
            color = Color(0xFF6B4A16),
            icon = Icons.Rounded.EmojiEmotions,
            scale = scale,
            totalMs = totalMs,
            snapTargets = snapTargets,
            onSelect = viewModel::selectSticker,
            onRetime = viewModel::retimeSticker
        )

        TimedLanes(
            viewModel = viewModel,
            items = project.mediaOverlays.map {
                LaneItem(it.id, TimelineMath.Range(it.startTimeMs, it.endTimeMs), it.name)
            },
            selectedId = selectedOverlayId,
            color = Color(0xFF1F4E5F),
            icon = Icons.Rounded.Layers,
            scale = scale,
            totalMs = totalMs,
            snapTargets = snapTargets,
            onSelect = viewModel::selectOverlay,
            onRetime = viewModel::retimeOverlay
        )
    }
}

@Composable
private fun AddLane(scale: TimelineScale, totalMs: Long, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(LANE_HEIGHT)
    ) {
        Box(
            modifier = Modifier
                .timeSegment(scale, 0L, max(totalMs, 4_000L))
                .clip(RoundedCornerShape(6.dp))
                .background(VexelColors.SurfaceElevated)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(label, color = VexelColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/**
 * All bars of one kind, stacked so that overlapping ones never cover each other.
 * Tap a bar to select it, then drag it to move it or drag an end to resize it.
 */
@Composable
private fun TimedLanes(
    viewModel: EditorViewModel,
    items: List<LaneItem>,
    selectedId: String?,
    color: Color,
    icon: ImageVector,
    scale: TimelineScale,
    totalMs: Long,
    snapTargets: () -> List<Long>,
    onSelect: (String) -> Unit,
    onRetime: (String, TimelineMath.Range) -> Unit
) {
    if (items.isEmpty()) return
    // Rows are frozen while dragging so the bar does not jump away from the finger.
    var frozenLanes by remember { mutableStateOf<Map<String, Int>?>(null) }
    val assigned = TimelineMath.assignLanes(items.map { it.range })
    val laneOf: Map<String, Int> = items.indices.associate { i ->
        items[i].id to (frozenLanes?.get(items[i].id) ?: assigned[i])
    }
    val laneCount = (laneOf.values.maxOrNull() ?: 0) + 1

    val latestItems by rememberUpdatedState(items)
    val latestLanes by rememberUpdatedState(laneOf)
    val latestScale by rememberUpdatedState(scale)
    val latestTotal by rememberUpdatedState(totalMs)

    Box(
        Modifier
            .fillMaxWidth()
            .height(LANE_HEIGHT * laneCount + LANE_GAP * (laneCount - 1))
    ) {
        items.forEach { item ->
            key(item.id) {
                val selected = item.id == selectedId
                val gesture = if (!selected) {
                    Modifier.clickable {
                        onSelect(item.id)
                        // Bring the line into the bar so that the preview shows what was picked.
                        val at = viewModel.playheadMs.value
                        if (at < item.range.startMs || at >= item.range.endMs) viewModel.seekTo(item.range.startMs)
                    }
                } else {
                    Modifier.pointerInput(item.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val origin = latestItems.firstOrNull { it.id == item.id }?.range
                                ?: return@awaitEachGesture
                            val edge = min(18.dp.toPx(), size.width / 3f)
                            val part = when {
                                down.position.x < edge -> BarPart.START
                                down.position.x > size.width - edge -> BarPart.END
                                else -> BarPart.MOVE
                            }
                            val pxPerMs = latestScale.pxPerMs
                            val snapMs = (8.dp.toPx() / pxPerMs).toLong()
                            val targets = snapTargets() + latestItems
                                .filter { it.id != item.id }
                                .flatMap { listOf(it.range.startMs, it.range.endMs) }
                            val total = latestTotal
                            viewModel.setPlaying(false)
                            viewModel.beginGesture()
                            frozenLanes = latestLanes
                            try {
                                var dragPx = 0f
                                var moved = false
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    if (change.isConsumed) break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    dragPx += change.positionChange().x
                                    change.consume()
                                    if (!moved && abs(dragPx) < viewConfiguration.touchSlop) continue
                                    moved = true
                                    val deltaMs = (dragPx / pxPerMs).toLong()
                                    onRetime(
                                        item.id,
                                        when (part) {
                                            BarPart.MOVE ->
                                                TimelineMath.moveRange(origin, deltaMs, total, targets, snapMs)
                                            BarPart.START ->
                                                TimelineMath.resizeStart(origin, deltaMs, targets, snapMs)
                                            BarPart.END ->
                                                TimelineMath.resizeEnd(origin, deltaMs, total, targets, snapMs)
                                        }
                                    )
                                }
                            } finally {
                                frozenLanes = null
                                viewModel.endGesture()
                            }
                        }
                    }
                }
                LaneBar(
                    scale = scale,
                    range = item.range,
                    color = color,
                    icon = icon,
                    label = item.label,
                    selected = selected,
                    gesture = gesture,
                    modifier = Modifier.padding(top = (LANE_HEIGHT + LANE_GAP) * (laneOf[item.id] ?: 0))
                )
            }
        }
    }
}

@Composable
private fun LaneBar(
    scale: TimelineScale,
    range: TimelineMath.Range,
    color: Color,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    gesture: Modifier,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(LANE_HEIGHT)
            .timeSegment(scale, range.startMs, range.endMs)
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .drawWithContent {
                drawContent()
                if (selected) {
                    val grip = Size(6.dp.toPx(), size.height)
                    drawRect(Color.White, topLeft = Offset.Zero, size = grip)
                    drawRect(Color.White, topLeft = Offset(size.width - grip.width, 0f), size = grip)
                    drawRect(Color.White, size = Size(size.width, 1.5.dp.toPx()))
                    drawRect(
                        Color.White,
                        topLeft = Offset(0f, size.height - 1.5.dp.toPx()),
                        size = Size(size.width, 1.5.dp.toPx())
                    )
                }
            }
            .then(gesture)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
