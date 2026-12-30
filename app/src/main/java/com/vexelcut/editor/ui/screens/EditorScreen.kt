package com.vexelcut.editor.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexelcut.editor.model.EditorTool
import com.vexelcut.editor.model.ExportState
import com.vexelcut.editor.model.ImportProgress
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.ProjectMode
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.TransitionConfig
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.formatDurationMs
import com.vexelcut.editor.ui.components.AdjustToolPanel
import com.vexelcut.editor.ui.components.AudioToolPanel
import com.vexelcut.editor.ui.components.BackgroundToolPanel
import com.vexelcut.editor.ui.components.CoverToolPanel
import com.vexelcut.editor.ui.components.EffectToolPanel
import com.vexelcut.editor.ui.components.FilterToolPanel
import com.vexelcut.editor.ui.components.OverlayToolPanel
import com.vexelcut.editor.ui.components.RatioToolPanel
import com.vexelcut.editor.ui.components.RemoveToolPanel
import com.vexelcut.editor.ui.components.StickerToolPanel
import com.vexelcut.editor.ui.components.TextToolPanel
import com.vexelcut.editor.ui.components.TimelineSection
import com.vexelcut.editor.ui.components.TransitionToolPanel
import com.vexelcut.editor.ui.components.TrimPreview
import com.vexelcut.editor.ui.components.VideoPreviewCanvas
import com.vexelcut.editor.ui.components.WatermarkToolPanel
import com.vexelcut.editor.ui.components.formatSpeed
import com.vexelcut.editor.ui.components.rememberTimelineZoom
import com.vexelcut.editor.ui.theme.VexelColors
import com.vexelcut.editor.viewmodel.EditorViewModel
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Tool sheets that change one clip: they act on the selected clip, or the one under the line. */
private val CLIP_TOOLS = setOf(
    EditorTool.ADJUST, EditorTool.FILTER, EditorTool.EFFECT,
    EditorTool.SPEED, EditorTool.VOLUME, EditorTool.DURATION
)

