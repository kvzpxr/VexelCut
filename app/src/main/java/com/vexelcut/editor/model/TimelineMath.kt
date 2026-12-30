package com.vexelcut.editor.model

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Every time <-> position rule used by the timeline, the preview and the exporter.
 *
 * "Timeline ms" is time in the finished video. "Source ms" is time inside one
 * original file; the two differ by the clip's trim start and speed. Keeping the
 * rules in one place is what makes "where the line is" equal "where it cuts".
 */
object TimelineMath {

    const val MIN_CLIP_SOURCE_MS = 100L
    const val MAX_IMAGE_MS = 60_000L
    const val MIN_ITEM_MS = 200L

    // ---------------------------------------------------------------- clips

    data class ClipSpan(val index: Int, val clipId: String, val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = endMs - startMs
    }

    fun layout(clips: List<MediaClip>): List<ClipSpan> {
        var cursor = 0L
        return clips.mapIndexed { index, clip ->
            val span = ClipSpan(index, clip.id, cursor, cursor + clip.trimmedDurationMs)
            cursor = span.endMs
            span
        }
    }

    /** The clip under [timelineMs]. A cut belongs to the clip that starts there. */
    fun spanAt(spans: List<ClipSpan>, timelineMs: Long): ClipSpan? =
        spans.firstOrNull { timelineMs < it.endMs } ?: spans.lastOrNull()

    fun safeSpeed(clip: MediaClip): Double = clip.speed.coerceIn(0.25f, 4f).toDouble()

    fun sourceMsAt(clip: MediaClip, localTimelineMs: Long): Long {
        val start = clip.trimStartMs.coerceAtLeast(0L)
        val end = clip.trimEndMs.coerceAtLeast(start)
        return (start + (localTimelineMs * safeSpeed(clip)).roundToLong()).coerceIn(start, end)
    }

    fun localMsAt(clip: MediaClip, sourceMs: Long): Double =
        (sourceMs - clip.trimStartMs).coerceAtLeast(0L) / safeSpeed(clip)

    /** Source position a split at [localTimelineMs] cuts at, or null when a piece would be too small. */
    fun splitPoint(clip: MediaClip, localTimelineMs: Long): Long? {
        val source = clip.trimStartMs + (localTimelineMs * safeSpeed(clip)).roundToLong()
        return source.takeIf {
            it - clip.trimStartMs >= MIN_CLIP_SOURCE_MS && clip.trimEndMs - it >= MIN_CLIP_SOURCE_MS
        }
    }

    // ------------------------------------------------------------- trimming

    data class Trim(
        val trimStartMs: Long,
        val trimEndMs: Long,
        val sourceDurationMs: Long,
        val snapped: Boolean
    )

    /**
     * Drags the LEFT handle by [deltaMs] of timeline time (positive = rightwards,
     * which removes footage). [snapDeltaMs] is the drag that would put the edge
     * exactly on the playhead.
     */
    fun trimStart(clip: MediaClip, deltaMs: Double, snapDeltaMs: Double? = null, snapRangeMs: Double = 0.0): Trim {
        val snapped = snapDeltaMs != null && abs(deltaMs - snapDeltaMs) <= snapRangeMs
        val delta = if (snapped) snapDeltaMs!! else deltaMs
        if (clip.type == MediaType.IMAGE) return imageTrim(clip, clip.trimmedDurationMs - delta, snapped)

        val minSpan = min(MIN_CLIP_SOURCE_MS, clip.trimEndMs - clip.trimStartMs).coerceAtLeast(0L)
        val start = (clip.trimStartMs + (delta * safeSpeed(clip)).roundToLong())
            .coerceIn(0L, (clip.trimEndMs - minSpan).coerceAtLeast(0L))
        return Trim(start, clip.trimEndMs, clip.sourceDurationMs, snapped)
    }

    /** Drags the RIGHT handle by [deltaMs] of timeline time (positive = longer). */
    fun trimEnd(clip: MediaClip, deltaMs: Double, snapDeltaMs: Double? = null, snapRangeMs: Double = 0.0): Trim {
        val snapped = snapDeltaMs != null && abs(deltaMs - snapDeltaMs) <= snapRangeMs
        val delta = if (snapped) snapDeltaMs!! else deltaMs
        if (clip.type == MediaType.IMAGE) return imageTrim(clip, clip.trimmedDurationMs + delta, snapped)

        val minSpan = min(MIN_CLIP_SOURCE_MS, clip.trimEndMs - clip.trimStartMs).coerceAtLeast(0L)
        val lowest = clip.trimStartMs + minSpan
        val highest = max(clip.sourceDurationMs, clip.trimEndMs).coerceAtLeast(lowest)
        val end = (clip.trimEndMs + (delta * safeSpeed(clip)).roundToLong()).coerceIn(lowest, highest)
        return Trim(clip.trimStartMs, end, clip.sourceDurationMs, snapped)
    }

