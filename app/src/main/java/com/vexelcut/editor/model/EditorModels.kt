package com.vexelcut.editor.model

import androidx.compose.ui.graphics.Color
import java.util.UUID

enum class MediaType {
    VIDEO, IMAGE
}

enum class ProjectMode {
    IMAGE_EDIT,
    VIDEO_CREATION
}

enum class AspectRatioPreset(val label: String, val ratio: Float, val width: Int, val height: Int) {
    PORTRAIT_9_16("9:16", 9f / 16f, 1080, 1920),
    LANDSCAPE_16_9("16:9", 16f / 9f, 1920, 1080),
    SQUARE_1_1("1:1", 1f, 1080, 1080),
    PORTRAIT_4_5("4:5", 4f / 5f, 1080, 1350)
}

enum class TransitionType(val label: String) {
    NONE("None"),
    CROSSFADE("Dissolve"),
    FADE_BLACK("Fade Black"),
    FLASH_WHITE("Flash"),
    SLIDE_LEFT("Slide Left"),
    SLIDE_RIGHT("Slide Right"),
    ZOOM_IN("Zoom In"),
    WIPE_LEFT("Wipe")
}

data class TransitionConfig(
    val type: TransitionType = TransitionType.NONE,
    val durationMs: Long = 500L
)

enum class FilterPreset(val label: String, val previewColor: Color) {
    ORIGINAL("Original", Color(0xFF8892A0)),
    VIVID("Vivid", Color(0xFFFF6B6B)),
    WARM("Warm", Color(0xFFFFB74D)),
    COOL("Cool", Color(0xFF4FC3F7)),
    CINEMATIC("Cinema", Color(0xFF26A69A)),
    VINTAGE("Vintage", Color(0xFFD4A373)),
    SUNSET("Sunset", Color(0xFFFF7043)),
    MOODY("Moody", Color(0xFF5C6BC0)),
    BW("B&W", Color(0xFFBDBDBD)),
    NOIR("Noir", Color(0xFF424242))
}

data class ColorAdjustments(
    val brightness: Float = 0f,     // -1f .. 1f
    val contrast: Float = 1f,       // 0.2f .. 2f
    val saturation: Float = 1f,     // 0f .. 2f
    val temperature: Float = 0f,    // -1f (cool) .. 1f (warm)
    val tint: Float = 0f,           // -1f (green) .. 1f (magenta)
    val exposure: Float = 0f,       // -1f .. 1f
    val highlights: Float = 0f,     // -1f .. 1f
    val shadows: Float = 0f,        // -1f .. 1f
    val fade: Float = 0f,           // 0f .. 1f
    val vignette: Float = 0f,       // 0f .. 1f
    val sharpness: Float = 0f,      // 0f .. 1f
    val filterPreset: FilterPreset = FilterPreset.ORIGINAL,
    val filterIntensity: Float = 1f // 0f .. 1f
) {
    val isDefault: Boolean
        get() = brightness == 0f &&
            contrast == 1f &&
            saturation == 1f &&
            temperature == 0f &&
            tint == 0f &&
            exposure == 0f &&
            highlights == 0f &&
            shadows == 0f &&
            fade == 0f &&
            vignette == 0f &&
            sharpness == 0f &&
            filterPreset == FilterPreset.ORIGINAL
}