private class ToolAction(
    val label: String,
    val icon: ImageVector,
    val tint: Color = VexelColors.TextPrimary,
    val onClick: () -> Unit
)

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit
) {
    val project by viewModel.project.collectAsState()
    val selectedClipId by viewModel.selectedClipId.collectAsState()
    val selectedTextId by viewModel.selectedTextId.collectAsState()
    val selectedStickerId by viewModel.selectedStickerId.collectAsState()
    val selectedOverlayId by viewModel.selectedOverlayId.collectAsState()
    val selectedWatermarkId by viewModel.selectedWatermarkId.collectAsState()
    val activeTool by viewModel.activeTool.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val selectedTransitionIndex by viewModel.selectedTransitionIndex.collectAsState()
    val defaultWatermarkPath by viewModel.defaultWatermarkPath.collectAsState()
    val exportState by viewModel.exportState.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    val canUndo by viewModel.canUndo.collectAsState()
    val canRedo by viewModel.canRedo.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    // Read only where it is drawn, so that playback does not redraw the whole screen.
    val playhead = viewModel.playheadMs.collectAsState()

    var fullscreen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var trimPreview by remember { mutableStateOf<TrimPreview?>(null) }
    val timelineZoom = rememberTimelineZoom()
    val snackbar = remember { SnackbarHostState() }

    val isImageMode = project.mode == ProjectMode.IMAGE_EDIT
    val selectedClip = project.clips.firstOrNull { it.id == selectedClipId }
    val selectedText = project.textOverlays.firstOrNull { it.id == selectedTextId }
    val selectedSticker = project.stickerOverlays.firstOrNull { it.id == selectedStickerId }
    val selectedOverlay = project.mediaOverlays.firstOrNull { it.id == selectedOverlayId }
    val selectedMask = project.watermarkMasks.firstOrNull { it.id == selectedWatermarkId }
    val sheet = activeTool.takeUnless { it == EditorTool.EDIT || it == EditorTool.SPLIT }

    LaunchedEffect(toastMessage) {
        toastMessage?.let {
            viewModel.clearToast()
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(it)
        }
    }

    // ------------------------------------------------------------- pickers

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris -> if (uris.isNotEmpty()) viewModel.addMediaUris(uris) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.updateCover { c -> c.copy(useCustomImage = true, customImageUri = it.toString()) } }
    }
    val overlayPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.addMediaOverlay(it) }
    }
    val watermarkPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.saveAndApplyDefaultWatermarkPic(it) }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.setBackgroundAudio(it) }
    }

    fun addMedia() {
        viewModel.setPlaying(false)
        mediaPicker.launch(
            PickVisualMediaRequest(
                if (isImageMode) ActivityResultContracts.PickVisualMedia.ImageOnly
                else ActivityResultContracts.PickVisualMedia.ImageAndVideo
            )
        )
    }

    // ------------------------------------------------------------- actions

    /** Moves the line onto a clip if it is elsewhere, so that changes to it are visible. */
    fun showClip(clipId: String?) {
        val span = TimelineMath.layout(viewModel.project.value.clips).firstOrNull { it.clipId == clipId } ?: return
        val line = viewModel.playheadMs.value
        if (line < span.startMs || line >= span.endMs) {
            viewModel.seekTo(span.startMs + min(span.durationMs / 2, 1_000L))
        }
    }

    fun openTool(tool: EditorTool) {
        if (tool in CLIP_TOOLS) {
            viewModel.setPlaying(false)
            viewModel.ensureClipSelected()
            showClip(viewModel.selectedClipId.value)
        }
        viewModel.selectTool(tool)
    }

    /** Opens the transition sheet for the cut after [index] and parks the line inside the transition. */
    fun showTransition(index: Int) {
        viewModel.setPlaying(false)
        viewModel.selectTransitionAfterClip(index)
        val span = TimelineMath.layout(viewModel.project.value.clips).getOrNull(index) ?: return
        viewModel.seekTo((span.endMs - 150L).coerceAtLeast(span.startMs))
    }

    fun openTransitions() {
        val clips = project.clips
        if (clips.size < 2) {
            viewModel.selectTool(EditorTool.TRANSITION)
            return
        }
        val selected = clips.indexOfFirst { it.id == selectedClipId }
        val index = if (selected >= 0) selected
        else TimelineMath.spanAt(TimelineMath.layout(clips), viewModel.playheadMs.value)?.index ?: 0
        showTransition(index.coerceIn(0, clips.size - 2))
    }

    fun closeSheet(apply: Boolean) {
        if (activeTool == EditorTool.REMOVE) {
            if (apply && viewModel.pendingRemovalStrokes.value.isNotEmpty()) viewModel.commitPendingIconRemoval()
            else viewModel.clearPendingRemovalStrokes()
        }
        viewModel.selectTool(EditorTool.EDIT)
    }

    fun openOnItem(tool: EditorTool) {
        viewModel.clearSelection()
        viewModel.selectTool(tool)
    }

    val hasSelectedItem = selectedText != null || selectedSticker != null ||
        selectedOverlay != null || selectedMask != null || (!isImageMode && selectedClip != null)

    BackHandler {
        when {
            fullscreen -> fullscreen = false
            sheet != null -> closeSheet(apply = false)
            hasSelectedItem -> viewModel.clearSelection()
            else -> onBack()
        }
    }

    // -------------------------------------------------------------- layout

    Box(
        Modifier
            .fillMaxSize()
            .background(VexelColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                title = project.name,
                isImageMode = isImageMode,
                canUndo = canUndo,
                canRedo = canRedo,
                onClose = onBack,
                onRename = { renaming = true },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onExport = viewModel::startExport
            )

            VideoPreviewCanvas(
                viewModel = viewModel,
                playhead = playhead,
                trimPreview = trimPreview,
                isRemoveToolActive = activeTool == EditorTool.REMOVE,
                onAddMediaClick = { addMedia() },
                modifier = Modifier.weight(1f)
            )

            if (!isImageMode) {
                TransportRow(
                    playhead = playhead,
                    totalMs = project.totalDurationMs,
                    isPlaying = isPlaying,
                    fullscreen = fullscreen,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    onPlay = viewModel::togglePlayback,
                    onUndo = viewModel::undo,
                    onRedo = viewModel::redo,
                    onFullscreen = { fullscreen = !fullscreen }
                )
            }

            if (!fullscreen && sheet != null) {
                ToolSheet(title = sheetTitle(sheet), onDone = { closeSheet(apply = true) }) {
                    when (sheet) {
                        EditorTool.ADJUST -> AdjustToolPanel(
                            selectedClip = selectedClip,
                            onAdjustChange = viewModel::updateAdjustments,
                            onAutoEnhance = viewModel::autoEnhanceSelectedClip,
                            onReset = viewModel::resetClipAdjustments,
                            onApplyAll = viewModel::applyAdjustmentsToAllClips
                        )
                        EditorTool.FILTER -> FilterToolPanel(
                            selectedClip = selectedClip,
                            onSelectPreset = viewModel::selectFilterPreset,
                            onIntensityChange = { v -> viewModel.updateAdjustments { it.copy(filterIntensity = v) } }
                        )
                        EditorTool.EFFECT -> EffectToolPanel(
                            selectedClip = selectedClip,
                            onSelectEffect = viewModel::selectEffectPreset,
                            onIntensityChange = viewModel::updateEffectIntensity
                        )
                        EditorTool.SPEED -> SpeedSheet(selectedClip, viewModel::updateClipSpeed)
                        EditorTool.VOLUME -> VolumeSheet(
                            selectedClip, viewModel::updateClipVolume, viewModel::toggleClipMute
                        )
                        EditorTool.DURATION -> DurationSheet(selectedClip) { ms ->
                            selectedClip?.let { viewModel.updateImageDuration(it.id, ms) }
                        }
                        EditorTool.TEXT -> TextToolPanel(
                            selectedText = selectedText,
                            totalDurationMs = project.totalDurationMs,
                            onAddText = { preset -> viewModel.addTextOverlay(preset) },
                            onUpdateText = { id, change ->
                                viewModel.updateTextOverlay(id, coalesce = true, transform = change)
                            },
                            onDeleteText = viewModel::deleteTextOverlay
                        )
                        EditorTool.STICKER -> StickerToolPanel(
                            selectedSticker = selectedSticker,
                            onAddSticker = viewModel::addSticker,
                            onUpdateSticker = { id, change ->
                                viewModel.updateSticker(id, coalesce = true, transform = change)
                            },
                            onDeleteSticker = viewModel::deleteSticker
                        )
                        EditorTool.BACKGROUND -> BackgroundToolPanel(
                            background = project.canvasBackground,
                            onUpdateBackground = viewModel::updateCanvasBackground
                        )
                        EditorTool.OVERLAY -> OverlayToolPanel(
                            overlays = project.mediaOverlays,
                            selectedOverlay = selectedOverlay,
                            onAddOverlayClick = {
                                overlayPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            onSelectOverlay = viewModel::selectOverlay,
                            onUpdateOverlay = { id, change ->
                                viewModel.updateMediaOverlay(id, coalesce = true, transform = change)
                            },
                            onDeleteOverlay = viewModel::deleteMediaOverlay
                        )
                        EditorTool.WATERMARK -> WatermarkToolPanel(
                            masks = project.watermarkMasks,
                            selectedMask = selectedMask,
                            hasSavedDefaultPic = !defaultWatermarkPath.isNullOrBlank(),
                            onAddMask = { type, icon -> viewModel.addWatermarkMask(type, icon) },
                            onUseSavedDefaultPic = viewModel::applySavedDefaultWatermarkPic,
                            onPickCustomPic = {
                                watermarkPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSelectMask = viewModel::selectWatermarkMask,
                            onUpdateMask = { id, change ->
                                viewModel.updateWatermarkMask(id, coalesce = true, transform = change)
                            },
                            onDeleteMask = viewModel::deleteWatermarkMask
                        )
                        EditorTool.REMOVE -> RemoveSheet(viewModel, project, playhead, selectedClipId)
                        EditorTool.TRANSITION -> {
                            val index = (selectedTransitionIndex ?: 0)
                                .coerceIn(0, (project.clips.size - 2).coerceAtLeast(0))
                            TransitionToolPanel(
                                clipCount = project.clips.size,
                                selectedTransitionIndex = index,
                                currentConfig = project.clips.getOrNull(index)?.transitionAfter ?: TransitionConfig(),
                                onSelectTransitionIndex = { showTransition(it) },
                                onUpdateTransition = viewModel::updateTransition,
                                onApplyAll = viewModel::applyTransitionToAll
                            )
                        }
                        EditorTool.COVER -> CoverToolPanel(
                            project = project,
                            onUpdateCover = viewModel::updateCover,
                            onPickCustomImage = {
                                coverPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSaveCover = viewModel::saveCoverThumbnail,
                            onSeekPreview = viewModel::seekTo
                        )
                        EditorTool.RATIO -> RatioToolPanel(
                            current = project.aspectRatio,
                            onSelect = viewModel::updateAspectRatio
                        )
                        EditorTool.AUDIO -> AudioToolPanel(
                            audio = project.backgroundAudio,
                            onPickAudio = { audioPicker.launch("audio/*") },
                            onVolumeChange = viewModel::updateBackgroundAudioVolume,
                            onRemove = viewModel::removeBackgroundAudio
                        )
                        EditorTool.EDIT, EditorTool.SPLIT -> Unit
                    }
                }
            } else if (!fullscreen) {
                if (!isImageMode) {
                    TimelineSection(
                        viewModel = viewModel,
                        project = project,
                        playhead = playhead,
                        isPlaying = isPlaying,
                        selectedClipId = selectedClipId,
                        selectedTextId = selectedTextId,
                        selectedStickerId = selectedStickerId,
                        selectedOverlayId = selectedOverlayId,
                        onTrimPreview = { trimPreview = it },
                        onSelectTransition = { showTransition(it) },
                        onAddMedia = { addMedia() },
                        onAddAudio = {
                            viewModel.setPlaying(false)
                            audioPicker.launch("audio/*")
                        },
                        onOpenAudio = { viewModel.selectTool(EditorTool.AUDIO) },
                        onAddText = { openOnItem(EditorTool.TEXT) },
                        onOpenCover = { viewModel.selectTool(EditorTool.COVER) },
                        zoom = timelineZoom
                    )
                }

                // The toolbar shows the tools for whatever is selected.
                val back = if (hasSelectedItem) viewModel::clearSelection else null
                val danger = VexelColors.Danger
                when {
                    selectedText != null -> Toolbar(
                        "text", back,
                        listOf(
                            ToolAction("Edit", Icons.Rounded.Edit) { viewModel.selectTool(EditorTool.TEXT) },
                            ToolAction("Duplicate", Icons.Rounded.ContentCopy) { viewModel.duplicateSelectedItem() },
                            ToolAction("Delete", Icons.Rounded.Delete, danger) {
                                viewModel.deleteTextOverlay(selectedText.id)
                            }
                        )
                    )
                    selectedSticker != null -> Toolbar(
                        "sticker", back,
                        listOf(
                            ToolAction("Edit", Icons.Rounded.Edit) { viewModel.selectTool(EditorTool.STICKER) },
                            ToolAction("Duplicate", Icons.Rounded.ContentCopy) { viewModel.duplicateSelectedItem() },
                            ToolAction("Delete", Icons.Rounded.Delete, danger) {
                                viewModel.deleteSticker(selectedSticker.id)
                            }
                        )
                    )
                    selectedOverlay != null -> Toolbar(
                        "overlay", back,
                        listOf(
                            ToolAction("Edit", Icons.Rounded.Edit) { viewModel.selectTool(EditorTool.OVERLAY) },
                            ToolAction("Delete", Icons.Rounded.Delete, danger) {
                                viewModel.deleteMediaOverlay(selectedOverlay.id)
                            }
                        )
                    )
                    selectedMask != null -> Toolbar(
                        "cover-up", back,
                        listOf(
                            ToolAction("Edit", Icons.Rounded.Edit) { viewModel.selectTool(EditorTool.WATERMARK) },
                            ToolAction("Delete", Icons.Rounded.Delete, danger) {
                                viewModel.deleteWatermarkMask(selectedMask.id)
                            }
                        )
                    )
                    isImageMode -> Toolbar(
                        "photo", null,
                        listOf(
                            ToolAction("Adjust", Icons.Rounded.Tune) { openTool(EditorTool.ADJUST) },
                            ToolAction("Filters", Icons.Rounded.FilterVintage) { openTool(EditorTool.FILTER) },
                            ToolAction("Text", Icons.Rounded.TextFields) { openOnItem(EditorTool.TEXT) },
                            ToolAction("Stickers", Icons.Rounded.EmojiEmotions) { openOnItem(EditorTool.STICKER) },
                            ToolAction("Overlay", Icons.Rounded.Layers) { openOnItem(EditorTool.OVERLAY) },
                            ToolAction("Effects", Icons.Rounded.AutoAwesome) { openTool(EditorTool.EFFECT) },
                            ToolAction("Remove", Icons.Rounded.AutoFixHigh) { openTool(EditorTool.REMOVE) },
                            ToolAction("Watermark", Icons.Rounded.BlurOn) { openOnItem(EditorTool.WATERMARK) },
                            ToolAction("Ratio", Icons.Rounded.AspectRatio) { openTool(EditorTool.RATIO) },
                            ToolAction("Background", Icons.Rounded.Wallpaper) { openTool(EditorTool.BACKGROUND) },
                            ToolAction("Rotate", Icons.AutoMirrored.Rounded.RotateRight) {
                                viewModel.ensureClipSelected()
                                viewModel.rotateSelectedClip()
                            }
                        )
                    )
                    selectedClip != null -> Toolbar(
                        "clip", back,
                        buildList {
                            val video = selectedClip.type == MediaType.VIDEO
                            add(ToolAction("Split", Icons.Rounded.VerticalSplit) { viewModel.selectTool(EditorTool.SPLIT) })
                            if (video) {
                                add(ToolAction("Speed", Icons.Rounded.Speed) { openTool(EditorTool.SPEED) })
                                add(
                                    ToolAction(
                                        "Volume",
                                        if (selectedClip.isMuted) Icons.AutoMirrored.Rounded.VolumeOff
                                        else Icons.AutoMirrored.Rounded.VolumeUp
                                    ) { openTool(EditorTool.VOLUME) }
                                )
                            } else {
                                add(ToolAction("Duration", Icons.Rounded.Timer) { openTool(EditorTool.DURATION) })
                            }
                            add(ToolAction("Delete", Icons.Rounded.Delete, danger) { viewModel.deleteSelectedClip() })
                            add(ToolAction("Copy", Icons.Rounded.ContentCopy) { viewModel.duplicateSelectedClip() })
                            add(ToolAction("Filters", Icons.Rounded.FilterVintage) { openTool(EditorTool.FILTER) })
                            add(ToolAction("Adjust", Icons.Rounded.Tune) { openTool(EditorTool.ADJUST) })
                            add(ToolAction("Effects", Icons.Rounded.AutoAwesome) { openTool(EditorTool.EFFECT) })
                            add(
                                ToolAction("Rotate", Icons.AutoMirrored.Rounded.RotateRight) {
                                    showClip(selectedClip.id)
                                    viewModel.rotateSelectedClip()
                                }
                            )
                            add(ToolAction("Transition", Icons.Rounded.AutoAwesomeMotion) { openTransitions() })
                            add(
                                ToolAction("Save frame", Icons.Rounded.CameraAlt) {
                                    viewModel.saveCurrentFrameSnapshot()
                                }
                            )
                            add(ToolAction("Remove", Icons.Rounded.AutoFixHigh) { openTool(EditorTool.REMOVE) })
                        }
                    )
                    else -> Toolbar(
                        "root", null,
                        listOf(
                            ToolAction("Edit", Icons.Rounded.ContentCut) { viewModel.ensureClipSelected() },
                            ToolAction("Audio", Icons.Rounded.MusicNote) { openTool(EditorTool.AUDIO) },
                            ToolAction("Text", Icons.Rounded.TextFields) { openOnItem(EditorTool.TEXT) },
                            ToolAction("Stickers", Icons.Rounded.EmojiEmotions) { openOnItem(EditorTool.STICKER) },
                            ToolAction("Overlay", Icons.Rounded.Layers) { openOnItem(EditorTool.OVERLAY) },
                            ToolAction("Effects", Icons.Rounded.AutoAwesome) { openTool(EditorTool.EFFECT) },
                            ToolAction("Filters", Icons.Rounded.FilterVintage) { openTool(EditorTool.FILTER) },
                            ToolAction("Adjust", Icons.Rounded.Tune) { openTool(EditorTool.ADJUST) },
                            ToolAction("Transitions", Icons.Rounded.AutoAwesomeMotion) { openTransitions() },
                            ToolAction("Ratio", Icons.Rounded.AspectRatio) { openTool(EditorTool.RATIO) },
                            ToolAction("Background", Icons.Rounded.Wallpaper) { openTool(EditorTool.BACKGROUND) },
                            ToolAction("Cover", Icons.Rounded.Image) { openTool(EditorTool.COVER) },
                            ToolAction("Watermark", Icons.Rounded.BlurOn) { openOnItem(EditorTool.WATERMARK) },
                            ToolAction("Remove", Icons.Rounded.AutoFixHigh) { openTool(EditorTool.REMOVE) }
                        )
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 52.dp)
        )
    }

    if (renaming) {
        RenameDialog(
            current = project.name,
            onDismiss = { renaming = false },
            onRename = {
                viewModel.renameProject(project.id, it)
                renaming = false
            }
        )
    }
    importProgress?.let { ImportDialog(it) }
    ExportDialog(exportState, isImageMode, viewModel::resetExportState)
}

private fun sheetTitle(tool: EditorTool): String = when (tool) {
    EditorTool.BACKGROUND -> "Background"
    EditorTool.WATERMARK -> "Cover up a watermark"
    EditorTool.REMOVE -> "Remove an object"
    else -> tool.label
}

// ---------------------------------------------------------------- bars

@Composable
private fun TopBar(
    title: String,
    isImageMode: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onClose: () -> Unit,
    onRename: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = "Close project", tint = VexelColors.TextPrimary)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onRename)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = VexelColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                Icons.Rounded.Edit,
                contentDescription = "Rename project",
                tint = VexelColors.TextMuted,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(13.dp)
            )
        }
        if (isImageMode) {
            UndoRedo(canUndo, canRedo, onUndo, onRedo)
            Spacer(Modifier.width(6.dp))
        }
        Button(
            onClick = onExport,
            colors = ButtonDefaults.buttonColors(containerColor = VexelColors.Accent, contentColor = Color.Black),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp)
        ) {
            Text(if (isImageMode) "Save" else "Export", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun UndoRedo(canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit) {
    IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(36.dp)) {
        Icon(
            Icons.AutoMirrored.Rounded.Undo,
            contentDescription = "Undo",
            tint = if (canUndo) VexelColors.TextPrimary else VexelColors.TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
    IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(36.dp)) {
        Icon(
            Icons.AutoMirrored.Rounded.Redo,
            contentDescription = "Redo",
            tint = if (canRedo) VexelColors.TextPrimary else VexelColors.TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun TransportRow(
    playhead: State<Long>,
    totalMs: Long,
    isPlaying: Boolean,
    fullscreen: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onPlay: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFullscreen: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 8.dp)
    ) {
        TimeLabel(playhead, totalMs, Modifier.align(Alignment.CenterStart).padding(start = 6.dp))
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = VexelColors.TextPrimary,
                modifier = Modifier.size(30.dp)
            )
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            UndoRedo(canUndo, canRedo, onUndo, onRedo)
            IconButton(onClick = onFullscreen, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Full screen preview",
                    tint = VexelColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun TimeLabel(playhead: State<Long>, totalMs: Long, modifier: Modifier) {
    val text by remember(playhead) { derivedStateOf { TimelineMath.formatPrecise(playhead.value) } }
    Row(modifier) {
        Text(text, color = VexelColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(" / ${TimelineMath.formatPrecise(totalMs)}", color = VexelColors.TextMuted, fontSize = 12.sp)
    }
}

/** The bottom row of tools, with a back button when it belongs to a selected item. */
@Composable
private fun Toolbar(context: String, onBack: (() -> Unit)?, actions: List<ToolAction>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(VexelColors.Background),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .padding(start = 8.dp, end = 4.dp)
                    .width(32.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VexelColors.SurfaceElevated)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Back to all tools", tint = VexelColors.TextPrimary)
            }
        }
        val scroll = key(context) { rememberScrollState() }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scroll)
                .padding(horizontal = 4.dp)
        ) {
            actions.forEach { action ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(66.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = action.onClick)
                        .padding(vertical = 8.dp)
                ) {
                    Icon(action.icon, contentDescription = null, tint = action.tint, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(action.label, color = action.tint, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
}

/** A tool's controls in place of the timeline, closed with the tick. */
@Composable
private fun ToolSheet(title: String, onDone: () -> Unit, content: @Composable () -> Unit) {
    // Leave room for the preview while the keyboard is up.
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(
        Modifier
            .fillMaxWidth()
            .background(VexelColors.Surface, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Text(
                text = title,
                color = VexelColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center)
            )
            IconButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Rounded.Check, contentDescription = "Done", tint = VexelColors.Accent)
            }
        }
        val scroll = key(title) { rememberScrollState() }
        Column(
            Modifier
                .fillMaxWidth()
                .height(if (keyboardOpen) 112.dp else 216.dp)
                .verticalScroll(scroll)
        ) {
            content()
        }
    }
}

// --------------------------------------------------------------- sheets

@Composable
private fun sheetSliderColors() = SliderDefaults.colors(
    thumbColor = VexelColors.Accent,
    activeTrackColor = VexelColors.Accent,
    inactiveTrackColor = VexelColors.SurfaceHighlight
)

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) VexelColors.Accent else VexelColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (active) Color.Black else VexelColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SheetHint(text: String) {
    Text(
        text = text,
        color = VexelColors.TextMuted,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
    )
}

@Composable
private fun SpeedSheet(clip: MediaClip?, onSpeed: (Float) -> Unit) {
    if (clip == null || clip.type != MediaType.VIDEO) {
        SheetHint("Speed works on video clips. Select one on the timeline.")
        return
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(formatSpeed(clip.speed), color = VexelColors.Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Clip length ${formatDurationMs(clip.trimmedDurationMs)}",
            color = VexelColors.TextSecondary,
            fontSize = 11.sp
        )
        // A logarithmic scale: half speed and double speed sit the same distance from normal.
        Slider(
            value = log2(clip.speed.coerceIn(0.25f, 4f)),
            onValueChange = { exponent ->
                val speed = if (abs(exponent) < 0.08f) 1f else 2f.pow(exponent)
                onSpeed((speed * 20f).roundToInt() / 20f)
            },
            valueRange = -2f..2f,
            colors = sheetSliderColors()
        )
        Row {
            listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f).forEach { preset ->
                Chip(formatSpeed(preset), abs(clip.speed - preset) < 0.001f) { onSpeed(preset) }
            }
        }
    }
}

@Composable
private fun VolumeSheet(clip: MediaClip?, onVolume: (Float) -> Unit, onToggleMute: () -> Unit) {
    if (clip == null || clip.type != MediaType.VIDEO) {
        SheetHint("Volume works on video clips. Select one on the timeline.")
        return
    }
    val level = if (clip.isMuted) 0f else clip.volume.coerceIn(0f, 1f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            "${(level * 100).roundToInt()}%",
            color = VexelColors.Accent,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Slider(value = level, onValueChange = onVolume, colors = sheetSliderColors())
        Chip(if (clip.isMuted) "Unmute" else "Mute", clip.isMuted, onToggleMute)
    }
}

@Composable
private fun DurationSheet(clip: MediaClip?, onDuration: (Long) -> Unit) {
    if (clip == null || clip.type != MediaType.IMAGE) {
        SheetHint("Duration works on photo clips. Select one on the timeline.")
        return
    }
    val seconds = clip.trimmedDurationMs / 1000f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            formatDurationMs(clip.trimmedDurationMs),
            color = VexelColors.Accent,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Slider(
            value = seconds,
            onValueChange = { onDuration((it * 10f).roundToLong() * 100L) },
            valueRange = 0.5f..max(15f, seconds),
            colors = sheetSliderColors()
        )
        Row {
            listOf(1L, 3L, 5L, 10L).forEach { preset ->
                Chip("${preset}s", clip.trimmedDurationMs == preset * 1000L) { onDuration(preset * 1000L) }
            }
        }
    }
}

