package com.vexelcut.editor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexelcut.editor.model.AspectRatioPreset
import com.vexelcut.editor.model.AudioTrackConfig
import com.vexelcut.editor.model.ColorAdjustments
import com.vexelcut.editor.model.FilterPreset
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.TextOverlay
import com.vexelcut.editor.model.TextStylePreset
import com.vexelcut.editor.model.TransitionConfig
import com.vexelcut.editor.model.TransitionType
import com.vexelcut.editor.model.formatDurationMs
import com.vexelcut.editor.ui.theme.VexelColors

private enum class AdjustParam(val label: String, val range: ClosedFloatingPointRange<Float>) {
    BRIGHTNESS("Brightness", -1f..1f),
    CONTRAST("Contrast", 0.2f..2f),
    SATURATION("Saturation", 0f..2f),
    TEMPERATURE("Temp", -1f..1f),
    TINT("Tint", -1f..1f),
    EXPOSURE("Exposure", -1f..1f),
    HIGHLIGHTS("Highlights", -1f..1f),
    SHADOWS("Shadows", -1f..1f),
    FADE("Fade", 0f..1f),
    VIGNETTE("Vignette", 0f..1f),
    SHARPNESS("Sharpen", 0f..1f)
}

@Composable
fun AdjustToolPanel(
    selectedClip: MediaClip?,
    onAdjustChange: ((ColorAdjustments) -> ColorAdjustments) -> Unit,
    onAutoEnhance: () -> Unit = {},
    onReset: () -> Unit,
    onApplyAll: () -> Unit
) {
    if (selectedClip == null) {
        EmptyHint("Select a video or photo clip to adjust temperature, contrast, exposure, etc.")
        return
    }
    var activeParam by remember { mutableStateOf(AdjustParam.TEMPERATURE) }
    val adj = selectedClip.adjustments

    val currentValue = when (activeParam) {
        AdjustParam.BRIGHTNESS -> adj.brightness
        AdjustParam.CONTRAST -> adj.contrast
        AdjustParam.SATURATION -> adj.saturation
        AdjustParam.TEMPERATURE -> adj.temperature
        AdjustParam.TINT -> adj.tint
        AdjustParam.EXPOSURE -> adj.exposure
        AdjustParam.HIGHLIGHTS -> adj.highlights
        AdjustParam.SHADOWS -> adj.shadows
        AdjustParam.FADE -> adj.fade
        AdjustParam.VIGNETTE -> adj.vignette
        AdjustParam.SHARPNESS -> adj.sharpness
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AdjustParam.entries.forEach { param ->
                val isSelected = param == activeParam
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) VexelColors.Accent else VexelColors.SurfaceElevated)
                        .clickable { activeParam = param }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = param.label,
                        color = if (isSelected) Color.Black else VexelColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = activeParam.label,
                color = VexelColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.width(74.dp)
            )
            Slider(
                value = currentValue,
                onValueChange = { v ->
                    onAdjustChange { a ->
                        when (activeParam) {
                            AdjustParam.BRIGHTNESS -> a.copy(brightness = v)
                            AdjustParam.CONTRAST -> a.copy(contrast = v)
                            AdjustParam.SATURATION -> a.copy(saturation = v)
                            AdjustParam.TEMPERATURE -> a.copy(temperature = v)
                            AdjustParam.TINT -> a.copy(tint = v)
                            AdjustParam.EXPOSURE -> a.copy(exposure = v)
                            AdjustParam.HIGHLIGHTS -> a.copy(highlights = v)
                            AdjustParam.SHADOWS -> a.copy(shadows = v)
                            AdjustParam.FADE -> a.copy(fade = v)
                            AdjustParam.VIGNETTE -> a.copy(vignette = v)
                            AdjustParam.SHARPNESS -> a.copy(sharpness = v)
                        }
                    }
                },
                valueRange = activeParam.range,
                colors = vexelSliderColors(),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = String.format("%.2f", currentValue),
                color = VexelColors.Accent,
                fontSize = 12.sp,
                modifier = Modifier.width(40.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAutoEnhance,
                colors = ButtonDefaults.buttonColors(containerColor = VexelColors.Accent, contentColor = Color.Black),
                modifier = Modifier.weight(1.1f)
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Auto", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.weight(0.9f)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset", fontSize = 11.sp)
            }
            Button(
                onClick = onApplyAll,
                colors = ButtonDefaults.buttonColors(containerColor = VexelColors.SurfaceHighlight, contentColor = VexelColors.Accent),
                modifier = Modifier.weight(1.1f)
            ) {
                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("All", fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun FilterToolPanel(
    selectedClip: MediaClip?,
    onSelectPreset: (FilterPreset) -> Unit,
    onIntensityChange: (Float) -> Unit
) {
    if (selectedClip == null) {
        EmptyHint("Select a clip to apply cinematic filters.")
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterPreset.entries.forEach { preset ->
                val isSelected = selectedClip.adjustments.filterPreset == preset
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onSelectPreset(preset) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(preset.previewColor.copy(alpha = 0.7f))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) VexelColors.Accent else VexelColors.Border,
                                shape = RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = preset.label,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = preset.label,
                        color = if (isSelected) VexelColors.Accent else VexelColors.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        if (selectedClip.adjustments.filterPreset != FilterPreset.ORIGINAL) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Intensity", color = VexelColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                Slider(
                    value = selectedClip.adjustments.filterIntensity,
                    onValueChange = onIntensityChange,
                    valueRange = 0f..1f,
                    colors = vexelSliderColors(),
                    modifier = Modifier.weight(1f)
                )
                Text("${(selectedClip.adjustments.filterIntensity * 100).toInt()}%", color = VexelColors.Accent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun TextToolPanel(
    selectedText: TextOverlay?,
    totalDurationMs: Long,
    onAddText: (TextStylePreset) -> Unit,
    onUpdateText: (String, (TextOverlay) -> TextOverlay) -> Unit,
    onDeleteText: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        if (selectedText == null) {
            Text(
                text = "Tap a style to add text or captions:",
                color = VexelColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextStylePreset.entries.forEach { preset ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (preset.hasBackground) Color(preset.backgroundColor) else VexelColors.SurfaceElevated
                            )
                            .border(1.dp, VexelColors.Border, RoundedCornerShape(10.dp))
                            .clickable { onAddText(preset) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color(preset.textColor), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = preset.label,
                                color = Color(preset.textColor),
                                fontSize = 13.sp,
                                fontWeight = if (preset.isBold) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        } else {
            val palette = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFF00E5FF, 0xFFFF2E63, 0xFF2EE59D, 0xFFFF9800)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = selectedText.text,
                    onValueChange = { v -> onUpdateText(selectedText.id) { it.copy(text = v) } },
                    placeholder = { Text("Enter caption...", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VexelColors.Accent,
                        unfocusedBorderColor = VexelColors.Border,
                        focusedTextColor = VexelColors.TextPrimary,
                        unfocusedTextColor = VexelColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip("Add", Icons.Rounded.Add, onClick = { onAddText(TextStylePreset.CAPTION_BOX) })
                QuickActionChip("Del", Icons.Rounded.Delete, isDanger = true, onClick = { onDeleteText(selectedText.id) })
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                palette.forEach { argb ->
                    val isSel = selectedText.colorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (isSel) 2.5.dp else 1.dp, if (isSel) VexelColors.Accent else VexelColors.Border, CircleShape)
                            .clickable { onUpdateText(selectedText.id) { it.copy(colorArgb = argb) } }
                    )
                }
                Spacer(Modifier.width(4.dp))
                ToggleChip("B", selectedText.isBold) { onUpdateText(selectedText.id) { it.copy(isBold = !it.isBold) } }
                ToggleChip("Box", selectedText.hasBackground) { onUpdateText(selectedText.id) { it.copy(hasBackground = !it.hasBackground) } }
                ToggleChip("Stroke", selectedText.hasStroke) { onUpdateText(selectedText.id) { it.copy(hasStroke = !it.hasStroke) } }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size ${selectedText.fontSizeSp.toInt()}", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(56.dp))
                Slider(
                    value = selectedText.fontSizeSp,
                    onValueChange = { v -> onUpdateText(selectedText.id) { it.copy(fontSizeSp = v) } },
                    valueRange = 14f..54f,
                    colors = vexelSliderColors(),
                    modifier = Modifier.weight(1f)
                )
                val maxEnd = totalDurationMs.coerceAtLeast(1000L)
                Text(
                    "${formatDurationMs(selectedText.startTimeMs)}–${formatDurationMs(selectedText.endTimeMs.coerceAtMost(maxEnd))}",
                    color = VexelColors.Accent,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun TransitionToolPanel(
    clipCount: Int,
    selectedTransitionIndex: Int?,
    currentConfig: TransitionConfig,
    onSelectTransitionIndex: (Int) -> Unit,
    onUpdateTransition: (Int, TransitionConfig) -> Unit,
    onApplyAll: (TransitionConfig) -> Unit
) {
    if (clipCount < 2) {
        EmptyHint("Add at least 2 videos or photos to place transitions between them.")
        return
    }
    val idx = (selectedTransitionIndex ?: 0).coerceIn(0, clipCount - 2)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Cut:", color = VexelColors.TextSecondary, fontSize = 12.sp)
            Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until clipCount - 1) {
                    val isSel = i == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) VexelColors.Accent else VexelColors.SurfaceElevated)
                            .clickable { onSelectTransitionIndex(i) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "#${i + 1}→#${i + 2}",
                            color = if (isSel) Color.Black else VexelColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                text = "Apply All",
                color = VexelColors.Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onApplyAll(currentConfig) }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TransitionType.entries.forEach { type ->
                val isSel = currentConfig.type == type
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) VexelColors.Accent else VexelColors.SurfaceElevated)
                        .border(1.dp, if (isSel) VexelColors.Accent else VexelColors.Border, RoundedCornerShape(10.dp))
                        .clickable { onUpdateTransition(idx, currentConfig.copy(type = type)) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        type.label,
                        color = if (isSel) Color.Black else VexelColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        if (currentConfig.type != TransitionType.NONE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Duration ${String.format("%.1fs", currentConfig.durationMs / 1000f)}",
                    color = VexelColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.width(88.dp)
                )
                Slider(
                    value = currentConfig.durationMs.toFloat(),
                    onValueChange = { ms -> onUpdateTransition(idx, currentConfig.copy(durationMs = ms.toLong())) },
                    valueRange = 200f..2000f,
                    colors = vexelSliderColors(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun RatioToolPanel(
    current: AspectRatioPreset,
    onSelect: (AspectRatioPreset) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        AspectRatioPreset.entries.forEach { preset ->
            val isSel = preset == current
            val subtitle = when (preset) {
                AspectRatioPreset.PORTRAIT_9_16 -> "TikTok"
                AspectRatioPreset.LANDSCAPE_16_9 -> "YouTube"
                AspectRatioPreset.SQUARE_1_1 -> "Square"
                AspectRatioPreset.PORTRAIT_4_5 -> "IG Post"
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSel) VexelColors.Accent.copy(alpha = 0.16f) else VexelColors.SurfaceElevated)
                    .border(
                        width = if (isSel) 2.dp else 1.dp,
                        color = if (isSel) VexelColors.Accent else VexelColors.Border,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(preset) }
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Text(preset.label, color = if (isSel) VexelColors.Accent else VexelColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(subtitle, color = VexelColors.TextSecondary, fontSize = 10.sp)
            }
        }
    }
}

@Composable
fun AudioToolPanel(
    audio: AudioTrackConfig,
    onPickAudio: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onRemove: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (audio.uriString.isNullOrBlank()) {
            Button(
                onClick = onPickAudio,
                colors = ButtonDefaults.buttonColors(containerColor = VexelColors.Accent, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Import Background Music", fontWeight = FontWeight.Bold)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = VexelColors.Success)
                Spacer(Modifier.width(8.dp))
                Text(
                    audio.name,
                    color = VexelColors.TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip("Change", Icons.Rounded.Add, onClick = onPickAudio)
                Spacer(Modifier.width(6.dp))
                QuickActionChip("Remove", Icons.Rounded.Delete, isDanger = true, onClick = onRemove)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Music ${(audio.volume * 100).toInt()}%", color = VexelColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(84.dp))
                Slider(
                    value = audio.volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..1f,
                    colors = vexelSliderColors(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    highlight: Boolean = false,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        highlight -> VexelColors.Accent
        isDanger -> VexelColors.Danger.copy(alpha = 0.18f)
        else -> VexelColors.SurfaceElevated
    }
    val tint = when {
        !enabled -> VexelColors.TextMuted
        highlight -> Color.Black
        isDanger -> VexelColors.Danger
        else -> VexelColors.TextPrimary
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) VexelColors.Accent else VexelColors.SurfaceElevated)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, color = if (active) Color.Black else VexelColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = VexelColors.TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun vexelSliderColors() = SliderDefaults.colors(
    thumbColor = VexelColors.Accent,
    activeTrackColor = VexelColors.Accent,
    inactiveTrackColor = VexelColors.SurfaceHighlight
)