enum class VideoEffectPreset(
    val label: String,
    val previewColor: Color,
    val overlayArgb: Long = 0x00000000,
    val glowAlpha: Float = 0f,
    val vignetteBoost: Float = 0f
) {
    NONE("None", Color(0xFF8892A0)),
    GLOW("Glow", Color(0xFFFFD54F), overlayArgb = 0x33FFE082, glowAlpha = 0.28f),
    DREAMY("Dreamy", Color(0xFFF48FB1), overlayArgb = 0x2DF48FB1, glowAlpha = 0.22f),
    WARM_FADE("Warm Fade", Color(0xFFFF8A65), overlayArgb = 0x30FFAB91, vignetteBoost = 0.25f),
    COOL_MIST("Cool Mist", Color(0xFF4FC3F7), overlayArgb = 0x2C4FC3F7, glowAlpha = 0.16f),
    SEPIA("Sepia", Color(0xFFB08968), overlayArgb = 0x48A17347, vignetteBoost = 0.35f),
    CYBER("Cyber", Color(0xFF7C4DFF), overlayArgb = 0x2F7C4DFF, vignetteBoost = 0.30f),
    FILM_NOIR("Noir Edge", Color(0xFF424242), overlayArgb = 0x36000000, vignetteBoost = 0.65f),
    SUNBURST("Sunburst", Color(0xFFFFB74D), overlayArgb = 0x35FFA726, glowAlpha = 0.32f),
    SOFT_PASTEL("Pastel", Color(0xFF80CBC4), overlayArgb = 0x2EFFFFFF, glowAlpha = 0.18f)
}

enum class CanvasBackgroundMode(val label: String) {
    CROP_FILL("Crop Fill"),
    FIT_BG("Fit + BG")
}

enum class CanvasBackgroundPreset(
    val label: String,
    val startArgb: Long,
    val endArgb: Long = startArgb
) {
    BLACK("Black", 0xFF000000),
    WHITE("White", 0xFFFFFFFF),
    CHARCOAL("Dark", 0xFF1A1D26),
    CREAM("Cream", 0xFFF7F1E3),
    NAVY("Navy", 0xFF0F1B33),
    CORAL("Coral", 0xFFFF5E78),
    MIDNIGHT("Midnight", 0xFF0F2027, 0xFF2C5364),
    SUNSET("Sunset", 0xFFFF512F, 0xFFDD2476),
    OCEAN("Ocean", 0xFF2193B0, 0xFF6DD5ED),
    AURORA("Aurora", 0xFF4776E6, 0xFF8E54E9)
}

data class CanvasBackgroundConfig(
    val mode: CanvasBackgroundMode = CanvasBackgroundMode.CROP_FILL,
    val preset: CanvasBackgroundPreset = CanvasBackgroundPreset.BLACK
)

data class StickerOverlay(
    val id: String = UUID.randomUUID().toString(),
    val emoji: String = "🔥",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 5000L,
    val xFraction: Float = 0.5f,
    val yFraction: Float = 0.45f,
    val sizeSp: Float = 44f,
    val opacity: Float = 1f,
    val rotationDegrees: Float = 0f
)

data class MediaClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val type: MediaType,
    val name: String = "Clip",
    val sourceDurationMs: Long = if (type == MediaType.IMAGE) 3000L else 5000L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val rotationDegrees: Int = 0,
    val adjustments: ColorAdjustments = ColorAdjustments(),
    val effectPreset: VideoEffectPreset = VideoEffectPreset.NONE,
    val effectIntensity: Float = 0.7f,
    val transitionAfter: TransitionConfig = TransitionConfig()
) {
    val trimmedDurationMs: Long
        get() = ((trimEndMs - trimStartMs).coerceAtLeast(TimelineMath.MIN_CLIP_SOURCE_MS) /
            speed.coerceIn(0.25f, 4f)).toLong()
}

enum class TextStylePreset(
    val label: String,
    val textColor: Long,
    val backgroundColor: Long,
    val hasBackground: Boolean,
    val hasStroke: Boolean,
    val isBold: Boolean
) {
    CLASSIC("Classic", 0xFFFFFFFF, 0x00000000, false, true, false),
    CAPTION_BOX("Subtitle", 0xFFFFFFFF, 0xB8000000, true, false, false),
    YELLOW_POP("Impact", 0xFFFFEB3B, 0x00000000, false, true, true),
    NEON_CYAN("Neon", 0xFF00E5FF, 0x55001E24, true, true, true),
    CORAL_BADGE("Badge", 0xFFFFFFFF, 0xEEFF2E63, true, false, true),
    CLEAN_DARK("Minimal", 0xFF111116, 0xEEFFFFFF, true, false, true)
}