@Composable
private fun RemoveSheet(
    viewModel: EditorViewModel,
    project: VideoProject,
    playhead: State<Long>,
    selectedClipId: String?
) {
    val selectedRemovalId by viewModel.selectedRemovalId.collectAsState()
    val pending by viewModel.pendingRemovalStrokes.collectAsState()
    val inputMode by viewModel.highlightInputMode.collectAsState()
    val brushRadius by viewModel.removalBrushRadius.collectAsState()
    val fillMode by viewModel.removalFillMode.collectAsState()
    val instant by viewModel.instantRemoveOnStroke.collectAsState()
    val allClips by viewModel.applyRemovalToAllClips.collectAsState()
    val clipIdAtLine by remember(project.clips) {
        derivedStateOf { project.clipAtTimelinePosition(playhead.value)?.clip?.id }
    }
    RemoveToolPanel(
        removals = project.activeRemovalsForClip(clipIdAtLine ?: selectedClipId),
        selectedRemovalId = selectedRemovalId,
        pendingStrokeCount = pending.size,
        inputMode = inputMode,
        brushRadiusFraction = brushRadius,
        fillMode = fillMode,
        instantRemove = instant,
        showAllClipsToggle = project.mode != ProjectMode.IMAGE_EDIT && project.clips.size > 1,
        applyToAllClips = allClips,
        onSelectInputMode = viewModel::setHighlightInputMode,
        onBrushRadiusChange = viewModel::setRemovalBrushRadius,
        onSelectFillMode = viewModel::setRemovalFillMode,
        onToggleInstantRemove = viewModel::setInstantRemoveOnStroke,
        onToggleApplyToAllClips = viewModel::setApplyRemovalToAllClips,
        onUndoStroke = viewModel::undoPendingRemovalStroke,
        onClearStrokes = viewModel::clearPendingRemovalStrokes,
        onApplyRemove = viewModel::commitPendingIconRemoval,
        onSelectRemoval = viewModel::selectRemovalRegion,
        onDeleteRemoval = viewModel::deleteRemovalRegion
    )
}

