package com.vexelcut.editor.data

import android.content.Context
import com.vexelcut.editor.model.AspectRatioPreset
import com.vexelcut.editor.model.AudioTrackConfig
import com.vexelcut.editor.model.CanvasBackgroundConfig
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.CanvasBackgroundPreset
import com.vexelcut.editor.model.ColorAdjustments
import com.vexelcut.editor.model.CoverConfig
import com.vexelcut.editor.model.DefaultCoverIcon
import com.vexelcut.editor.model.FilterPreset
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaOverlay
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.NormalizedPoint
import com.vexelcut.editor.model.ProjectMode
import com.vexelcut.editor.model.RemovalFillMode
import com.vexelcut.editor.model.RemovalStroke
import com.vexelcut.editor.model.StickerOverlay
import com.vexelcut.editor.model.TextOverlay
import com.vexelcut.editor.model.TextStylePreset
import com.vexelcut.editor.model.TransitionConfig
import com.vexelcut.editor.model.TransitionType
import com.vexelcut.editor.model.VideoEffectPreset
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.WatermarkMask
import com.vexelcut.editor.model.WatermarkMaskType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class ProjectRepository(private val context: Context) {
    private val storeFile = File(context.filesDir, "vexelcut_projects.json")
    private val defaultWatermarkFile = File(context.filesDir, "default_watermark_cover.png")

    fun getDefaultWatermarkPath(): String? {
        return defaultWatermarkFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath
    }

    fun saveDefaultWatermarkFromUri(uri: android.net.Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(defaultWatermarkFile).use { output ->
                    input.copyTo(output)
                }
            }
            getDefaultWatermarkPath()
        }.getOrNull()
    }

    fun loadProjects(): List<VideoProject> {
        if (!storeFile.exists()) return emptyList()
        return runCatching {
            val raw = storeFile.readText()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    add(parseProject(array.getJSONObject(i)))
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun saveProject(project: VideoProject) {
        val current = loadProjects().toMutableList()
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        val idx = current.indexOfFirst { it.id == project.id }
        if (idx >= 0) current[idx] = updated else current.add(0, updated)
        persist(current)
    }

    fun deleteProject(projectId: String) {
        val remaining = loadProjects().filterNot { it.id == projectId }
        persist(remaining)
    }

    private fun persist(projects: List<VideoProject>) {
        val array = JSONArray()
        projects.forEach { array.put(serializeProject(it)) }
        storeFile.writeText(array.toString(2))
    }

    private fun serializeProject(p: VideoProject): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("mode", p.mode.name)
        put("createdAt", p.createdAt)
        put("updatedAt", p.updatedAt)
        put("aspectRatio", p.aspectRatio.name)
        put("canvasBgMode", p.canvasBackground.mode.name)
        put("canvasBgPreset", p.canvasBackground.preset.name)
        put("clips", JSONArray().apply {
            p.clips.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("uriString", c.uriString)
                    put("type", c.type.name)
                    put("name", c.name)
                    put("sourceDurationMs", c.sourceDurationMs)
                    put("trimStartMs", c.trimStartMs)
                    put("trimEndMs", c.trimEndMs)
                    put("speed", c.speed.toDouble())
                    put("volume", c.volume.toDouble())
                    put("isMuted", c.isMuted)
                    put("rotationDegrees", c.rotationDegrees)
                    put("adjustments", serializeAdjustments(c.adjustments))
                    put("effectPreset", c.effectPreset.name)
                    put("effectIntensity", c.effectIntensity.toDouble())
                    put("transitionType", c.transitionAfter.type.name)
                    put("transitionDurationMs", c.transitionAfter.durationMs)
                })
            }
        })
        put("textOverlays", JSONArray().apply {
            p.textOverlays.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("text", t.text)
                    put("startTimeMs", t.startTimeMs)
                    put("endTimeMs", t.endTimeMs)
                    put("xFraction", t.xFraction.toDouble())
                    put("yFraction", t.yFraction.toDouble())
                    put("fontSizeSp", t.fontSizeSp.toDouble())
                    put("colorArgb", t.colorArgb)
                    put("backgroundColorArgb", t.backgroundColorArgb)
                    put("hasBackground", t.hasBackground)
                    put("hasStroke", t.hasStroke)
                    put("isBold", t.isBold)
                    put("isItalic", t.isItalic)
                    put("rotationDegrees", t.rotationDegrees.toDouble())
                    put("preset", t.preset.name)
                })
            }
        })
        put("stickerOverlays", JSONArray().apply {
            p.stickerOverlays.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("emoji", s.emoji)
                    put("startTimeMs", s.startTimeMs)
                    put("endTimeMs", s.endTimeMs)
                    put("xFraction", s.xFraction.toDouble())
                    put("yFraction", s.yFraction.toDouble())
                    put("sizeSp", s.sizeSp.toDouble())
                    put("opacity", s.opacity.toDouble())
                    put("rotationDegrees", s.rotationDegrees.toDouble())
                })
            }
        })
        put("mediaOverlays", JSONArray().apply {
            p.mediaOverlays.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("uriString", m.uriString)
                    put("type", m.type.name)
                    put("name", m.name)
                    put("startTimeMs", m.startTimeMs)
                    put("endTimeMs", m.endTimeMs)
                    put("xFraction", m.xFraction.toDouble())
                    put("yFraction", m.yFraction.toDouble())
                    put("scaleFraction", m.scaleFraction.toDouble())
                    put("opacity", m.opacity.toDouble())
                    put("rotationDegrees", m.rotationDegrees.toDouble())
                    put("isMuted", m.isMuted)
                })
            }
        })
        put("watermarkMasks", JSONArray().apply {
            p.watermarkMasks.forEach { w ->
                put(JSONObject().apply {
                    put("id", w.id)
                    put("type", w.type.name)
                    put("xFraction", w.xFraction.toDouble())
                    put("yFraction", w.yFraction.toDouble())
                    put("widthFraction", w.widthFraction.toDouble())
                    put("heightFraction", w.heightFraction.toDouble())
                    put("cornerRadiusDp", w.cornerRadiusDp.toDouble())
                    put("opacity", w.opacity.toDouble())
                    put("scale", w.scale.toDouble())
                    put("defaultIcon", w.defaultIcon.name)
                    put("customImageUri", w.customImageUri ?: JSONObject.NULL)
                })
            }
        })
        put("iconRemovals", JSONArray().apply {
            p.iconRemovals.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("fillMode", r.fillMode.name)
                    put("clipId", r.clipId ?: JSONObject.NULL)
                    put("applyToAllClips", r.applyToAllClips)
                    put("strokes", JSONArray().apply {
                        r.strokes.forEach { s ->
                            put(JSONObject().apply {
                                put("isBox", s.isBox)
                                put("brushRadiusFraction", s.brushRadiusFraction.toDouble())
                                put("points", JSONArray().apply {
                                    s.points.forEach { pt ->
                                        put(JSONObject().apply {
                                            put("x", pt.x.toDouble())
                                            put("y", pt.y.toDouble())
                                        })
                                    }
                                })
                            })
                        }
                    })
                })
            }
        })
        put("cover", JSONObject().apply {
            put("useCustomImage", p.cover.useCustomImage)
            put("customImageUri", p.cover.customImageUri ?: JSONObject.NULL)
            put("frameTimeMs", p.cover.frameTimeMs)
            put("title", p.cover.title)
            put("subtitle", p.cover.subtitle)
            put("titleColorArgb", p.cover.titleColorArgb)
            put("badgeColorArgb", p.cover.badgeColorArgb)
            put("savedCoverPath", p.cover.savedCoverPath ?: JSONObject.NULL)
        })
        put("audio", JSONObject().apply {
            put("uriString", p.backgroundAudio.uriString ?: JSONObject.NULL)
            put("name", p.backgroundAudio.name)
            put("volume", p.backgroundAudio.volume.toDouble())
            put("durationMs", p.backgroundAudio.durationMs)
        })
    }

    private fun serializeAdjustments(a: ColorAdjustments): JSONObject = JSONObject().apply {
        put("brightness", a.brightness.toDouble())
        put("contrast", a.contrast.toDouble())
        put("saturation", a.saturation.toDouble())
        put("temperature", a.temperature.toDouble())
        put("tint", a.tint.toDouble())
        put("exposure", a.exposure.toDouble())
        put("highlights", a.highlights.toDouble())
        put("shadows", a.shadows.toDouble())
        put("fade", a.fade.toDouble())
        put("vignette", a.vignette.toDouble())
        put("sharpness", a.sharpness.toDouble())
        put("filterPreset", a.filterPreset.name)
        put("filterIntensity", a.filterIntensity.toDouble())
    }

    private fun parseProject(o: JSONObject): VideoProject {
        val clipsArr = o.optJSONArray("clips") ?: JSONArray()
        val clips = buildList {
            for (i in 0 until clipsArr.length()) {
                val c = clipsArr.getJSONObject(i)
                add(MediaClip(
                    id = c.getString("id"),
                    uriString = c.getString("uriString"),
                    type = runCatching { MediaType.valueOf(c.getString("type")) }.getOrDefault(MediaType.VIDEO),
                    name = c.optString("name", "Clip"),
                    sourceDurationMs = c.optLong("sourceDurationMs", 5000L),
                    trimStartMs = c.optLong("trimStartMs", 0L),
                    trimEndMs = c.optLong("trimEndMs", 5000L),
                    speed = c.optDouble("speed", 1.0).toFloat(),
                    volume = c.optDouble("volume", 1.0).toFloat(),
                    isMuted = c.optBoolean("isMuted", false),
                    rotationDegrees = c.optInt("rotationDegrees", 0),
                    adjustments = c.optJSONObject("adjustments")?.let(::parseAdjustments) ?: ColorAdjustments(),
                    effectPreset = runCatching { VideoEffectPreset.valueOf(c.optString("effectPreset")) }.getOrDefault(VideoEffectPreset.NONE),
                    effectIntensity = c.optDouble("effectIntensity", 0.7).toFloat(),
                    transitionAfter = TransitionConfig(
                        type = runCatching { TransitionType.valueOf(c.optString("transitionType")) }.getOrDefault(TransitionType.NONE),
                        durationMs = c.optLong("transitionDurationMs", 500L)
                    )
                ))
            }
        }
        val textArr = o.optJSONArray("textOverlays") ?: JSONArray()
        val texts = buildList {
            for (i in 0 until textArr.length()) {
                val t = textArr.getJSONObject(i)
                add(TextOverlay(
                    id = t.getString("id"),
                    text = t.optString("text", ""),
                    startTimeMs = t.optLong("startTimeMs", 0L),
                    endTimeMs = t.optLong("endTimeMs", 3000L),
                    xFraction = t.optDouble("xFraction", 0.5).toFloat(),
                    yFraction = t.optDouble("yFraction", 0.78).toFloat(),
                    fontSizeSp = t.optDouble("fontSizeSp", 24.0).toFloat(),
                    colorArgb = t.optLong("colorArgb", 0xFFFFFFFF),
                    backgroundColorArgb = t.optLong("backgroundColorArgb", 0xB8000000),
                    hasBackground = t.optBoolean("hasBackground", false),
                    hasStroke = t.optBoolean("hasStroke", true),
                    isBold = t.optBoolean("isBold", true),
                    isItalic = t.optBoolean("isItalic", false),
                    rotationDegrees = t.optDouble("rotationDegrees", 0.0).toFloat(),
                    preset = runCatching { TextStylePreset.valueOf(t.optString("preset")) }.getOrDefault(TextStylePreset.CLASSIC)
                ))
            }
        }
        val mediaOvArr = o.optJSONArray("mediaOverlays") ?: JSONArray()
        val mediaOverlays = buildList {
            for (i in 0 until mediaOvArr.length()) {
                val m = mediaOvArr.getJSONObject(i)
                add(MediaOverlay(
                    id = m.getString("id"),
                    uriString = m.getString("uriString"),
                    type = runCatching { MediaType.valueOf(m.getString("type")) }.getOrDefault(MediaType.IMAGE),
                    name = m.optString("name", "Overlay"),
                    startTimeMs = m.optLong("startTimeMs", 0L),
                    endTimeMs = m.optLong("endTimeMs", 5000L),
                    xFraction = m.optDouble("xFraction", 0.5).toFloat(),
                    yFraction = m.optDouble("yFraction", 0.5).toFloat(),
                    scaleFraction = m.optDouble("scaleFraction", 0.42).toFloat(),
                    opacity = m.optDouble("opacity", 1.0).toFloat(),
                    rotationDegrees = m.optDouble("rotationDegrees", 0.0).toFloat(),
                    isMuted = m.optBoolean("isMuted", true)
                ))
            }
        }
        val wmArr = o.optJSONArray("watermarkMasks") ?: JSONArray()
        val watermarkMasks = buildList {
            for (i in 0 until wmArr.length()) {
                val w = wmArr.getJSONObject(i)
                add(WatermarkMask(
                    id = w.getString("id"),
                    type = runCatching { WatermarkMaskType.valueOf(w.optString("type")) }.getOrDefault(WatermarkMaskType.BLUR),
                    xFraction = w.optDouble("xFraction", 0.8).toFloat(),
                    yFraction = w.optDouble("yFraction", 0.9).toFloat(),
                    widthFraction = w.optDouble("widthFraction", 0.28).toFloat(),
                    heightFraction = w.optDouble("heightFraction", 0.09).toFloat(),
                    cornerRadiusDp = w.optDouble("cornerRadiusDp", 10.0).toFloat(),
                    opacity = w.optDouble("opacity", 0.96).toFloat(),
                    scale = w.optDouble("scale", 1.0).toFloat(),
                    defaultIcon = runCatching { DefaultCoverIcon.valueOf(w.optString("defaultIcon")) }.getOrDefault(DefaultCoverIcon.VEXEL),
                    customImageUri = w.optString("customImageUri").takeIf { it.isNotEmpty() && it != "null" }
                ))
            }
        }
        val remArr = o.optJSONArray("iconRemovals") ?: JSONArray()
        val iconRemovals = buildList {
            for (i in 0 until remArr.length()) {
                val r = remArr.getJSONObject(i)
                val strokesArr = r.optJSONArray("strokes") ?: JSONArray()
                val strokes = buildList {
                    for (j in 0 until strokesArr.length()) {
                        val s = strokesArr.getJSONObject(j)
                        val ptsArr = s.optJSONArray("points") ?: JSONArray()
                        val pts = buildList {
                            for (k in 0 until ptsArr.length()) {
                                val pt = ptsArr.getJSONObject(k)
                                add(
                                    NormalizedPoint(
                                        x = pt.optDouble("x", 0.5).toFloat(),
                                        y = pt.optDouble("y", 0.5).toFloat()
                                    )
                                )
                            }
                        }
                        if (pts.isNotEmpty()) {
                            add(
                                RemovalStroke(
                                    points = pts,
                                    isBox = s.optBoolean("isBox", false),
                                    brushRadiusFraction = s.optDouble("brushRadiusFraction", 0.032).toFloat()
                                )
                            )
                        }
                    }
                }
                if (strokes.isNotEmpty()) {
                    add(
                        IconRemovalRegion(
                            id = r.optString("id", java.util.UUID.randomUUID().toString()),
                            strokes = strokes,
                            fillMode = runCatching { RemovalFillMode.valueOf(r.optString("fillMode")) }.getOrDefault(RemovalFillMode.AUTO),
                            clipId = r.optString("clipId").takeIf { it.isNotEmpty() && it != "null" },
                            applyToAllClips = r.optBoolean("applyToAllClips", false)
                        )
                    )
                }
            }
        }
        val stickerArr = o.optJSONArray("stickerOverlays") ?: JSONArray()
        val stickers = buildList {
            for (i in 0 until stickerArr.length()) {
                val s = stickerArr.getJSONObject(i)
                add(StickerOverlay(
                    id = s.getString("id"),
                    emoji = s.optString("emoji", "🔥"),
                    startTimeMs = s.optLong("startTimeMs", 0L),
                    endTimeMs = s.optLong("endTimeMs", 5000L),
                    xFraction = s.optDouble("xFraction", 0.5).toFloat(),
                    yFraction = s.optDouble("yFraction", 0.45).toFloat(),
                    sizeSp = s.optDouble("sizeSp", 44.0).toFloat(),
                    opacity = s.optDouble("opacity", 1.0).toFloat(),
                    rotationDegrees = s.optDouble("rotationDegrees", 0.0).toFloat()
                ))
            }
        }
        val cov = o.optJSONObject("cover")
        val aud = o.optJSONObject("audio")
        return VideoProject(
            id = o.getString("id"),
            name = o.optString("name", "Project"),
            mode = runCatching { ProjectMode.valueOf(o.optString("mode")) }.getOrDefault(ProjectMode.VIDEO_CREATION),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            aspectRatio = runCatching { AspectRatioPreset.valueOf(o.optString("aspectRatio")) }.getOrDefault(AspectRatioPreset.PORTRAIT_9_16),
            canvasBackground = CanvasBackgroundConfig(
                mode = runCatching { CanvasBackgroundMode.valueOf(o.optString("canvasBgMode")) }.getOrDefault(CanvasBackgroundMode.CROP_FILL),
                preset = runCatching { CanvasBackgroundPreset.valueOf(o.optString("canvasBgPreset")) }.getOrDefault(CanvasBackgroundPreset.BLACK)
            ),
            clips = clips,
            textOverlays = texts,
            stickerOverlays = stickers,
            mediaOverlays = mediaOverlays,
            watermarkMasks = watermarkMasks,
            iconRemovals = iconRemovals,
            cover = if (cov != null) CoverConfig(
                useCustomImage = cov.optBoolean("useCustomImage", false),
                customImageUri = cov.optString("customImageUri").takeIf { it.isNotEmpty() && it != "null" },
                frameTimeMs = cov.optLong("frameTimeMs", 0L),
                title = cov.optString("title", ""),
                subtitle = cov.optString("subtitle", ""),
                titleColorArgb = cov.optLong("titleColorArgb", 0xFFFFFFFF),
                badgeColorArgb = cov.optLong("badgeColorArgb", 0xFF00E5FF),
                savedCoverPath = cov.optString("savedCoverPath").takeIf { it.isNotEmpty() && it != "null" }
            ) else CoverConfig(),
            backgroundAudio = if (aud != null) AudioTrackConfig(
                uriString = aud.optString("uriString").takeIf { it.isNotEmpty() && it != "null" },
                name = aud.optString("name", ""),
                volume = aud.optDouble("volume", 0.6).toFloat(),
                durationMs = aud.optLong("durationMs", 0L)
            ) else AudioTrackConfig()
        )
    }

    private fun parseAdjustments(a: JSONObject): ColorAdjustments = ColorAdjustments(
        brightness = a.optDouble("brightness", 0.0).toFloat(),
        contrast = a.optDouble("contrast", 1.0).toFloat(),
        saturation = a.optDouble("saturation", 1.0).toFloat(),
        temperature = a.optDouble("temperature", 0.0).toFloat(),
        tint = a.optDouble("tint", 0.0).toFloat(),
        exposure = a.optDouble("exposure", 0.0).toFloat(),
        highlights = a.optDouble("highlights", 0.0).toFloat(),
        shadows = a.optDouble("shadows", 0.0).toFloat(),
        fade = a.optDouble("fade", 0.0).toFloat(),
        vignette = a.optDouble("vignette", 0.0).toFloat(),
        sharpness = a.optDouble("sharpness", 0.0).toFloat(),
        filterPreset = runCatching { FilterPreset.valueOf(a.optString("filterPreset")) }.getOrDefault(FilterPreset.ORIGINAL),
        filterIntensity = a.optDouble("filterIntensity", 1.0).toFloat()
    )
}