data class TextOverlay(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "Tap to edit text",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 3000L,
    val xFraction: Float = 0.5f,    // 0..1 relative to preview width
    val yFraction: Float = 0.78f,   // 0..1 relative to preview height
    val fontSizeSp: Float = 24f,
    val colorArgb: Long = 0xFFFFFFFF,
    val backgroundColorArgb: Long = 0xB8000000,
    val hasBackground: Boolean = false,
    val hasStroke: Boolean = true,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val rotationDegrees: Float = 0f,
    val preset: TextStylePreset = TextStylePreset.CLASSIC
)

/**
 * Picture-in-Picture overlay: lets the user place another image or video
 * on top of the main video or image canvas.
 */
data class MediaOverlay(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val type: MediaType,
    val name: String = "Overlay",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 5000L,
    val xFraction: Float = 0.5f,
    val yFraction: Float = 0.5f,
    val scaleFraction: Float = 0.42f,   // width relative to preview width (0.12 .. 1.0)
    val opacity: Float = 1f,            // 0.1 .. 1.0
    val rotationDegrees: Float = 0f,
    val isMuted: Boolean = true
)

enum class WatermarkMaskType(val label: String) {
    BLUR("Blur"),
    PATCH_DARK("Dark Patch"),
    PATCH_LIGHT("Light Patch"),
    DEFAULT_ICON("Icon"),
    CUSTOM_PIC("Custom Pic")
}

enum class DefaultCoverIcon(val label: String, val glyph: String, val accentArgb: Long) {
    VEXEL("Vexel", "V", 0xFF00E5FF),
    SPARK("Spark", "✦", 0xFFFFEB3B),
    STAR("Star", "★", 0xFFFFB74D),
    HEART("Heart", "♥", 0xFFFF2E63),
    CHECK("Check", "✓", 0xFF2EE59D),
    CROWN("Crown", "♛", 0xFFFFD54F)
}

/**
 * Covers/removes a watermark region with a draggable blur box, soft solid patch,
 * built-in default icon badge, or user-chosen custom picture.
 */
data class WatermarkMask(
    val id: String = UUID.randomUUID().toString(),
    val type: WatermarkMaskType = WatermarkMaskType.BLUR,
    val xFraction: Float = 0.80f,       // default bottom-right where watermarks usually sit
    val yFraction: Float = 0.90f,
    val widthFraction: Float = 0.28f,   // 0.08 .. 0.85
    val heightFraction: Float = 0.09f,  // 0.04 .. 0.60
    val cornerRadiusDp: Float = 10f,
    val opacity: Float = 0.96f,
    val scale: Float = 1f,              // uniform scale (0.25 .. 2.5) for CUSTOM_PIC (keeps aspect ratio locked)
    val defaultIcon: DefaultCoverIcon = DefaultCoverIcon.VEXEL,
    val customImageUri: String? = null
)

enum class RemovalFillMode(val label: String, val hint: String) {
    AUTO("Auto Smart", "Recovers underneath color if transparent, or fills with nearby colors"),
    TRANSPARENT_UNDERNEATH("Underneath", "Unmixes translucent icons/watermarks to reveal color underneath"),
    NEARBY_COLOR("Nearby Fill", "Fills solid icons/objects seamlessly using nearby colors & texture")
}