    private fun imageTrim(clip: MediaClip, wantedMs: Double, snapped: Boolean): Trim {
        val current = clip.trimmedDurationMs
        val duration = wantedMs.roundToLong()
            .coerceIn(min(MIN_CLIP_SOURCE_MS, current), max(MAX_IMAGE_MS, current))
        return Trim(0L, duration, duration, snapped)
    }

    fun withTrim(clip: MediaClip, trim: Trim): MediaClip = clip.copy(
        trimStartMs = trim.trimStartMs,
        trimEndMs = trim.trimEndMs,
        sourceDurationMs = trim.sourceDurationMs
    )

    // ------------------------------------------- text / sticker / overlay bars

    data class Range(val startMs: Long, val endMs: Long)

    private fun nearest(value: Long, targets: List<Long>, rangeMs: Long): Long? =
        targets.filter { abs(it - value) <= rangeMs }.minByOrNull { abs(it - value) }

    fun moveRange(range: Range, deltaMs: Long, totalMs: Long, snapTargets: List<Long>, snapRangeMs: Long): Range {
        val length = range.endMs - range.startMs
        val highest = (max(totalMs, range.endMs) - length).coerceAtLeast(0L)
        var start = (range.startMs + deltaMs).coerceIn(0L, highest)
        val byStart = nearest(start, snapTargets, snapRangeMs)?.let { it - start }
        val byEnd = nearest(start + length, snapTargets, snapRangeMs)?.let { it - (start + length) }
        val shift = listOfNotNull(byStart, byEnd).minByOrNull { abs(it) }
        if (shift != null) start = (start + shift).coerceIn(0L, highest)
        return Range(start, start + length)
    }

    fun resizeStart(range: Range, deltaMs: Long, snapTargets: List<Long>, snapRangeMs: Long): Range {
        val minLength = min(MIN_ITEM_MS, range.endMs - range.startMs).coerceAtLeast(0L)
        val wanted = range.startMs + deltaMs
        val start = (nearest(wanted, snapTargets, snapRangeMs) ?: wanted)
            .coerceIn(0L, (range.endMs - minLength).coerceAtLeast(0L))
        return Range(start, range.endMs)
    }

    fun resizeEnd(range: Range, deltaMs: Long, totalMs: Long, snapTargets: List<Long>, snapRangeMs: Long): Range {
        val minLength = min(MIN_ITEM_MS, range.endMs - range.startMs).coerceAtLeast(0L)
        val wanted = range.endMs + deltaMs
        val lowest = range.startMs + minLength
        val end = (nearest(wanted, snapTargets, snapRangeMs) ?: wanted)
            .coerceIn(lowest, max(totalMs, range.endMs).coerceAtLeast(lowest))
        return Range(range.startMs, end)
    }

    /** Puts overlapping bars on separate rows. Returns the row of each input range. */
    fun assignLanes(ranges: List<Range>): IntArray {
        val lanes = IntArray(ranges.size)
        val laneEnds = mutableListOf<Long>()
        ranges.indices.sortedBy { ranges[it].startMs }.forEach { i ->
            val free = laneEnds.indexOfFirst { it <= ranges[i].startMs }
            if (free < 0) {
                lanes[i] = laneEnds.size
                laneEnds.add(ranges[i].endMs)
            } else {
                lanes[i] = free
                laneEnds[free] = ranges[i].endMs
            }
        }
        return lanes
    }

    // --------------------------------------------------- scrolling and ruler

    /** New playhead position after the timeline is dragged by [dragPx] (positive = forward in time). */
    fun scrub(positionMs: Double, dragPx: Float, pxPerMs: Float, totalMs: Long): Double =
        (positionMs + dragPx / pxPerMs).coerceIn(0.0, totalMs.coerceAtLeast(0L).toDouble())

    private val rulerSteps = longArrayOf(
        1_000, 2_000, 3_000, 5_000, 10_000, 15_000, 30_000, 60_000, 120_000, 300_000, 600_000
    )

    fun rulerStepMs(pxPerMs: Float, minSpacingPx: Float): Long =
        rulerSteps.firstOrNull { it * pxPerMs >= minSpacingPx } ?: rulerSteps.last()

