package com.vexelcut.editor.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.ColorAdjustments
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.TransitionType
import com.vexelcut.editor.model.VideoEffectPreset
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.WatermarkMaskType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Exports a [VideoProject] to an MP4 file using AndroidX Media3 Transformer.
 *
 * Each clip is treated in the same order as in the preview: speed, rotation, crop or
 * fit, object removal, colour, transition movement, and then one layer drawn with the
 * preview's own code (canvas background, transition cover, effect, vignette, picture
 * overlays, cover masks, stickers and captions). Video overlays are not exported.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object VideoExporter {

    /** Sped-up clips drop back to this, so that 4x footage does not become 120 frames a second. */
    private const val FRAME_RATE = 30
    private const val SILENT = 0.01f

    suspend fun exportProject(
        context: Context,
        project: VideoProject,
        onProgress: (Float, String) -> Unit
    ): Result<Pair<String, String?>> {
        if (project.clips.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one video or photo before exporting."))
        }

        // 1. Only render a cover image in cache if the user configured a cover title/subtitle/custom image
        val hasCustomCover = project.cover.useCustomImage ||
            project.cover.title.isNotBlank() ||
            project.cover.subtitle.isNotBlank()
        val coverPath = if (hasCustomCover) {
            onProgress(0.05f, "Rendering cover thumbnail...")
            runCatching {
                MediaUtils.renderAndSaveCover(context, project, project.cover)
            }.getOrNull()
        } else null

        // 2. Prepare temp output MP4
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "VexelCut" }
        val tempOutFile = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.mp4")

        val width = project.aspectRatio.width
        val height = project.aspectRatio.height

        onProgress(0.1f, "Preparing clips...")
        val composition = try {
            withContext(Dispatchers.IO) { buildComposition(context, project, exportsDir, width, height) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(error)
        }

        onProgress(0.15f, "Encoding video (${width}x${height})...")
        val exportResult = runTransformer(context, composition, tempOutFile) { progressFraction ->
            onProgress(0.15f + progressFraction * 0.78f, "Exporting ${(progressFraction * 100).toInt()}%...")
        }

        if (exportResult.isFailure) {
            return Result.failure(exportResult.exceptionOrNull() ?: RuntimeException("Export failed"))
        }

        onProgress(0.95f, "Saving to gallery...")
        val savedVideoPath = saveToMoviesGallery(context, tempOutFile, "${safeName}_${System.currentTimeMillis()}.mp4")
        // Only save the cover JPEG to Pictures if the user explicitly configured a cover
        if (hasCustomCover && coverPath != null) {
            saveCoverToPicturesGallery(context, File(coverPath), "${safeName}_cover.jpg")
        }

        onProgress(1f, "Done!")
        return Result.success(savedVideoPath to coverPath)
    }

    private fun buildComposition(
        context: Context,
        project: VideoProject,
        exportsDir: File,
        width: Int,
        height: Int
    ): Composition {
        val spans = TimelineMath.layout(project.clips)
        val totalMs = spans.lastOrNull()?.endMs ?: 0L
        val scene = Scene(context, project, width, height, totalMs)
        val clipItems = project.clips.mapIndexed { index, clip ->
            buildClipItem(context, project, exportsDir, scene, clip, spans[index], width, height)
        }
        val sequences = mutableListOf(EditedMediaItemSequence.Builder(clipItems).build())

        // Background music is a second track mixed under the clips.
        val track = project.backgroundAudio
        val musicUri = track.uriString?.takeIf { it.isNotBlank() && track.volume > SILENT }
        if (musicUri != null) {
            val music = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.parse(musicUri))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(totalMs.coerceAtLeast(100L))
                            .build()
                    )
                    .build()
            )
                .setRemoveVideo(true)
                .setEffects(Effects(listOfNotNull(volumeProcessor(track.volume)), emptyList<Effect>()))
                .build()
            sequences.add(EditedMediaItemSequence.Builder(listOf(music)).build())
        }

        val anySound = musicUri != null ||
            project.clips.any { it.type == MediaType.VIDEO && !isSilent(it) }
        return Composition.Builder(sequences)
            // Without this, sound is lost when the first clip is a photo or muted.
            .experimentalSetForceAudioTrack(anySound)
            .build()
    }

    private fun isSilent(clip: MediaClip): Boolean = clip.isMuted || clip.volume <= SILENT

    private fun buildClipItem(
        context: Context,
        project: VideoProject,
        exportsDir: File,
        scene: Scene,
        clip: MediaClip,
        span: TimelineMath.ClipSpan,
        width: Int,
        height: Int
    ): EditedMediaItem {
        val fit = project.canvasBackground.mode == CanvasBackgroundMode.FIT_BG
        val removals = project.activeRemovalsForClip(clip.id)
        // A photo with removed objects is flattened once, already turned and placed on the canvas.
        val flattened = if (clip.type == MediaType.IMAGE && removals.isNotEmpty()) {
            flattenPhoto(context, project, exportsDir, clip, removals, width, height)
        } else null

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(flattened ?: Uri.parse(clip.uriString))
        if (clip.type == MediaType.IMAGE) {
            mediaItemBuilder.setImageDurationMs(clip.trimmedDurationMs)
        } else {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs)
                    .setEndPositionMs(clip.trimEndMs)
                    .build()
            )
        }

        val speed = if (clip.type == MediaType.VIDEO) clip.speed.coerceIn(0.25f, 4f) else 1f
        val videoEffects = mutableListOf<Effect>()
        if (speed != 1f) {
            // Goes first, so that everything after it works in finished-video time.
            videoEffects.add(SpeedChangeEffect(speed))
            if (speed > 1f) videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(FRAME_RATE.toFloat()))
        }
        val turn = ((clip.rotationDegrees % 360) + 360) % 360
        if (flattened == null && turn != 0) {
            // Media3 turns counter-clockwise; the preview turns clockwise.
            videoEffects.add(
                ScaleAndRotateTransformation.Builder().setRotationDegrees((360 - turn).toFloat()).build()
            )
        }
        videoEffects.add(
            Presentation.createForWidthAndHeight(
                width,
                height,
                if (fit) Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )
        if (clip.type == MediaType.VIDEO && removals.isNotEmpty()) {
            videoEffects.add(VideoIconRemovalGlEffect(removals))
        }
        if (!clip.adjustments.isDefault) {
            videoEffects.add(AdjustmentRgbMatrix(clip.adjustments))
        }

        val transitions = transitionsTouching(project.clips, span.index)
        val moves = transitions.any {
            it == TransitionType.ZOOM_IN || it == TransitionType.SLIDE_LEFT || it == TransitionType.SLIDE_RIGHT
        }
        if (moves) videoEffects.add(TransitionMotion(project.clips, span))

        val picture = if (fit && flattened == null) fittedRect(context, clip, width, height)
        else RectF(0f, 0f, width.toFloat(), height.toFloat())
        if (transitions.isNotEmpty() || scene.hasSomethingToDraw(clip, span, picture)) {
            videoEffects.add(OverlayEffect(listOf(SceneOverlay(scene, clip, span, picture))))
        }

        val audioProcessors = mutableListOf<AudioProcessor>()
        if (speed != 1f) {
            audioProcessors.add(SonicAudioProcessor().apply {
                setSpeed(speed)
                setPitch(1f)
            })
        }
        if (clip.type == MediaType.VIDEO) volumeProcessor(clip.volume)?.let { audioProcessors.add(it) }

        return EditedMediaItem.Builder(mediaItemBuilder.build())
            .setFrameRate(FRAME_RATE)
            .setRemoveAudio(isSilent(clip))
            .setEffects(Effects(audioProcessors, videoEffects))
            .build()
    }

    /** Scales the sound, or nothing when it is left at full volume. */
    private fun volumeProcessor(volume: Float): AudioProcessor? {
        if (volume >= 0.999f) return null
        val mixer = ChannelMixingAudioProcessor()
        for (channels in 1..8) {
            mixer.putChannelMixingMatrix(
                ChannelMixingMatrix.create(channels, channels).scaleBy(volume.coerceAtLeast(0f))
            )
        }
        return mixer
    }

    private fun transitionsTouching(clips: List<MediaClip>, index: Int): List<TransitionType> =
        listOfNotNull(
            clips.getOrNull(index)?.transitionAfter?.type?.takeIf { index < clips.lastIndex },
            clips.getOrNull(index - 1)?.transitionAfter?.type
        ).filter { it != TransitionType.NONE }

    /** Where a fitted picture sits inside the frame. */
    private fun fittedRect(context: Context, clip: MediaClip, width: Int, height: Int): RectF {
        val size = sourceSize(context, clip) ?: return RectF(0f, 0f, width.toFloat(), height.toFloat())
        val sideways = clip.rotationDegrees % 180 != 0
        val shownW = (if (sideways) size.second else size.first).toFloat()
        val shownH = (if (sideways) size.first else size.second).toFloat()
        val scale = minOf(width / shownW, height / shownH)
        val halfW = shownW * scale / 2f
        val halfH = shownH * scale / 2f
        return RectF(width / 2f - halfW, height / 2f - halfH, width / 2f + halfW, height / 2f + halfH)
    }

    /** Width and height of a clip's picture, the right way up. */
    private fun sourceSize(context: Context, clip: MediaClip): Pair<Int, Int>? = runCatching {
        val uri = Uri.parse(clip.uriString)
        if (clip.type == MediaType.IMAGE) {
            MediaUtils.decodeImageUpright(context, uri, 1024)?.let { bitmap ->
                (bitmap.width to bitmap.height).also { bitmap.recycle() }
            }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                fun number(key: Int): Int = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
                val w = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val h = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
                if (w <= 0 || h <= 0) null else if (turned) h to w else w to h
            } finally {
                retriever.release()
            }
        }
    }.getOrNull()

    private fun flattenPhoto(
        context: Context,
        project: VideoProject,
        exportsDir: File,
        clip: MediaClip,
        removals: List<IconRemovalRegion>,
        width: Int,
        height: Int
    ): Uri? {
        val raw = MediaUtils.decodeImageUpright(context, Uri.parse(clip.uriString)) ?: return null
        val composed = MediaUtils.composeFrame(
            source = raw,
            width = width,
            height = height,
            rotationDegrees = clip.rotationDegrees,
            fit = project.canvasBackground.mode == CanvasBackgroundMode.FIT_BG,
            background = project.canvasBackground
        )
        raw.recycle()
        IconRemoverEngine.applyRemovalsInPlace(composed, removals)
        val file = File(exportsDir, "clean_clip_${clip.id}_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out -> composed.compress(Bitmap.CompressFormat.JPEG, 96, out) }
        composed.recycle()
        return Uri.fromFile(file)
    }

    private fun clampToClip(span: TimelineMath.ClipSpan, timeMs: Long): Long =
        timeMs.coerceIn(span.startMs, (span.endMs - 1L).coerceAtLeast(span.startMs))

    /**
     * Everything around and above the video. One bitmap is shared by all clips and
     * redrawn only when what it shows changes.
     */
    private class Scene(
        private val context: Context,
        private val project: VideoProject,
        private val width: Int,
        private val height: Int,
        private val totalMs: Long
    ) {
        private val pictures: Map<String, Bitmap> = load(
            project.mediaOverlays.filter { it.type == MediaType.IMAGE }.map { it.uriString },
            1440
        )
        private val maskPictures: Map<String, Bitmap> = load(
            project.watermarkMasks.filter { it.type == WatermarkMaskType.CUSTOM_PIC }.mapNotNull { it.customImageUri },
            2048
        )
        private val masks = project.watermarkMasks.filter {
            it.type != WatermarkMaskType.CUSTOM_PIC || maskPictures.containsKey(it.customImageUri)
        }
        private var bitmap: Bitmap? = null
        private var drawn: List<Any>? = null

        private fun load(uris: List<String>, maxSide: Int): Map<String, Bitmap> =
            uris.distinct().mapNotNull { uri ->
                MediaUtils.decodeImageUpright(context, Uri.parse(uri), maxSide)?.let { uri to it }
            }.toMap()

        private fun vignetteOf(clip: MediaClip): Float =
            ColorFilterEngine.resolveEffectiveAdjustments(clip.adjustments).vignette

        fun hasSomethingToDraw(clip: MediaClip, span: TimelineMath.ClipSpan, picture: RectF): Boolean {
            fun during(start: Long, end: Long) = start < span.endMs && end > span.startMs
            return picture.width() < width - 0.5f || picture.height() < height - 0.5f ||
                clip.effectPreset != VideoEffectPreset.NONE ||
                vignetteOf(clip) > 0.01f ||
                masks.isNotEmpty() ||
                project.mediaOverlays.any { it.uriString in pictures && during(it.startTimeMs, it.endTimeMs) } ||
                project.stickerOverlays.any { during(it.startTimeMs, it.endTimeMs) } ||
                project.textOverlays.any { during(it.startTimeMs, it.endTimeMs) }
        }

        fun frame(clip: MediaClip, span: TimelineMath.ClipSpan, picture: RectF, timeMs: Long): Bitmap {
            val time = clampToClip(span, timeMs)
            fun shown(start: Long, end: Long) = MediaUtils.isShownAt(time, start, end, totalMs)
            val look = TimelineMath.transitionLook(project.clips, span, time)
            val overlays = project.mediaOverlays.filter {
                it.type == MediaType.IMAGE && it.uriString in pictures && shown(it.startTimeMs, it.endTimeMs)
            }
            val stickers = project.stickerOverlays.filter { shown(it.startTimeMs, it.endTimeMs) }
            val texts = project.textOverlays.filter { shown(it.startTimeMs, it.endTimeMs) }

            val target = bitmap ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap = it }
            val wanted = listOf(clip.id, look, overlays, stickers, texts)
            if (wanted == drawn) return target
            drawn = wanted

            target.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(target)
            drawSurround(canvas, moved(picture, look))
            MediaUtils.drawTransitionCover(canvas, width, height, look, project.canvasBackground)
            MediaUtils.drawVideoEffectOnCanvas(canvas, width, height, clip.effectPreset, clip.effectIntensity)
            MediaUtils.drawVignetteOnCanvas(canvas, width, height, vignetteOf(clip))
            overlays.forEach {
                MediaUtils.drawOverlayPicture(canvas, width, height, it, pictures.getValue(it.uriString))
            }
            MediaUtils.drawWatermarkMasksOnCanvas(context, canvas, width, height, masks, maskPictures)
            MediaUtils.drawStickersOnCanvas(canvas, width, height, stickers)
            MediaUtils.drawTextOverlaysOnCanvas(canvas, width, height, texts)
            return target
        }

        /** Where the picture is once a zoom or slide has moved it. */
        private fun moved(picture: RectF, look: TimelineMath.TransitionLook): RectF {
            val cx = width / 2f
            val cy = height / 2f
            val scale = look.videoScale
            val shift = look.videoShift * width
            return RectF(
                cx + (picture.left - cx) * scale + shift,
                cy + (picture.top - cy) * scale,
                cx + (picture.right - cx) * scale + shift,
                cy + (picture.bottom - cy) * scale
            )
        }

        /** Paints the canvas background wherever the picture does not reach. */
        private fun drawSurround(canvas: Canvas, picture: RectF) {
            // Overlapping the picture by two pixels hides any seam left by rounding.
            val left = if (picture.left > 0.5f) picture.left + 2f else -1f
            val top = if (picture.top > 0.5f) picture.top + 2f else -1f
            val right = if (picture.right < width - 0.5f) picture.right - 2f else width + 1f
            val bottom = if (picture.bottom < height - 0.5f) picture.bottom - 2f else height + 1f
            if (left < 0f && top < 0f && right > width && bottom > height) return
            canvas.save()
            canvas.clipOutRect(left, top, right, bottom)
            MediaUtils.drawCanvasBackgroundOnCanvas(canvas, width, height, project.canvasBackground)
            canvas.restore()
        }
    }

    private class SceneOverlay(
        private val scene: Scene,
        private val clip: MediaClip,
        private val span: TimelineMath.ClipSpan,
        private val picture: RectF
    ) : BitmapOverlay() {
        override fun getBitmap(presentationTimeUs: Long): Bitmap =
            scene.frame(clip, span, picture, presentationTimeUs / 1000L)
    }

    /** The zoom and slide parts of transitions; the preview moves its video layer the same way. */
    private class TransitionMotion(
        private val clips: List<MediaClip>,
        private val span: TimelineMath.ClipSpan
    ) : MatrixTransformation {
        override fun getMatrix(presentationTimeUs: Long): Matrix {
            val time = clampToClip(span, presentationTimeUs / 1000L)
            val look = TimelineMath.transitionLook(clips, span, time)
            return Matrix().apply {
                setScale(look.videoScale, look.videoScale)
                // Frame coordinates run from -1 to 1 here, so one frame width is 2.
                postTranslate(2f * look.videoShift, 0f)
            }
        }
    }

    private suspend fun runTransformer(
        context: Context,
        composition: Composition,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): Result<Unit> = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (cont.isActive) cont.resume(Result.failure(exportException))
                }
            }

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()

            val progressHolder = ProgressHolder()
            val pollRunnable = object : Runnable {
                override fun run() {
                    if (!cont.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 1f))
                    }
                    mainHandler.postDelayed(this, 200L)
                }
            }

            transformer.start(composition, outputFile.absolutePath)
            mainHandler.post(pollRunnable)

            cont.invokeOnCancellation {
                mainHandler.post {
                    mainHandler.removeCallbacks(pollRunnable)
                    transformer.cancel()
                }
            }
        }
    }

    private fun saveToMoviesGallery(context: Context, source: File, displayName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VexelCut")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(source).use { inp -> inp.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                return uri.toString()
            }
        }
        return source.absolutePath
    }

    private fun saveCoverToPicturesGallery(context: Context, source: File, displayName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/VexelCut")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(source).use { inp -> inp.copyTo(out) }
                }
            }
        }
    }

    private class AdjustmentRgbMatrix(private val adjustments: ColorAdjustments) : RgbMatrix {
        private val matrix4x4: FloatArray = ColorFilterEngine.toOpenGl4x4Matrix(adjustments)
        override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray = matrix4x4
        override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = adjustments.isDefault
    }
}