enum class HighlightInputMode(val label: String) {
    BRUSH("Brush"),
    BOX("Box")
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

data class RemovalStroke(
    val points: List<NormalizedPoint> = emptyList(),
    val isBox: Boolean = false,
    val brushRadiusFraction: Float = 0.032f
)

/**
 * Represents a user-highlighted icon/object removal region (via freehand brush strokes
 * or box highlights) that reconstructs the area from underneath transparent color or nearby pixels.
 */
data class IconRemovalRegion(
    val id: String = UUID.randomUUID().toString(),
    val strokes: List<RemovalStroke> = emptyList(),
    val fillMode: RemovalFillMode = RemovalFillMode.AUTO,
    val clipId: String? = null,
    val applyToAllClips: Boolean = false
)

data class ImportProgress(
    val current: Int,
    val total: Int,
    val label: String
) {
    val fraction: Float
        get() = if (total > 0) (current.toFloat() / total).coerceIn(0f, 1f) else 0f
}

data class CoverConfig(
    val useCustomImage: Boolean = false,
    val customImageUri: String? = null,
    val frameTimeMs: Long = 0L,
    val title: String = "",
    val subtitle: String = "",
    val titleColorArgb: Long = 0xFFFFFFFF,
    val badgeColorArgb: Long = 0xFF00E5FF,
    val savedCoverPath: String? = null
)

data class AudioTrackConfig(
    val uriString: String? = null,
    val name: String = "",
    val volume: Float = 0.6f,
    val durationMs: Long = 0L
)

data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "New Project",
    val mode: ProjectMode = ProjectMode.VIDEO_CREATION,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.PORTRAIT_9_16,
    val canvasBackground: CanvasBackgroundConfig = CanvasBackgroundConfig(),
    val clips: List<MediaClip> = emptyList(),
    val textOverlays: List<TextOverlay> = emptyList(),
    val stickerOverlays: List<StickerOverlay> = emptyList(),
    val mediaOverlays: List<MediaOverlay> = emptyList(),
    val watermarkMasks: List<WatermarkMask> = emptyList(),
    val iconRemovals: List<IconRemovalRegion> = emptyList(),
    val cover: CoverConfig = CoverConfig(),
    val backgroundAudio: AudioTrackConfig = AudioTrackConfig()
) {
    val totalDurationMs: Long
        get() = clips.sumOf { it.trimmedDurationMs }

    fun activeRemovalsForClip(targetClipId: String?): List<IconRemovalRegion> {
        if (iconRemovals.isEmpty()) return emptyList()
        return iconRemovals.filter { region ->
            region.applyToAllClips || region.clipId == null || targetClipId == null || region.clipId == targetClipId
        }
    }

    fun clipAtTimelinePosition(positionMs: Long): ClipPlaybackInfo? {
        val spans = TimelineMath.layout(clips)
        val clamped = positionMs.coerceIn(0L, totalDurationMs.coerceAtLeast(1L))
        val span = TimelineMath.spanAt(spans, clamped) ?: return null
        val clip = clips[span.index]
        val localMs = (clamped - span.startMs).coerceIn(0L, span.durationMs)
        return ClipPlaybackInfo(
            index = span.index,
            clip = clip,
            timelineStartMs = span.startMs,
            timelineEndMs = span.endMs,
            localPositionMs = localMs,
            sourcePositionMs = TimelineMath.sourceMsAt(clip, localMs)
        )
    }
}

data class ClipPlaybackInfo(
    val index: Int,
    val clip: MediaClip,
    val timelineStartMs: Long,
    val timelineEndMs: Long,
    val localPositionMs: Long,
    val sourcePositionMs: Long
)

enum class EditorTool(val label: String) {
    EDIT("Edit"),
    SPLIT("Split"),
    REMOVE("Remove"),
    STICKER("Stickers"),
    EFFECT("Effects"),
    BACKGROUND("BG"),
    OVERLAY("Overlay"),
    WATERMARK("Watermark"),
    ADJUST("Adjust"),
    FILTER("Filters"),
    TEXT("Text"),
    TRANSITION("Transitions"),
    COVER("Cover"),
    RATIO("Ratio"),
    AUDIO("Audio"),
    SPEED("Speed"),
    VOLUME("Volume"),
    DURATION("Duration")
}

sealed class ExportState {
    data object Idle : ExportState()
    data class Running(val progress: Float, val message: String) : ExportState()
    data class Success(val videoPath: String, val coverPath: String?) : ExportState()
    data class Error(val message: String) : ExportState()
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val tenths = (ms.coerceAtLeast(0L) % 1000L) / 100L
    return if (mins > 0) {
        String.format("%d:%02d", mins, secs)
    } else {
        String.format("0:%02d.%d", secs, tenths)
    }
}

fun formatClockMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format("%02d:%02d", mins, secs)
}
