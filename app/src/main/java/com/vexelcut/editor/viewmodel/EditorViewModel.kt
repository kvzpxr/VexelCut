package com.vexelcut.editor.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vexelcut.editor.data.ProjectRepository
import com.vexelcut.editor.media.MediaUtils
import com.vexelcut.editor.media.VideoExporter
import com.vexelcut.editor.model.AspectRatioPreset
import com.vexelcut.editor.model.AudioTrackConfig
import com.vexelcut.editor.model.CanvasBackgroundConfig
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.CanvasBackgroundPreset
import com.vexelcut.editor.model.ColorAdjustments
import com.vexelcut.editor.model.CoverConfig
import com.vexelcut.editor.model.DefaultCoverIcon
import com.vexelcut.editor.model.EditorTool
import com.vexelcut.editor.model.ExportState
import com.vexelcut.editor.model.FilterPreset
import com.vexelcut.editor.model.HighlightInputMode
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.ImportProgress
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaOverlay
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.ProjectMode
import com.vexelcut.editor.model.RemovalFillMode
import com.vexelcut.editor.model.RemovalStroke
import com.vexelcut.editor.model.StickerOverlay
import com.vexelcut.editor.model.TextOverlay
import com.vexelcut.editor.model.TextStylePreset
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.TransitionConfig
import com.vexelcut.editor.model.TransitionType
import com.vexelcut.editor.model.VideoEffectPreset
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.WatermarkMask
import com.vexelcut.editor.model.WatermarkMaskType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProjectRepository(application)

    private val _projects = MutableStateFlow<List<VideoProject>>(emptyList())
    val projects: StateFlow<List<VideoProject>> = _projects.asStateFlow()

    private val _project = MutableStateFlow(VideoProject())
    val project: StateFlow<VideoProject> = _project.asStateFlow()

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _selectedTextId = MutableStateFlow<String?>(null)
    val selectedTextId: StateFlow<String?> = _selectedTextId.asStateFlow()

    private val _selectedStickerId = MutableStateFlow<String?>(null)
    val selectedStickerId: StateFlow<String?> = _selectedStickerId.asStateFlow()

    private val _selectedOverlayId = MutableStateFlow<String?>(null)
    val selectedOverlayId: StateFlow<String?> = _selectedOverlayId.asStateFlow()

    private val _selectedWatermarkId = MutableStateFlow<String?>(null)
    val selectedWatermarkId: StateFlow<String?> = _selectedWatermarkId.asStateFlow()

    private val _pendingRemovalStrokes = MutableStateFlow<List<RemovalStroke>>(emptyList())
    val pendingRemovalStrokes: StateFlow<List<RemovalStroke>> = _pendingRemovalStrokes.asStateFlow()

    private val _highlightInputMode = MutableStateFlow(HighlightInputMode.BRUSH)
    val highlightInputMode: StateFlow<HighlightInputMode> = _highlightInputMode.asStateFlow()

    private val _removalBrushRadius = MutableStateFlow(0.032f)
    val removalBrushRadius: StateFlow<Float> = _removalBrushRadius.asStateFlow()

    private val _removalFillMode = MutableStateFlow(RemovalFillMode.AUTO)
    val removalFillMode: StateFlow<RemovalFillMode> = _removalFillMode.asStateFlow()

    private val _instantRemoveOnStroke = MutableStateFlow(false)
    val instantRemoveOnStroke: StateFlow<Boolean> = _instantRemoveOnStroke.asStateFlow()

    private val _applyRemovalToAllClips = MutableStateFlow(true)
    val applyRemovalToAllClips: StateFlow<Boolean> = _applyRemovalToAllClips.asStateFlow()

    private val _selectedRemovalId = MutableStateFlow<String?>(null)
    val selectedRemovalId: StateFlow<String?> = _selectedRemovalId.asStateFlow()

    private val _defaultWatermarkPath = MutableStateFlow<String?>(null)
    val defaultWatermarkPath: StateFlow<String?> = _defaultWatermarkPath.asStateFlow()

    // Saving: edits are written shortly after they stop, always one at a time.
    @OptIn(ExperimentalCoroutinesApi::class) // needed by older coroutines releases only
    private val saveDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var saveJob: Job? = null
    private var pendingSave: VideoProject? = null

    // Undo grouping: one drag or one slider sweep is one undo step.
    private var gestureStart: VideoProject? = null
    private var lastUndoKey: String? = null
    private var lastUndoAt = 0L

    private val _activeTool = MutableStateFlow(EditorTool.EDIT)
    val activeTool: StateFlow<EditorTool> = _activeTool.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _selectedTransitionIndex = MutableStateFlow<Int?>(null)
    val selectedTransitionIndex: StateFlow<Int?> = _selectedTransitionIndex.asStateFlow()

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    private val _importProgress = MutableStateFlow<ImportProgress?>(null)
    val importProgress: StateFlow<ImportProgress?> = _importProgress.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val undoStack = ArrayDeque<VideoProject>()
    private val redoStack = ArrayDeque<VideoProject>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repository.loadProjects() }
            val defaultWm = withContext(Dispatchers.IO) { repository.getDefaultWatermarkPath() }
            _projects.value = loaded
            _defaultWatermarkPath.value = defaultWm
        }
    }

    fun refreshProjects() {
        viewModelScope.launch {
            flushPendingSave()
            _projects.value = withContext(saveDispatcher) { repository.loadProjects() }
        }
    }

    fun createProjectWithMedia(
        mode: ProjectMode,
        uris: List<Uri>,
        onReady: () -> Unit
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            val total = uris.size
            val imported = mutableListOf<MediaClip>()
            _importProgress.value = ImportProgress(0, total, "Preparing media...")
            try {
                uris.forEachIndexed { idx, uri ->
                    _importProgress.value = ImportProgress(idx, total, "Loading item ${idx + 1} of $total...")
                    imported.add(MediaUtils.inspectMediaUri(context, uri))
                    _importProgress.value = ImportProgress(idx + 1, total, "Loaded ${idx + 1} of $total")
                }
            } finally {
                _importProgress.value = null
            }
            if (imported.isEmpty()) return@launch
            val prefix = if (mode == ProjectMode.IMAGE_EDIT) "Photo" else "Video"
            val fresh = VideoProject(
                name = "$prefix ${_projects.value.size + 1}",
                mode = mode,
                clips = imported
            )
            flushPendingSave()
            resetEditorState(fresh)
            withContext(saveDispatcher) { repository.saveProject(fresh) }
            refreshProjects()
            onReady()
        }
    }

    fun openProject(projectId: String) {
        val found = _projects.value.firstOrNull { it.id == projectId }
            ?: repository.loadProjects().firstOrNull { it.id == projectId }
            ?: return
        resetEditorState(found)
    }

    private fun resetEditorState(opened: VideoProject) {
        _project.value = opened
        _selectedClipId.value = if (opened.mode == ProjectMode.IMAGE_EDIT) opened.clips.firstOrNull()?.id else null
        _selectedTextId.value = null
        _selectedStickerId.value = null
        _selectedOverlayId.value = null
        _selectedWatermarkId.value = null
        _selectedRemovalId.value = null
        _selectedTransitionIndex.value = null
        _pendingRemovalStrokes.value = emptyList()
        _playheadMs.value = 0L
        _isPlaying.value = false
        _activeTool.value = EditorTool.EDIT
        clearHistory()
    }

    fun deleteProject(projectId: String) {
        if (pendingSave?.id == projectId) {
            saveJob?.cancel()
            pendingSave = null
        }
        _projects.value = _projects.value.filterNot { it.id == projectId }
        viewModelScope.launch(saveDispatcher) { repository.deleteProject(projectId) }
    }

    fun renameProject(projectId: String, newName: String) {
        val name = newName.trim().ifBlank { "Untitled" }
        if (_project.value.id == projectId) {
            mutateProject(recordUndo = true) { it.copy(name = name) }
            return
        }
        val renamed = _projects.value.firstOrNull { it.id == projectId }?.copy(name = name) ?: return
        _projects.value = _projects.value.map { if (it.id == projectId) renamed else it }
        viewModelScope.launch(saveDispatcher) { repository.saveProject(renamed) }
    }

    fun selectTool(tool: EditorTool) {
        if (tool == EditorTool.SPLIT) {
            splitSelectedClipAtPlayhead()
            return
        }
        if (tool == EditorTool.REMOVE) {
            setPlaying(false)
            _selectedTextId.value = null
            _selectedOverlayId.value = null
            _selectedWatermarkId.value = null
        }
        _activeTool.value = tool
    }

    /** Only one thing is selected at a time, as on the timeline. */
    fun clearSelection() {
        if (_project.value.mode != ProjectMode.IMAGE_EDIT) _selectedClipId.value = null
        _selectedTextId.value = null
        _selectedStickerId.value = null
        _selectedOverlayId.value = null
        _selectedWatermarkId.value = null
    }

    fun selectClip(clipId: String?) {
        if (clipId != null) clearSelection()
        _selectedClipId.value = clipId
    }

    /** Clip tools act on the selected clip, or else on the clip under the line. */
    fun ensureClipSelected() {
        if (_project.value.clips.any { it.id == _selectedClipId.value }) return
        _project.value.clipAtTimelinePosition(_playheadMs.value)?.clip?.id?.let { selectClip(it) }
    }

    fun selectText(textId: String?) {
        if (textId != null) clearSelection()
        _selectedTextId.value = textId
    }

    fun selectSticker(stickerId: String?) {
        if (stickerId != null) clearSelection()
        _selectedStickerId.value = stickerId
    }

    fun selectOverlay(overlayId: String?) {
        if (overlayId != null) clearSelection()
        _selectedOverlayId.value = overlayId
    }

    fun selectWatermarkMask(maskId: String?) {
        if (maskId != null) clearSelection()
        _selectedWatermarkId.value = maskId
    }

    fun selectTransitionAfterClip(clipIndex: Int) {
        _selectedTransitionIndex.value = clipIndex
        _activeTool.value = EditorTool.TRANSITION
    }

    fun setPlaying(playing: Boolean) {
        if (playing) {
            if (_project.value.clips.isEmpty()) return
            if (_playheadMs.value >= _project.value.totalDurationMs - 50L) _playheadMs.value = 0L
        }
        _isPlaying.value = playing
    }

    fun togglePlayback() = setPlaying(!_isPlaying.value)

    fun seekTo(positionMs: Long) {
        val max = _project.value.totalDurationMs.coerceAtLeast(0L)
        _playheadMs.value = positionMs.coerceIn(0L, max)
    }

    /** The preview player is the clock while playing. */
    fun onPlaybackPosition(positionMs: Long) {
        if (_isPlaying.value) seekTo(positionMs)
    }

    fun onPlaybackEnded() {
        _isPlaying.value = false
        _playheadMs.value = _project.value.totalDurationMs
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun resetExportState() {
        _exportState.value = ExportState.Idle
    }

    // --- Media Import (Multiple Videos / Photos with live progress) ---
    fun addMediaUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            val total = uris.size
            val imported = mutableListOf<MediaClip>()
            _importProgress.value = ImportProgress(0, total, "Preparing media...")
            try {
                uris.forEachIndexed { idx, uri ->
                    _importProgress.value = ImportProgress(idx, total, "Importing item ${idx + 1} of $total...")
                    imported.add(MediaUtils.inspectMediaUri(context, uri))
                    _importProgress.value = ImportProgress(idx + 1, total, "Imported ${idx + 1} of $total")
                }
            } finally {
                _importProgress.value = null
            }
            if (imported.isEmpty()) return@launch
            mutateProject(recordUndo = true) { current ->
                current.copy(clips = current.clips + imported)
            }
            if (_selectedClipId.value == null) {
                _selectedClipId.value = imported.firstOrNull()?.id
            }
            _toastMessage.value = "Added ${imported.size} clip${if (imported.size == 1) "" else "s"}"
        }
    }

    // --- Reorder ---
    fun reorderClip(fromIndex: Int, toIndex: Int) {
        mutateProject(recordUndo = true) { current ->
            if (fromIndex !in current.clips.indices || toIndex !in current.clips.indices || fromIndex == toIndex) {
                return@mutateProject current
            }
            val list = current.clips.toMutableList()
            val moved = list.removeAt(fromIndex)
            list.add(toIndex, moved)
            current.copy(clips = list)
        }
    }

    // --- Split exactly at the line ---
    fun splitSelectedClipAtPlayhead() {
        setPlaying(false)
        val info = _project.value.clipAtTimelinePosition(_playheadMs.value)
        if (info == null) {
            _toastMessage.value = "Add a clip first"
            return
        }
        val splitSourceMs = TimelineMath.splitPoint(info.clip, info.localPositionMs)
        if (splitSourceMs == null) {
            _toastMessage.value = "Move the line further inside the clip to split"
            return
        }
        val first = info.clip.copy(
            trimEndMs = splitSourceMs,
            transitionAfter = TransitionConfig(TransitionType.NONE, 500L)
        )
        val second = info.clip.copy(id = UUID.randomUUID().toString(), trimStartMs = splitSourceMs)
        mutateProject(recordUndo = true) { current ->
            val list = current.clips.toMutableList()
            val index = list.indexOfFirst { it.id == info.clip.id }
            if (index < 0) return@mutateProject current
            list[index] = first
            list.add(index + 1, second)
            current.copy(clips = list).withRemovalsCopied(from = info.clip.id, to = second.id)
        }
        selectClip(second.id)
    }

    fun duplicateSelectedClip() {
        val targetId = _selectedClipId.value ?: return
        val original = _project.value.clips.firstOrNull { it.id == targetId } ?: return
        val copy = original.copy(id = UUID.randomUUID().toString())
        mutateProject(recordUndo = true) { current ->
            val list = current.clips.toMutableList()
            list.add(list.indexOfFirst { it.id == targetId } + 1, copy)
            current.copy(clips = list).withRemovalsCopied(from = targetId, to = copy.id)
        }
        _selectedClipId.value = copy.id
    }

    /** Objects removed from one clip only stay removed on its copy or second half. */
    private fun VideoProject.withRemovalsCopied(from: String, to: String): VideoProject {
        val carried = iconRemovals.filter { it.clipId == from && !it.applyToAllClips }
            .map { it.copy(id = UUID.randomUUID().toString(), clipId = to) }
        return if (carried.isEmpty()) this else copy(iconRemovals = iconRemovals + carried)
    }

    fun deleteSelectedClip() {
        val targetId = _selectedClipId.value ?: return
        mutateProject(recordUndo = true) { current ->
            current.copy(clips = current.clips.filterNot { it.id == targetId })
        }
        _selectedClipId.value = null
        seekTo(_playheadMs.value)
        _toastMessage.value = "Clip deleted - Undo brings it back"
    }

    // --- Trimming (between beginGesture and endGesture) ---
    fun trimClip(clipId: String, trim: TimelineMath.Trim) {
        mutateProject(recordUndo = true) { current ->
            current.copy(clips = current.clips.map { if (it.id == clipId) TimelineMath.withTrim(it, trim) else it })
        }
    }

    fun updateClipSpeed(speed: Float) {
        updateSelectedClip(coalesceKey = "speed") { it.copy(speed = speed.coerceIn(0.25f, 4f)) }
        seekTo(_playheadMs.value)
    }

    fun updateClipVolume(volume: Float) {
        updateSelectedClip(coalesceKey = "volume") {
            it.copy(volume = volume.coerceIn(0f, 1f), isMuted = volume <= 0.01f)
        }
    }

    fun toggleClipMute() {
        updateSelectedClip { if (it.isMuted || it.volume <= 0.01f) it.unmuted() else it.copy(isMuted = true) }
    }

    private fun MediaClip.unmuted() = copy(isMuted = false, volume = if (volume <= 0.01f) 1f else volume)

    fun toggleMuteAllClips() {
        val videos = _project.value.clips.filter { it.type == MediaType.VIDEO }
        if (videos.isEmpty()) return
        val mute = videos.any { !it.isMuted }
        mutateProject(recordUndo = true) { current ->
            current.copy(
                clips = current.clips.map {
                    when {
                        it.type != MediaType.VIDEO -> it
                        mute -> it.copy(isMuted = true)
                        else -> it.unmuted()
                    }
                }
            )
        }
        _toastMessage.value = if (mute) "Clip sound off" else "Clip sound on"
    }

    fun updateImageDuration(clipId: String, newDurationMs: Long) {
        val clamped = newDurationMs.coerceIn(TimelineMath.MIN_CLIP_SOURCE_MS, TimelineMath.MAX_IMAGE_MS)
        mutateProject(recordUndo = true, coalesceKey = "duration:$clipId") { current ->
            current.copy(clips = current.clips.map { clip ->
                if (clip.id == clipId && clip.type == MediaType.IMAGE) {
                    clip.copy(sourceDurationMs = clamped, trimStartMs = 0L, trimEndMs = clamped)
                } else clip
            })
        }
        seekTo(_playheadMs.value)
    }

    fun rotateSelectedClip() {
        updateSelectedClip { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    // --- Color Adjustments & Filters ---
    fun updateAdjustments(transform: (ColorAdjustments) -> ColorAdjustments) {
        updateSelectedClip(coalesceKey = "adjust") { clip ->
            clip.copy(adjustments = transform(clip.adjustments))
        }
    }

    fun applyAdjustmentsToAllClips() {
        val source = _project.value.clips.firstOrNull { it.id == _selectedClipId.value }?.adjustments ?: return
        mutateProject(recordUndo = true) { current ->
            current.copy(clips = current.clips.map { it.copy(adjustments = source) })
        }
        _toastMessage.value = "Applied color grading to all clips"
    }

    fun resetClipAdjustments() {
        updateSelectedClip { it.copy(adjustments = ColorAdjustments()) }
    }

    fun selectFilterPreset(preset: FilterPreset) {
        updateSelectedClip { clip ->
            clip.copy(adjustments = clip.adjustments.copy(filterPreset = preset))
        }
    }

    fun autoEnhanceSelectedClip() {
        updateSelectedClip { clip ->
            clip.copy(
                adjustments = clip.adjustments.copy(
                    brightness = 0.06f,
                    contrast = 1.14f,
                    saturation = 1.18f,
                    exposure = 0.08f,
                    highlights = -0.10f,
                    shadows = 0.16f,
                    sharpness = 0.25f
                )
            )
        }
        _toastMessage.value = "Auto enhanced colors & lighting"
    }

    // --- Video Effects ---
    fun selectEffectPreset(preset: VideoEffectPreset) {
        updateSelectedClip { clip ->
            clip.copy(effectPreset = preset)
        }
    }

    fun updateEffectIntensity(intensity: Float) {
        updateSelectedClip(coalesceKey = "effect") { clip ->
            clip.copy(effectIntensity = intensity.coerceIn(0f, 1f))
        }
    }

    // --- Canvas Background (Fit vs Crop + Solid/Gradient) ---
    fun updateCanvasBackground(transform: (CanvasBackgroundConfig) -> CanvasBackgroundConfig) {
        mutateProject(recordUndo = true) { current ->
            current.copy(canvasBackground = transform(current.canvasBackground))
        }
    }

    // --- Extract Frame Snapshot ---
    fun saveCurrentFrameSnapshot() {
        viewModelScope.launch {
            val result = MediaUtils.extractAndSaveFrameSnapshot(
                context = getApplication(),
                project = _project.value,
                playheadMs = _playheadMs.value
            )
            _toastMessage.value = result.fold(
                onSuccess = { "Frame saved to Pictures/VexelCut" },
                onFailure = { it.message ?: "Could not save frame" }
            )
        }
    }

    // --- Stickers ---
    /** New captions and stickers start at the line, but never so late that they cannot be seen. */
    private fun newItemStart(): Long =
        _playheadMs.value.coerceAtMost((_project.value.totalDurationMs - 1000L).coerceAtLeast(0L))

    fun addSticker(emoji: String) {
        val start = newItemStart()
        val total = _project.value.totalDurationMs.coerceAtLeast(3000L)
        val end = if (_project.value.mode == ProjectMode.IMAGE_EDIT) {
            total
        } else {
            (start + 3000L).coerceAtMost(total).coerceAtLeast(start + 800L)
        }
        val sticker = StickerOverlay(
            emoji = emoji,
            startTimeMs = start,
            endTimeMs = end
        )
        mutateProject(recordUndo = true) { current ->
            current.copy(stickerOverlays = current.stickerOverlays + sticker)
        }
        selectSticker(sticker.id)
    }

    fun updateSticker(id: String, coalesce: Boolean = false, transform: (StickerOverlay) -> StickerOverlay) {
        mutateProject(recordUndo = true, coalesceKey = if (coalesce) "sticker:$id" else null) { current ->
            current.copy(
                stickerOverlays = current.stickerOverlays.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun deleteSticker(id: String) {
        mutateProject(recordUndo = true) { current ->
            current.copy(stickerOverlays = current.stickerOverlays.filterNot { it.id == id })
        }
        if (_selectedStickerId.value == id) _selectedStickerId.value = null
    }

    // --- Transitions between Clips ---
    fun updateTransition(clipIndex: Int, config: TransitionConfig) {
        mutateProject(recordUndo = true) { current ->
            if (clipIndex !in 0 until current.clips.lastIndex) return@mutateProject current
            val list = current.clips.toMutableList()
            list[clipIndex] = list[clipIndex].copy(transitionAfter = config)
            current.copy(clips = list)
        }
    }

    fun applyTransitionToAll(config: TransitionConfig) {
        mutateProject(recordUndo = true) { current ->
            val list = current.clips.mapIndexed { idx, clip ->
                if (idx < current.clips.lastIndex) clip.copy(transitionAfter = config) else clip
            }
            current.copy(clips = list)
        }
        _toastMessage.value = "Applied ${config.type.label} to all cuts"
    }

    // --- Text / Captions ---
    fun addTextOverlay(preset: TextStylePreset = TextStylePreset.CLASSIC, defaultText: String = "Add your text") {
        val start = newItemStart()
        val total = _project.value.totalDurationMs.coerceAtLeast(3000L)
        val end = (start + 3000L).coerceAtMost(total).coerceAtLeast(start + 800L)
        val overlay = TextOverlay(
            text = defaultText,
            startTimeMs = start,
            endTimeMs = end,
            colorArgb = preset.textColor,
            backgroundColorArgb = preset.backgroundColor,
            hasBackground = preset.hasBackground,
            hasStroke = preset.hasStroke,
            isBold = preset.isBold,
            preset = preset
        )
        mutateProject(recordUndo = true) { current ->
            current.copy(textOverlays = current.textOverlays + overlay)
        }
        selectText(overlay.id)
    }

    fun updateTextOverlay(id: String, coalesce: Boolean = false, transform: (TextOverlay) -> TextOverlay) {
        mutateProject(recordUndo = true, coalesceKey = if (coalesce) "text:$id" else null) { current ->
            current.copy(
                textOverlays = current.textOverlays.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun deleteTextOverlay(id: String) {
        mutateProject(recordUndo = true) { current ->
            current.copy(textOverlays = current.textOverlays.filterNot { it.id == id })
        }
        if (_selectedTextId.value == id) _selectedTextId.value = null
    }

    // --- Media Overlays (Image / Video placed ON TOP of main canvas) ---
    fun addMediaOverlay(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val inspected = MediaUtils.inspectMediaUri(ctx, uri)
            val isImageMode = _project.value.mode == ProjectMode.IMAGE_EDIT
            val start = if (isImageMode) 0L else _playheadMs.value
            val total = if (isImageMode) 3000L else _project.value.totalDurationMs.coerceAtLeast(3000L)
            val end = if (isImageMode) total else (start + inspected.sourceDurationMs.coerceAtMost(total - start).coerceAtLeast(1000L)).coerceAtMost(total)
            val overlay = MediaOverlay(
                uriString = inspected.uriString,
                type = inspected.type,
                name = inspected.name,
                startTimeMs = start,
                endTimeMs = end
            )
            mutateProject(recordUndo = true) { current ->
                current.copy(mediaOverlays = current.mediaOverlays + overlay)
            }
            selectOverlay(overlay.id)
            _toastMessage.value = "Added ${if (overlay.type == MediaType.VIDEO) "video" else "image"} overlay"
        }
    }

    fun updateMediaOverlay(id: String, coalesce: Boolean = false, transform: (MediaOverlay) -> MediaOverlay) {
        mutateProject(recordUndo = true, coalesceKey = if (coalesce) "overlay:$id" else null) { current ->
            current.copy(
                mediaOverlays = current.mediaOverlays.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun deleteMediaOverlay(id: String) {
        mutateProject(recordUndo = true) { current ->
            current.copy(mediaOverlays = current.mediaOverlays.filterNot { it.id == id })
        }
        if (_selectedOverlayId.value == id) _selectedOverlayId.value = null
    }

    // --- Timing bars on the timeline (between beginGesture and endGesture) ---
    fun retimeText(id: String, range: TimelineMath.Range) =
        updateTextOverlay(id) { it.copy(startTimeMs = range.startMs, endTimeMs = range.endMs) }

    fun retimeSticker(id: String, range: TimelineMath.Range) =
        updateSticker(id) { it.copy(startTimeMs = range.startMs, endTimeMs = range.endMs) }

    fun retimeOverlay(id: String, range: TimelineMath.Range) =
        updateMediaOverlay(id) { it.copy(startTimeMs = range.startMs, endTimeMs = range.endMs) }

    fun duplicateSelectedItem() {
        val current = _project.value
        current.textOverlays.firstOrNull { it.id == _selectedTextId.value }?.let { item ->
            val copy = item.copy(id = UUID.randomUUID().toString(), yFraction = (item.yFraction - 0.08f).coerceAtLeast(0.08f))
            mutateProject(recordUndo = true) { it.copy(textOverlays = it.textOverlays + copy) }
            selectText(copy.id)
            return
        }
        current.stickerOverlays.firstOrNull { it.id == _selectedStickerId.value }?.let { item ->
            val copy = item.copy(id = UUID.randomUUID().toString(), xFraction = (item.xFraction + 0.1f).coerceAtMost(0.95f))
            mutateProject(recordUndo = true) { it.copy(stickerOverlays = it.stickerOverlays + copy) }
            selectSticker(copy.id)
        }
    }

    // --- Smart Highlight Icon / Object Removal Tool ---
    fun setHighlightInputMode(mode: HighlightInputMode) {
        _highlightInputMode.value = mode
    }

    fun setRemovalBrushRadius(radiusFraction: Float) {
        _removalBrushRadius.value = radiusFraction.coerceIn(0.01f, 0.10f)
    }

    fun setRemovalFillMode(mode: RemovalFillMode) {
        _removalFillMode.value = mode
        val selId = _selectedRemovalId.value
        if (selId != null && _pendingRemovalStrokes.value.isEmpty()) {
            updateRemovalRegion(selId, recordUndo = true) { it.copy(fillMode = mode) }
        }
    }

    fun setInstantRemoveOnStroke(instant: Boolean) {
        _instantRemoveOnStroke.value = instant
        if (instant && _pendingRemovalStrokes.value.isNotEmpty()) {
            commitPendingIconRemoval()
        } else {
            _toastMessage.value = if (instant) {
                "Instant mode ON: erases as soon as you lift your finger"
            } else {
                "Instant mode OFF: highlight multiple strokes, then tap Remove"
            }
        }
    }

    fun setApplyRemovalToAllClips(allClips: Boolean) {
        _applyRemovalToAllClips.value = allClips
        val selId = _selectedRemovalId.value
        if (selId != null && _pendingRemovalStrokes.value.isEmpty()) {
            val activeClip = _project.value.clipAtTimelinePosition(_playheadMs.value)?.clip?.id ?: _selectedClipId.value
            updateRemovalRegion(selId, recordUndo = true) {
                it.copy(applyToAllClips = allClips, clipId = if (allClips) null else (it.clipId ?: activeClip))
            }
        }
    }

    fun addPendingRemovalStroke(stroke: RemovalStroke) {
        if (stroke.points.isEmpty()) return
        if (_instantRemoveOnStroke.value) {
            commitStrokesAsRemoval(listOf(stroke))
        } else {
            _selectedRemovalId.value = null
            _pendingRemovalStrokes.value = _pendingRemovalStrokes.value + stroke
        }
    }

    fun undoPendingRemovalStroke() {
        val current = _pendingRemovalStrokes.value
        if (current.isNotEmpty()) {
            _pendingRemovalStrokes.value = current.dropLast(1)
        }
    }

    fun clearPendingRemovalStrokes() {
        _pendingRemovalStrokes.value = emptyList()
    }

    fun commitPendingIconRemoval() {
        val strokes = _pendingRemovalStrokes.value
        if (strokes.isEmpty()) {
            _toastMessage.value = "Highlight the icon or object on the canvas first"
            return
        }
        commitStrokesAsRemoval(strokes)
        _pendingRemovalStrokes.value = emptyList()
    }

    private fun commitStrokesAsRemoval(strokes: List<RemovalStroke>) {
        val proj = _project.value
        if (proj.clips.isEmpty()) return
        val isSingleImage = proj.mode == ProjectMode.IMAGE_EDIT || proj.clips.size <= 1
        val allClips = isSingleImage || _applyRemovalToAllClips.value
        val activeClipId = proj.clipAtTimelinePosition(_playheadMs.value)?.clip?.id ?: _selectedClipId.value
        val region = IconRemovalRegion(
            strokes = strokes,
            fillMode = _removalFillMode.value,
            clipId = if (allClips) null else activeClipId,
            applyToAllClips = allClips
        )
        mutateProject(recordUndo = true) { current ->
            current.copy(iconRemovals = current.iconRemovals + region)
        }
        _selectedRemovalId.value = region.id
        _toastMessage.value = when (_removalFillMode.value) {
            RemovalFillMode.AUTO -> "Removed icon using smart underneath/nearby fill"
            RemovalFillMode.TRANSPARENT_UNDERNEATH -> "Recovered underneath color behind transparent icon"
            RemovalFillMode.NEARBY_COLOR -> "Filled icon area with nearby colors"
        }
    }

    fun selectRemovalRegion(id: String?) {
        _selectedRemovalId.value = id
        if (id != null) {
            val found = _project.value.iconRemovals.firstOrNull { it.id == id }
            if (found != null) {
                _removalFillMode.value = found.fillMode
                _applyRemovalToAllClips.value = found.applyToAllClips || found.clipId == null
            }
        }
    }

    fun updateRemovalRegion(
        id: String,
        recordUndo: Boolean = true,
        transform: (IconRemovalRegion) -> IconRemovalRegion
    ) {
        mutateProject(recordUndo = recordUndo) { current ->
            current.copy(
                iconRemovals = current.iconRemovals.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun deleteRemovalRegion(id: String) {
        mutateProject(recordUndo = true) { current ->
            current.copy(iconRemovals = current.iconRemovals.filterNot { it.id == id })
        }
        if (_selectedRemovalId.value == id) {
            _selectedRemovalId.value = null
        }
    }

    // --- Watermark Removal / Icon Cover Tool ---
    fun addWatermarkMask(
        type: WatermarkMaskType = WatermarkMaskType.BLUR,
        defaultIcon: DefaultCoverIcon = DefaultCoverIcon.VEXEL,
        customImageUri: String? = null
    ) {
        val isSquare = type == WatermarkMaskType.DEFAULT_ICON || type == WatermarkMaskType.CUSTOM_PIC
        val mask = WatermarkMask(
            type = type,
            widthFraction = if (isSquare) 0.16f else 0.28f,
            heightFraction = if (isSquare) 0.10f else 0.09f,
            defaultIcon = defaultIcon,
            customImageUri = customImageUri
        )
        mutateProject(recordUndo = true) { current ->
            current.copy(watermarkMasks = current.watermarkMasks + mask)
        }
        selectWatermarkMask(mask.id)
        _toastMessage.value = "Drag the box over the watermark to cover it"
    }

    fun updateWatermarkMask(id: String, coalesce: Boolean = false, transform: (WatermarkMask) -> WatermarkMask) {
        mutateProject(recordUndo = true, coalesceKey = if (coalesce) "mask:$id" else null) { current ->
            current.copy(
                watermarkMasks = current.watermarkMasks.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun deleteWatermarkMask(id: String) {
        mutateProject(recordUndo = true) { current ->
            current.copy(watermarkMasks = current.watermarkMasks.filterNot { it.id == id })
        }
        if (_selectedWatermarkId.value == id) _selectedWatermarkId.value = null
    }

    /**
     * Copies the user's uploaded watermark cover image into app storage so it is
     * permanently saved as the default cover pic (no permission loss across restarts).
     */
    fun saveAndApplyDefaultWatermarkPic(uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                repository.saveDefaultWatermarkFromUri(uri)
            } ?: uri.toString()
            _defaultWatermarkPath.value = savedPath
            val fileUri = if (savedPath.startsWith("/")) Uri.fromFile(java.io.File(savedPath)).toString() else savedPath
            val currentWmId = _selectedWatermarkId.value
            if (currentWmId != null && _activeTool.value == EditorTool.WATERMARK) {
                updateWatermarkMask(currentWmId) { m ->
                    m.copy(type = WatermarkMaskType.CUSTOM_PIC, customImageUri = fileUri)
                }
            } else {
                addWatermarkMask(
                    type = WatermarkMaskType.CUSTOM_PIC,
                    customImageUri = fileUri
                )
            }
            _toastMessage.value = "Saved as default watermark cover pic"
        }
    }

    fun applySavedDefaultWatermarkPic() {
        val savedPath = _defaultWatermarkPath.value ?: return
        val fileUri = Uri.fromFile(java.io.File(savedPath)).toString()
        val currentWmId = _selectedWatermarkId.value
        if (currentWmId != null && _activeTool.value == EditorTool.WATERMARK) {
            updateWatermarkMask(currentWmId) { m ->
                m.copy(type = WatermarkMaskType.CUSTOM_PIC, customImageUri = fileUri)
            }
        } else {
            addWatermarkMask(
                type = WatermarkMaskType.CUSTOM_PIC,
                customImageUri = fileUri
            )
        }
    }

    // --- Aspect Ratio ---
    fun updateAspectRatio(preset: AspectRatioPreset) {
        mutateProject(recordUndo = true) { it.copy(aspectRatio = preset) }
    }

    // --- Cover ---
    fun updateCover(transform: (CoverConfig) -> CoverConfig) {
        mutateProject(recordUndo = false) { it.copy(cover = transform(it.cover)) }
    }

    fun saveCoverThumbnail() {
        viewModelScope.launch {
            val saved = MediaUtils.renderAndSaveCover(
                getApplication(),
                _project.value,
                _project.value.cover
            )
            if (saved != null) {
                mutateProject(recordUndo = false) { it.copy(cover = it.cover.copy(savedCoverPath = saved)) }
                _toastMessage.value = "Cover saved!"
            } else {
                _toastMessage.value = "Add a clip or image first"
            }
        }
    }

    // --- Background Audio ---
    fun setBackgroundAudio(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val name = MediaUtils.queryDisplayName(ctx, uri) ?: "Audio Track"
            val local = MediaUtils.importAudio(ctx, uri)
            val dur = MediaUtils.extractAudioDurationMs(ctx, local)
            mutateProject(recordUndo = true) { current ->
                current.copy(
                    backgroundAudio = AudioTrackConfig(
                        uriString = local.toString(),
                        name = name,
                        volume = current.backgroundAudio.volume,
                        durationMs = dur
                    )
                )
            }
            _toastMessage.value = "Added music: $name"
        }
    }

    fun updateBackgroundAudioVolume(volume: Float) {
        mutateProject(recordUndo = true, coalesceKey = "music") { current ->
            current.copy(backgroundAudio = current.backgroundAudio.copy(volume = volume.coerceIn(0f, 1f)))
        }
    }

    fun removeBackgroundAudio() {
        mutateProject(recordUndo = true) { it.copy(backgroundAudio = AudioTrackConfig()) }
    }

    // --- Export (Photo JPEG for IMAGE_EDIT, 1080p MP4 for VIDEO_CREATION) ---
    fun startExport() {
        _isPlaying.value = false
        val proj = _project.value
        if (proj.clips.isEmpty()) {
            _toastMessage.value = "Please import a photo or video first"
            return
        }
        viewModelScope.launch {
            if (proj.mode == ProjectMode.IMAGE_EDIT) {
                _exportState.value = ExportState.Running(0.25f, "Saving edited photo...")
                val result = MediaUtils.exportEditedImage(getApplication(), proj)
                _exportState.value = result.fold(
                    onSuccess = { path -> ExportState.Success(path, path) },
                    onFailure = { ExportState.Error(it.message ?: "Failed to save image") }
                )
            } else {
                if (proj.mediaOverlays.any { it.type == MediaType.VIDEO }) {
                    _toastMessage.value = "Video overlays are not included in exports yet"
                }
                _exportState.value = ExportState.Running(0.02f, "Preparing export...")
                val result = VideoExporter.exportProject(
                    context = getApplication(),
                    project = proj
                ) { progress, msg ->
                    _exportState.value = ExportState.Running(progress, msg)
                }
                _exportState.value = result.fold(
                    onSuccess = { (videoPath, coverPath) -> ExportState.Success(videoPath, coverPath) },
                    onFailure = { ExportState.Error(it.message ?: "Export failed") }
                )
            }
        }
    }

    // --- Undo / Redo ---
    fun beginGesture() {
        if (gestureStart == null) gestureStart = _project.value
    }

    fun endGesture() {
        val before = gestureStart ?: return
        gestureStart = null
        lastUndoKey = null
        if (before.copy(updatedAt = 0L) != _project.value.copy(updatedAt = 0L)) pushUndo(before)
    }

    fun undo() {
        endGesture()
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_project.value)
        restore(previous)
    }

    fun redo() {
        endGesture()
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_project.value)
        restore(next)
    }

    private fun restore(snapshot: VideoProject) {
        setPlaying(false)
        lastUndoKey = null
        publish(snapshot.copy(updatedAt = System.currentTimeMillis()))
        // Drop selections that point at something the restored project no longer has.
        if (snapshot.clips.none { it.id == _selectedClipId.value }) {
            _selectedClipId.value = if (snapshot.mode == ProjectMode.IMAGE_EDIT) snapshot.clips.firstOrNull()?.id else null
        }
        if (snapshot.textOverlays.none { it.id == _selectedTextId.value }) _selectedTextId.value = null
        if (snapshot.stickerOverlays.none { it.id == _selectedStickerId.value }) _selectedStickerId.value = null
        if (snapshot.mediaOverlays.none { it.id == _selectedOverlayId.value }) _selectedOverlayId.value = null
        if (snapshot.watermarkMasks.none { it.id == _selectedWatermarkId.value }) _selectedWatermarkId.value = null
        seekTo(_playheadMs.value)
        syncUndoRedoFlags()
    }

    private fun pushUndo(snapshot: VideoProject) {
        undoStack.addLast(snapshot)
        if (undoStack.size > 50) undoStack.removeFirst()
        redoStack.clear()
        syncUndoRedoFlags()
    }

    private fun clearHistory() {
        undoStack.clear()
        redoStack.clear()
        gestureStart = null
        lastUndoKey = null
        syncUndoRedoFlags()
    }

    private fun syncUndoRedoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun updateSelectedClip(coalesceKey: String? = null, transform: (MediaClip) -> MediaClip) {
        val targetId = _selectedClipId.value ?: return
        mutateProject(recordUndo = true, coalesceKey = coalesceKey?.let { "$it:$targetId" }) { current ->
            current.copy(clips = current.clips.map { if (it.id == targetId) transform(it) else it })
        }
    }

    private fun mutateProject(
        recordUndo: Boolean,
        coalesceKey: String? = null,
        transform: (VideoProject) -> VideoProject
    ) {
        val current = _project.value
        val changed = transform(current)
        if (changed == current) return
        if (recordUndo && gestureStart == null) {
            val now = SystemClock.elapsedRealtime()
            val sameSweep = coalesceKey != null && coalesceKey == lastUndoKey &&
                now - lastUndoAt < 1_000L && undoStack.isNotEmpty()
            if (sameSweep) {
                redoStack.clear()
                syncUndoRedoFlags()
            } else {
                pushUndo(current)
            }
            lastUndoKey = coalesceKey
            lastUndoAt = now
        }
        publish(changed.copy(updatedAt = System.currentTimeMillis()))
    }

    private fun publish(next: VideoProject) {
        _project.value = next
        // Update the in-memory list at once and write to disk shortly after, off the UI thread.
        val list = _projects.value.toMutableList()
        val existing = list.indexOfFirst { it.id == next.id }
        if (existing >= 0) list[existing] = next else list.add(0, next)
        _projects.value = list
        saveJob?.cancel()
        pendingSave?.takeIf { it.id != next.id }?.let { other ->
            viewModelScope.launch(saveDispatcher) { repository.saveProject(other) }
        }
        pendingSave = next
        saveJob = viewModelScope.launch {
            delay(350L)
            pendingSave = null
            withContext(saveDispatcher) { repository.saveProject(next) }
        }
    }

    /** Writes a waiting edit straight away, for when the app leaves the screen. */
    fun saveNow() {
        viewModelScope.launch { flushPendingSave() }
    }

    private suspend fun flushPendingSave() {
        val waiting = pendingSave ?: return
        saveJob?.cancel()
        pendingSave = null
        withContext(saveDispatcher) { repository.saveProject(waiting) }
    }
}