// -------------------------------------------------------------- dialogs

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VexelColors.SurfaceElevated,
        title = { Text("Rename project", color = VexelColors.TextPrimary) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
        },
        confirmButton = {
            TextButton(onClick = { onRename(name) }) { Text("Save", color = VexelColors.Accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = VexelColors.TextSecondary) }
        }
    )
}

@Composable
private fun ImportDialog(progress: ImportProgress) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = VexelColors.SurfaceElevated,
        title = { Text("Adding media", color = VexelColors.TextPrimary) },
        text = { ProgressBody(progress.label, progress.fraction) },
        confirmButton = {}
    )
}

@Composable
private fun ProgressBody(message: String, fraction: Float) {
    Column {
        Text(message, color = VexelColors.TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { fraction },
            color = VexelColors.Accent,
            trackColor = VexelColors.SurfaceHighlight,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text("${(fraction * 100).toInt()}%", color = VexelColors.Accent, fontSize = 12.sp)
    }
}

@Composable
private fun ExportDialog(state: ExportState, isImageMode: Boolean, onDismiss: () -> Unit) {
    when (state) {
        ExportState.Idle -> Unit
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            containerColor = VexelColors.SurfaceElevated,
            title = {
                Text(if (isImageMode) "Saving photo" else "Exporting video", color = VexelColors.TextPrimary)
            },
            text = { ProgressBody(state.message, state.progress) },
            confirmButton = {}
        )
        is ExportState.Success -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = VexelColors.SurfaceElevated,
            icon = {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VexelColors.Success)
            },
            title = { Text(if (isImageMode) "Photo saved" else "Video exported", color = VexelColors.TextPrimary) },
            text = {
                Text(
                    if (isImageMode) "Saved to Pictures/VexelCut." else "Saved to Movies/VexelCut.",
                    color = VexelColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Done", color = VexelColors.Accent) }
            }
        )
        is ExportState.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = VexelColors.SurfaceElevated,
            icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = VexelColors.Danger) },
            title = { Text("Export failed", color = VexelColors.TextPrimary) },
            text = { Text(state.message, color = VexelColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Close", color = VexelColors.Accent) }
            }
        )
    }
}
