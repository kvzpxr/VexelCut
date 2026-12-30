package com.vexelcut.editor.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.vexelcut.editor.model.CanvasBackgroundConfig
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.CoverConfig
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaOverlay
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.StickerOverlay
import com.vexelcut.editor.model.TextOverlay
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.VideoEffectPreset
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.WatermarkMask
import com.vexelcut.editor.model.WatermarkMaskType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object MediaUtils {

    suspend fun inspectMediaUri(context: Context, uri: Uri): MediaClip = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: ""
        val name = queryDisplayName(context, uri) ?: "Media"
        val lowerName = name.lowercase()
        val isVideo = mime.startsWith("video/") ||
            lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") ||
            lowerName.endsWith(".mkv") || lowerName.endsWith(".webm") ||
            lowerName.endsWith(".3gp") || lowerName.endsWith(".avi")

        // ALWAYS cache content:// URIs locally (Synology Drive, Google Drive, Photo Picker, etc.).
        // Remote DocumentsProviders accept takePersistableUriPermission() but do NOT support fast
        // random seeks for ExoPlayer / Coil / MediaMetadataRetriever — copying locally makes playback,
        // filmstrip thumbnails, scrubbing, and export instantaneous and offline-safe!
        val resolvedUriString = if (uri.scheme == "content") {
            copyUriToLocalMedia(context, uri, isVideo) ?: uri.toString()
        } else {
            uri.toString()
        }

        val resolvedUri = Uri.parse(resolvedUriString)
        val durationMs = if (isVideo) {
            extractVideoDurationMs(context, resolvedUri) ?: 5000L
        } else {
            3000L
        }

        MediaClip(
            uriString = resolvedUriString,
            type = if (isVideo) MediaType.VIDEO else MediaType.IMAGE,
            name = name,
            sourceDurationMs = durationMs.coerceAtLeast(500L),
            trimStartMs = 0L,
            trimEndMs = durationMs.coerceAtLeast(500L)
        )
    }

    private fun copyUriToLocalMedia(context: Context, uri: Uri, isVideo: Boolean): String? {
        return runCatching {
            val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
            val ext = if (isVideo) "mp4" else "jpg"
            val dest = File(mediaDir, "clip_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return null
            if (dest.exists() && dest.length() > 0L) Uri.fromFile(dest).toString() else null
        }.getOrNull()
    }

    /** Copies picked music into app storage so that it still plays and exports after a restart. */
    suspend fun importAudio(context: Context, uri: Uri): Uri = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") return@withContext uri
        runCatching {
            val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
            val dest = File(mediaDir, "music_${System.currentTimeMillis()}.audio")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
            }
            if (dest.exists() && dest.length() > 0L) Uri.fromFile(dest) else uri
        }.getOrDefault(uri)
    }

    suspend fun extractAudioDurationMs(context: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        extractVideoDurationMs(context, uri) ?: 30_000L
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun extractVideoDurationMs(context: Context, uri: Uri): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractFrameBitmap(
        context: Context,
        clip: MediaClip,
        sourceTimeMs: Long
    ): Bitmap? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(clip.uriString)
        if (clip.type == MediaType.IMAGE) return@withContext decodeImageUpright(context, uri)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(
                sourceTimeMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Renders a finalized Cover JPEG (with optional title, subtitle, badge, and clip color filter)
     * and saves it into cacheDir/covers/.
     */
    suspend fun renderAndSaveCover(
        context: Context,
        project: VideoProject,
        cover: CoverConfig
    ): String? = withContext(Dispatchers.IO) {
        val loadedBitmap: Bitmap? = if (cover.useCustomImage && !cover.customImageUri.isNullOrBlank()) {
            decodeImageUpright(context, Uri.parse(cover.customImageUri))
        } else {
            val info = project.clipAtTimelinePosition(cover.frameTimeMs)
            info?.let { extractFrameBitmap(context, it.clip, it.sourcePositionMs) }
        }
        val baseBitmap = loadedBitmap ?: return@withContext null

        val targetW = project.aspectRatio.width
        val targetH = project.aspectRatio.height
        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // Draw center-cropped base image with active icon removals & clip color adjustments
        val info = if (!cover.useCustomImage) project.clipAtTimelinePosition(cover.frameTimeMs) else null
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (info != null && !info.clip.adjustments.isDefault) {
            paint.colorFilter = ColorMatrixColorFilter(
                ColorFilterEngine.toAndroidColorMatrix(info.clip.adjustments)
            )
        }

        val coverRemovals = if (info != null) project.activeRemovalsForClip(info.clip.id) else emptyList()
        val preparedBase = IconRemoverEngine.applyRemovalsToCroppedBitmap(
            source = baseBitmap,
            targetW = targetW,
            targetH = targetH,
            regions = coverRemovals
        )
        canvas.drawBitmap(preparedBase, 0f, 0f, paint)
        preparedBase.recycle()

        // Draw subtle bottom gradient when cover title or subtitle is present
        if (cover.title.isNotBlank() || cover.subtitle.isNotBlank()) {
            val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, targetH * 0.45f, 0f, targetH.toFloat(),
                    Color.TRANSPARENT, Color.argb(190, 0, 0, 0),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, targetH * 0.45f, targetW.toFloat(), targetH.toFloat(), gradientPaint)
        }

        if (cover.title.isNotBlank()) {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cover.titleColorArgb.toInt()
                textSize = targetW * 0.088f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                setShadowLayer(12f, 0f, 4f, Color.argb(200, 0, 0, 0))
            }
            val titleY = targetH * 0.78f
            canvas.drawText(cover.title, targetW / 2f, titleY, titlePaint)
        }

        if (cover.subtitle.isNotBlank()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = targetW * 0.042f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val subText = cover.subtitle
            val textW = subPaint.measureText(subText)
            val padX = 28f
            val padY = 14f
            val cx = targetW / 2f
            val cy = targetH * 0.85f
            val badgeRect = RectF(cx - textW / 2f - padX, cy - subPaint.textSize - padY / 2f, cx + textW / 2f + padX, cy + padY)
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cover.badgeColorArgb.toInt()
            }
            canvas.drawRoundRect(badgeRect, 20f, 20f, badgePaint)
            canvas.drawText(subText, cx, cy, subPaint)
        }

        val coversDir = File(context.cacheDir, "covers").apply { mkdirs() }
        val file = File(coversDir, "cover_${project.id}.jpg")
        FileOutputStream(file).use { out ->
            output.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        output.recycle()
        file.absolutePath
    }

    /**
     * Exports a single edited image (with color grading, rotation, vignette, aspect ratio,
     * and text overlays) directly to Pictures/VexelCut.
     */
    suspend fun exportEditedImage(
        context: Context,
        project: VideoProject
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clip = project.clips.firstOrNull()
                ?: throw IllegalArgumentException("No image loaded.")
            val rawBitmap = extractFrameBitmap(context, clip, 0L)
                ?: throw IllegalStateException("Could not load image.")

            val rotated = if (clip.rotationDegrees != 0) {
                val m = Matrix().apply { postRotate(clip.rotationDegrees.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, m, true)
            } else rawBitmap

            val targetW = project.aspectRatio.width
            val targetH = project.aspectRatio.height
            val outBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBitmap)

            drawCanvasBackgroundOnCanvas(canvas, targetW, targetH, project.canvasBackground)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (!clip.adjustments.isDefault) {
                paint.colorFilter = ColorMatrixColorFilter(
                    ColorFilterEngine.toAndroidColorMatrix(clip.adjustments)
                )
            }
            val activeRemovals = project.activeRemovalsForClip(clip.id)
            if (project.canvasBackground.mode == CanvasBackgroundMode.FIT_BG) {
                val fitScale = minOf(targetW.toFloat() / rotated.width, targetH.toFloat() / rotated.height)
                val drawW = rotated.width * fitScale
                val drawH = rotated.height * fitScale
                val cleaned = IconRemoverEngine.applyRemovalsToCroppedBitmap(
                    source = rotated,
                    targetW = drawW.toInt().coerceAtLeast(4),
                    targetH = drawH.toInt().coerceAtLeast(4),
                    regions = activeRemovals
                )
                canvas.drawBitmap(
                    cleaned, null,
                    RectF((targetW - drawW) / 2f, (targetH - drawH) / 2f, (targetW + drawW) / 2f, (targetH + drawH) / 2f),
                    paint
                )
                cleaned.recycle()
            } else {
                val cleanedBase = IconRemoverEngine.applyRemovalsToCroppedBitmap(
                    source = rotated,
                    targetW = targetW,
                    targetH = targetH,
                    regions = activeRemovals
                )
                canvas.drawBitmap(cleanedBase, 0f, 0f, paint)
                cleanedBase.recycle()
            }
            if (rotated !== rawBitmap) rotated.recycle()
            rawBitmap.recycle()

            drawVideoEffectOnCanvas(canvas, targetW, targetH, clip.effectPreset, clip.effectIntensity)
            drawVignetteOnCanvas(
                canvas, targetW, targetH,
                ColorFilterEngine.resolveEffectiveAdjustments(clip.adjustments).vignette
            )

            // Draw media overlays (images or first frame of video overlays)
            drawOverlayPictures(context, canvas, targetW, targetH, project.mediaOverlays, atMs = null)

            // Draw watermark removal / icon cover masks
            drawWatermarkMasksOnCanvas(context, canvas, targetW, targetH, project.watermarkMasks)

            // Draw emoji / symbol stickers
            drawStickersOnCanvas(canvas, targetW, targetH, project.stickerOverlays)

            // Draw text overlays
            drawTextOverlaysOnCanvas(canvas, targetW, targetH, project.textOverlays)

            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "VexelCut" }
            val tempFile = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(tempFile).use { out -> outBitmap.compress(Bitmap.CompressFormat.JPEG, 94, out) }
            outBitmap.recycle()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${safeName}_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/VexelCut")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(tempFile).use { inp -> inp.copyTo(out) }
                    }
                    return@runCatching uri.toString()
                }
            }
            tempFile.absolutePath
        }
    }

    /**
     * Captures the current frame at [playheadMs] (with color grading, icon removal,
     * and video effect applied) and saves it to Pictures/VexelCut.
     */
    suspend fun extractAndSaveFrameSnapshot(
        context: Context,
        project: VideoProject,
        playheadMs: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val info = project.clipAtTimelinePosition(playheadMs)
                ?: throw IllegalArgumentException("No clip at current position.")
            val rawBitmap = extractFrameBitmap(context, info.clip, info.sourcePositionMs)
                ?: throw IllegalStateException("Could not capture frame.")
            val rotated = if (info.clip.rotationDegrees != 0) {
                val m = Matrix().apply { postRotate(info.clip.rotationDegrees.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, m, true)
            } else rawBitmap

            val targetW = project.aspectRatio.width
            val targetH = project.aspectRatio.height
            val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            drawCanvasBackgroundOnCanvas(canvas, targetW, targetH, project.canvasBackground)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (!info.clip.adjustments.isDefault) {
                paint.colorFilter = ColorMatrixColorFilter(
                    ColorFilterEngine.toAndroidColorMatrix(info.clip.adjustments)
                )
            }
            val fit = project.canvasBackground.mode == CanvasBackgroundMode.FIT_BG
            val scale = if (fit) minOf(targetW.toFloat() / rotated.width, targetH.toFloat() / rotated.height) else 0f
            val frameW = if (fit) (rotated.width * scale).toInt().coerceAtLeast(4) else targetW
            val frameH = if (fit) (rotated.height * scale).toInt().coerceAtLeast(4) else targetH
            val cleaned = IconRemoverEngine.applyRemovalsToCroppedBitmap(
                source = rotated,
                targetW = frameW,
                targetH = frameH,
                regions = project.activeRemovalsForClip(info.clip.id)
            )
            canvas.drawBitmap(cleaned, (targetW - frameW) / 2f, (targetH - frameH) / 2f, paint)
            cleaned.recycle()
            if (rotated !== rawBitmap) rotated.recycle()
            rawBitmap.recycle()

            drawVideoEffectOnCanvas(canvas, targetW, targetH, info.clip.effectPreset, info.clip.effectIntensity)
            drawVignetteOnCanvas(
                canvas, targetW, targetH,
                ColorFilterEngine.resolveEffectiveAdjustments(info.clip.adjustments).vignette
            )
            val total = project.totalDurationMs
            drawOverlayPictures(context, canvas, targetW, targetH, project.mediaOverlays, atMs = playheadMs)
            drawWatermarkMasksOnCanvas(context, canvas, targetW, targetH, project.watermarkMasks)
            drawStickersOnCanvas(
                canvas, targetW, targetH,
                project.stickerOverlays.filter { isShownAt(playheadMs, it.startTimeMs, it.endTimeMs, total) }
            )
            drawTextOverlaysOnCanvas(
                canvas, targetW, targetH,
                project.textOverlays.filter { isShownAt(playheadMs, it.startTimeMs, it.endTimeMs, total) }
            )

            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "VexelCut" }
            val tempFile = File(exportsDir, "${safeName}_frame_${System.currentTimeMillis()}.jpg")
            FileOutputStream(tempFile).use { outStream -> out.compress(Bitmap.CompressFormat.JPEG, 95, outStream) }
            out.recycle()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${safeName}_frame_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/VexelCut")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { outStream ->
                        FileInputStream(tempFile).use { inp -> inp.copyTo(outStream) }
                    }
                    return@runCatching uri.toString()
                }
            }
            tempFile.absolutePath
        }
    }

    fun drawCanvasBackgroundOnCanvas(
        canvas: Canvas,
        width: Int,
        height: Int,
        bg: CanvasBackgroundConfig,
        opacity: Float = 1f
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (bg.preset.startArgb == bg.preset.endArgb) {
            p.color = bg.preset.startArgb.toInt()
        } else {
            p.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                bg.preset.startArgb.toInt(), bg.preset.endArgb.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        p.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
    }

    fun drawVideoEffectOnCanvas(
        canvas: Canvas,
        width: Int,
        height: Int,
        effect: VideoEffectPreset,
        intensity: Float
    ) {
        if (effect == VideoEffectPreset.NONE) return
        val k = intensity.coerceIn(0f, 1f)
        if (k <= 0.01f) return
        if (effect.overlayArgb != 0x00000000L) {
            val baseA = ((effect.overlayArgb ushr 24) and 0xFF).toInt()
            val scaledA = (baseA * k).toInt().coerceIn(0, 220)
            val tintPaint = Paint().apply {
                color = (scaledA shl 24) or (effect.overlayArgb.toInt() and 0x00FFFFFF)
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)
        }
        if (effect.glowAlpha > 0.01f) {
            val glowA = (effect.glowAlpha * k * 255).toInt().coerceIn(0, 180)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    width * 0.5f, height * 0.45f,
                    maxOf(width, height) * 0.65f,
                    Color.argb(glowA, 255, 250, 230),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glowPaint)
        }
        if (effect.vignetteBoost > 0.01f) {
            val vigA = (effect.vignetteBoost * k * 255).toInt().coerceIn(0, 210)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    width * 0.5f, height * 0.5f,
                    maxOf(width, height) * 0.72f,
                    Color.TRANSPARENT,
                    Color.argb(vigA, 0, 0, 0),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vigPaint)
        }
    }

    fun drawStickersOnCanvas(
        canvas: Canvas,
        width: Int,
        height: Int,
        stickers: List<StickerOverlay>
    ) {
        if (stickers.isEmpty()) return
        val densityScale = width / 360f
        stickers.forEach { st ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = st.sizeSp * densityScale
                textAlign = Paint.Align.CENTER
                alpha = (st.opacity.coerceIn(0.1f, 1f) * 255).toInt()
            }
            val cx = st.xFraction * width
            val cy = st.yFraction * height
            val fm = p.fontMetrics
            val textY = cy - (fm.ascent + fm.descent) / 2f
            canvas.save()
            canvas.rotate(st.rotationDegrees, cx, cy)
            canvas.drawText(st.emoji, cx, textY, p)
            canvas.restore()
        }
    }

    /**
     * Draws all watermark removal/cover masks (blur box, dark/light patch, default icon,
     * or custom picture) onto the given Canvas at target resolution.
     */
    fun drawWatermarkMasksOnCanvas(
        context: Context,
        canvas: Canvas,
        targetW: Int,
        targetH: Int,
        masks: List<WatermarkMask>,
        pictures: Map<String, Bitmap> = emptyMap()
    ) {
        val densityScale = targetW / 360f
        masks.forEach { mask ->
            val w = targetW * mask.widthFraction.coerceIn(0.08f, 0.9f)
            val h = targetH * mask.heightFraction.coerceIn(0.04f, 0.6f)
            val cx = mask.xFraction * targetW
            val cy = mask.yFraction * targetH
            val rect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            val r = mask.cornerRadiusDp * densityScale
            val alphaInt = (mask.opacity.coerceIn(0.25f, 1f) * 255).toInt()

            when (mask.type) {
                WatermarkMaskType.BLUR -> {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            rect.left, rect.top, rect.right, rect.bottom,
                            Color.argb((alphaInt * 0.9f).toInt(), 31, 35, 48),
                            Color.argb((alphaInt * 0.9f).toInt(), 57, 64, 86),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRoundRect(rect, r, r, p)
                }
                WatermarkMaskType.PATCH_DARK -> {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(alphaInt, 14, 14, 20)
                    }
                    canvas.drawRoundRect(rect, r, r, p)
                }
                WatermarkMaskType.PATCH_LIGHT -> {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(alphaInt, 243, 244, 248)
                    }
                    canvas.drawRoundRect(rect, r, r, p)
                }
                WatermarkMaskType.DEFAULT_ICON -> {
                    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(alphaInt, 14, 17, 26)
                    }
                    canvas.drawRoundRect(rect, r, r, bg)
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mask.defaultIcon.accentArgb.toInt()
                        textSize = minOf(w, h) * 0.56f
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val fm = tp.fontMetrics
                    val textY = cy - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(mask.defaultIcon.glyph, cx, textY, tp)
                }
                WatermarkMaskType.CUSTOM_PIC -> {
                    val uriStr = mask.customImageUri ?: return@forEach
                    val cached = pictures[uriStr]
                    val bmp = cached ?: decodeImageUpright(context, Uri.parse(uriStr)) ?: return@forEach
                    val dst = customPictureRect(mask, targetW, targetH, bmp.width, bmp.height)
                    val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = alphaInt
                    }
                    canvas.drawBitmap(bmp, null, dst, imgPaint)
                    if (cached == null) bmp.recycle()
                }
            }
        }
    }

    // ---------------------------------------------- shared by preview and export

    /**
     * Custom cover pictures keep their own shape and are sized by [WatermarkMask.scale].
     * Sizes are worked out on a frame with a 1080 px short side and then scaled, so the
     * preview and the export show the same thing.
     */
    private fun customPictureRect(mask: WatermarkMask, width: Int, height: Int, picW: Int, picH: Int): RectF {
        val unit = minOf(width, height).coerceAtLeast(1) / 1080f
        val baseFit = minOf(
            1f,
            width / unit * 0.9f / picW.coerceAtLeast(1),
            height / unit * 0.9f / picH.coerceAtLeast(1)
        )
        val scale = baseFit * mask.scale.coerceIn(0.05f, 2.5f) * unit
        val halfW = picW * scale / 2f
        val halfH = picH * scale / 2f
        val cx = mask.xFraction * width
        val cy = mask.yFraction * height
        return RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    fun watermarkBounds(mask: WatermarkMask, width: Int, height: Int, picture: Bitmap?): RectF {
        if (mask.type == WatermarkMaskType.CUSTOM_PIC && picture != null) {
            return customPictureRect(mask, width, height, picture.width, picture.height)
        }
        val halfW = width * mask.widthFraction.coerceIn(0.08f, 0.9f) / 2f
        val halfH = height * mask.heightFraction.coerceIn(0.04f, 0.6f) / 2f
        val cx = mask.xFraction * width
        val cy = mask.yFraction * height
        return RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    fun stickerBounds(sticker: StickerOverlay, width: Int, height: Int): RectF {
        val paint = Paint().apply { textSize = sticker.sizeSp * (width / 360f) }
        val halfW = maxOf(paint.measureText(sticker.emoji), paint.textSize) / 2f
        val halfH = paint.fontSpacing / 2f
        val cx = sticker.xFraction * width
        val cy = sticker.yFraction * height
        return RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    private fun textPaint(overlay: TextOverlay, densityScale: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = overlay.colorArgb.toInt()
        textSize = overlay.fontSizeSp * densityScale
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(
            Typeface.DEFAULT,
            when {
                overlay.isBold && overlay.isItalic -> Typeface.BOLD_ITALIC
                overlay.isBold -> Typeface.BOLD
                overlay.isItalic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
        )
    }

    /** The box a caption covers on a frame of this size, ignoring rotation. */
    fun textOverlayBounds(overlay: TextOverlay, width: Int, height: Int): RectF {
        val densityScale = width / 360f
        val paint = textPaint(overlay, densityScale)
        val lines = overlay.text.split("\n")
        val totalHeight = paint.fontSpacing * lines.size
        val widest = lines.maxOfOrNull { paint.measureText(it) } ?: 0f
        val cx = overlay.xFraction * width
        val cy = overlay.yFraction * height
        val halfW = widest / 2f + 16f * densityScale
        val halfH = totalHeight / 2f + 8f * densityScale
        return RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    fun drawTextOverlaysOnCanvas(canvas: Canvas, width: Int, height: Int, overlays: List<TextOverlay>) {
        val densityScale = width / 360f
        overlays.forEach { overlay ->
            if (overlay.text.isBlank()) return@forEach
            val paint = textPaint(overlay, densityScale)
            val cx = overlay.xFraction * width
            val cy = overlay.yFraction * height
            val lines = overlay.text.split("\n")
            val lineHeight = paint.fontSpacing
            val startY = cy - lineHeight * lines.size / 2f + lineHeight * 0.78f

            canvas.save()
            canvas.rotate(overlay.rotationDegrees, cx, cy)
            if (overlay.hasBackground) {
                val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = overlay.backgroundColorArgb.toInt() }
                canvas.drawRoundRect(
                    textOverlayBounds(overlay, width, height), 12f * densityScale, 12f * densityScale, background
                )
            }
            lines.forEachIndexed { index, line ->
                val y = startY + index * lineHeight
                if (overlay.hasStroke) {
                    val outline = Paint(paint).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 3f * densityScale
                        color = Color.argb(210, 0, 0, 0)
                    }
                    canvas.drawText(line, cx, y, outline)
                }
                canvas.drawText(line, cx, y, paint)
            }
            canvas.restore()
        }
    }

    /** The "Vignette" slider of the colour adjustments. */
    fun drawVignetteOnCanvas(canvas: Canvas, width: Int, height: Int, vignette: Float) {
        if (vignette <= 0.01f) return
        val alpha = ((vignette * 0.82f).coerceIn(0f, 0.9f) * 255).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                width * 0.5f, height * 0.5f,
                maxOf(width, height) * 0.72f,
                Color.TRANSPARENT,
                Color.argb(alpha, 0, 0, 0),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    /** The fade, flash or wipe part of a transition, drawn over the video. */
    fun drawTransitionCover(
        canvas: Canvas,
        width: Int,
        height: Int,
        look: TimelineMath.TransitionLook,
        background: CanvasBackgroundConfig
    ) {
        val alpha = (look.veilAlpha.coerceIn(0f, 1f) * 255).toInt()
        fun fill(argb: Int) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = argb })
        }
        when (look.veil) {
            TimelineMath.Veil.NONE -> Unit
            TimelineMath.Veil.BACKGROUND ->
                drawCanvasBackgroundOnCanvas(canvas, width, height, background, look.veilAlpha)
            TimelineMath.Veil.BLACK -> fill(Color.argb(alpha, 0, 0, 0))
            TimelineMath.Veil.WHITE -> fill(Color.argb(alpha, 255, 255, 255))
        }
        if (look.wipeFrom < 1f) {
            val paint = Paint().apply { color = Color.argb(217, 0, 0, 0) }
            canvas.drawRect(width * look.wipeFrom, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    fun drawOverlayPicture(canvas: Canvas, width: Int, height: Int, overlay: MediaOverlay, picture: Bitmap) {
        val overlayW = width * overlay.scaleFraction.coerceIn(0.15f, 1f)
        val overlayH = overlayW * picture.height / picture.width.coerceAtLeast(1)
        val cx = overlay.xFraction * width
        val cy = overlay.yFraction * height
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (overlay.opacity.coerceIn(0.15f, 1f) * 255).toInt()
        }
        canvas.save()
        canvas.rotate(overlay.rotationDegrees, cx, cy)
        canvas.drawBitmap(
            picture, null,
            RectF(cx - overlayW / 2f, cy - overlayH / 2f, cx + overlayW / 2f, cy + overlayH / 2f),
            paint
        )
        canvas.restore()
    }

    /** Picture overlays for a still image; [atMs] is null for a photo project (everything shows). */
    private suspend fun drawOverlayPictures(
        context: Context,
        canvas: Canvas,
        width: Int,
        height: Int,
        overlays: List<MediaOverlay>,
        atMs: Long?
    ) {
        for (overlay in overlays) {
            if (atMs != null && (atMs < overlay.startTimeMs || atMs > overlay.endTimeMs)) continue
            val clip = MediaClip(uriString = overlay.uriString, type = overlay.type, name = overlay.name)
            val sourceMs = if (atMs != null) (atMs - overlay.startTimeMs).coerceAtLeast(0L) else 0L
            val picture = extractFrameBitmap(context, clip, sourceMs) ?: continue
            drawOverlayPicture(canvas, width, height, overlay, picture)
            picture.recycle()
        }
    }

    /**
     * Places a picture on a frame of the project's shape the way it appears on screen:
     * turned by [rotationDegrees], then either filling the frame or fitted inside it
     * over the canvas background.
     */
    fun composeFrame(
        source: Bitmap,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        fit: Boolean,
        background: CanvasBackgroundConfig
    ): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawCanvasBackgroundOnCanvas(canvas, width, height, background)
        val sideways = rotationDegrees % 180 != 0
        val scaleX = width.toFloat() / (if (sideways) source.height else source.width).coerceAtLeast(1)
        val scaleY = height.toFloat() / (if (sideways) source.width else source.height).coerceAtLeast(1)
        val scale = if (fit) minOf(scaleX, scaleY) else maxOf(scaleX, scaleY)
        val halfW = source.width * scale / 2f
        val halfH = source.height * scale / 2f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(rotationDegrees.toFloat())
        canvas.drawBitmap(
            source, null, RectF(-halfW, -halfH, halfW, halfH),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        canvas.restore()
        return out
    }

    /** Whether something timed from [startMs] to [endMs] is on screen at [atMs]. */
    fun isShownAt(atMs: Long, startMs: Long, endMs: Long, totalMs: Long): Boolean =
        atMs >= startMs && (atMs < endMs || (endMs >= totalMs && atMs <= endMs))

    /** Decodes a picture the right way up (phone photos are often stored sideways with a flag). */
    fun decodeImageUpright(context: Context, uri: Uri, maxSide: Int = 2560): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        val turn = exifTurn(uri)
        if (raw == null || turn == null) {
            raw
        } else {
            val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn, true)
            if (upright !== raw) raw.recycle()
            upright
        }
    }.getOrNull()

    private fun exifTurn(uri: Uri): Matrix? {
        if (uri.scheme != null && uri.scheme != "file") return null
        val path = uri.path ?: return null
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrNull() ?: return null
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return null
        }
        return matrix
    }
}