    fun formatRuler(ms: Long): String {
        val seconds = ms / 1000L
        return "${two(seconds / 60L)}:${two(seconds % 60L)}"
    }

    /** mm:ss.t - tenths stay visible at any length so a cut point can be read exactly. */
    fun formatPrecise(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return "${formatRuler(safe)}.${(safe % 1000L) / 100L}"
    }

    private fun two(value: Long): String = if (value < 10) "0$value" else value.toString()

    // ----------------------------------------------------------- film strip

    /** Indices of the fixed-width film-strip tiles of a clip that are on screen. */
    fun visibleTiles(clipLeftPx: Float, clipWidthPx: Float, tilePx: Float, viewportPx: Float): IntRange {
        if (clipWidthPx <= 0f || tilePx <= 0f) return IntRange.EMPTY
        val from = max(0f, -clipLeftPx)
        val to = min(clipWidthPx, viewportPx - clipLeftPx)
        if (to <= from) return IntRange.EMPTY
        return floor(from / tilePx).toInt()..(ceil(to / tilePx).toInt() - 1)
    }

    private val frameSteps = longArrayOf(10_000, 5_000, 2_000, 1_000, 500, 250, 100)

    /** Source time pictured on a tile, rounded so that pinch-zooming does not reload every frame. */
    fun tileSourceMs(clip: MediaClip, tileIndex: Int, tilePx: Float, pxPerMs: Float): Long {
        val tileSpanMs = tilePx / pxPerMs
        val source = sourceMsAt(clip, ((tileIndex + 0.5f) * tileSpanMs).roundToLong())
        val step = frameSteps.firstOrNull { it <= tileSpanMs * safeSpeed(clip) } ?: frameSteps.last()
        return (source / step * step).coerceAtLeast(clip.trimStartMs)
    }

    // ---------------------------------------------------------- transitions

    enum class Veil { NONE, BACKGROUND, BLACK, WHITE }

    /** How a transition looks at one instant. The preview and the export both draw exactly this. */
    data class TransitionLook(
        val videoScale: Float = 1f,
        /** Sideways shift of the video as a fraction of the frame width. */
        val videoShift: Float = 0f,
        val veil: Veil = Veil.NONE,
        val veilAlpha: Float = 0f,
        /** A dark wipe covers the frame from this fraction of the width to the right edge. */
        val wipeFrom: Float = 1f
    )

    fun transitionLook(clips: List<MediaClip>, span: ClipSpan, timelineMs: Long): TransitionLook {
        val outgoing = clips.getOrNull(span.index)?.transitionAfter
        if (outgoing != null && span.index < clips.lastIndex && outgoing.type != TransitionType.NONE) {
            val remaining = span.endMs - timelineMs
            if (remaining in 0L..outgoing.durationMs) {
                val p = 1f - remaining.toFloat() / outgoing.durationMs.coerceAtLeast(1L)
                return look(outgoing.type, p.coerceIn(0f, 1f), leaving = true)
            }
        }
        val incoming = clips.getOrNull(span.index - 1)?.transitionAfter
        if (incoming != null && incoming.type != TransitionType.NONE) {
            val elapsed = timelineMs - span.startMs
            if (elapsed in 0L..incoming.durationMs) {
                val p = elapsed.toFloat() / incoming.durationMs.coerceAtLeast(1L)
                return look(incoming.type, p.coerceIn(0f, 1f), leaving = false)
            }
        }
        return TransitionLook()
    }

    private fun look(type: TransitionType, p: Float, leaving: Boolean): TransitionLook {
        // "amount" is 0 away from the cut and 1 right on it.
        val amount = if (leaving) p else 1f - p
        return when (type) {
            TransitionType.NONE -> TransitionLook()
            TransitionType.CROSSFADE -> TransitionLook(veil = Veil.BACKGROUND, veilAlpha = amount * 0.8f)
            TransitionType.FADE_BLACK -> TransitionLook(veil = Veil.BLACK, veilAlpha = amount)
            TransitionType.FLASH_WHITE -> TransitionLook(veil = Veil.WHITE, veilAlpha = amount * 0.9f)
            TransitionType.ZOOM_IN -> TransitionLook(videoScale = 1f + amount * 0.35f)
            TransitionType.SLIDE_LEFT -> TransitionLook(videoShift = (if (leaving) -amount else amount) * 0.7f)
            TransitionType.SLIDE_RIGHT -> TransitionLook(videoShift = (if (leaving) amount else -amount) * 0.7f)
            TransitionType.WIPE_LEFT -> TransitionLook(wipeFrom = if (leaving) 1f - p else p)
        }
    }
}
