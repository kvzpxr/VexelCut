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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexelcut.editor.model.CanvasBackgroundConfig
import com.vexelcut.editor.model.CanvasBackgroundMode
import com.vexelcut.editor.model.CanvasBackgroundPreset
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.StickerOverlay
import com.vexelcut.editor.model.VideoEffectPreset
import com.vexelcut.editor.ui.theme.VexelColors

private val DEFAULT_STICKERS = listOf(
    "🔥", "✨", "❤️", "😂", "👍", "🎉", "⭐", "💯",
    "🎬", "🎵", "😍", "🤩", "👏", "💥", "⚡", "🌈",
    "👑", "💎", "🦋", "🌸", "☀️", "🌙", "🚀", "🎯"
)

@Composable
fun StickerToolPanel(
    selectedSticker: StickerOverlay?,
    onAddSticker: (String) -> Unit,
    onUpdateSticker: (String, (StickerOverlay) -> StickerOverlay) -> Unit,
    onDeleteSticker: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        if (selectedSticker == null) {
            Text(
                text = "Tap a sticker to place it on your video or photo:",
                color = VexelColors.TextSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DEFAULT_STICKERS.forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VexelColors.SurfaceElevated)
                            .border(1.dp, VexelColors.Border, RoundedCornerShape(12.dp))
                            .clickable { onAddSticker(emoji) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji, fontSize = 24.sp)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${selectedSticker.emoji} Selected Sticker",
                    color = VexelColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.SurfaceHighlight)
                        .clickable { onAddSticker(DEFAULT_STICKERS.random()) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("+ Add", color = VexelColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.Danger.copy(alpha = 0.2f))
                        .clickable { onDeleteSticker(selectedSticker.id) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete sticker", tint = VexelColors.Danger, modifier = Modifier.size(16.dp))
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                Slider(
                    value = selectedSticker.sizeSp,
                    onValueChange = { v -> onUpdateSticker(selectedSticker.id) { it.copy(sizeSp = v) } },
                    valueRange = 20f..110f,
                    colors = extraSliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${selectedSticker.sizeSp.toInt()}", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(34.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rotate", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                Slider(
                    value = selectedSticker.rotationDegrees,
                    onValueChange = { v -> onUpdateSticker(selectedSticker.id) { it.copy(rotationDegrees = v) } },
                    valueRange = -180f..180f,
                    colors = extraSliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${selectedSticker.rotationDegrees.toInt()}°", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(38.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                Slider(
                    value = selectedSticker.opacity,
                    onValueChange = { v -> onUpdateSticker(selectedSticker.id) { it.copy(opacity = v) } },
                    valueRange = 0.2f..1f,
                    colors = extraSliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${(selectedSticker.opacity * 100).toInt()}%", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(38.dp))
            }
        }
    }
}

@Composable
fun EffectToolPanel(
    selectedClip: MediaClip?,
    onSelectEffect: (VideoEffectPreset) -> Unit,
    onIntensityChange: (Float) -> Unit
) {
    if (selectedClip == null) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Select a clip to apply visual effects.", color = VexelColors.TextMuted, fontSize = 12.sp)
        }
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
            VideoEffectPreset.entries.forEach { preset ->
                val isSelected = selectedClip.effectPreset == preset
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onSelectEffect(preset) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(preset.previewColor.copy(alpha = 0.72f))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) VexelColors.Accent else VexelColors.Border,
                                shape = RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoFixHigh,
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

        if (selectedClip.effectPreset != VideoEffectPreset.NONE) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Intensity", color = VexelColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                Slider(
                    value = selectedClip.effectIntensity,
                    onValueChange = onIntensityChange,
                    valueRange = 0f..1f,
                    colors = extraSliderColors(),
                    modifier = Modifier.weight(1f)
                )
                Text("${(selectedClip.effectIntensity * 100).toInt()}%", color = VexelColors.Accent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun BackgroundToolPanel(
    background: CanvasBackgroundConfig,
    onUpdateBackground: ((CanvasBackgroundConfig) -> CanvasBackgroundConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Frame:", color = VexelColors.TextSecondary, fontSize = 12.sp)
            CanvasBackgroundMode.entries.forEach { mode ->
                val active = background.mode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) VexelColors.Accent else VexelColors.SurfaceElevated)
                        .border(1.dp, if (active) VexelColors.Accent else VexelColors.Border, RoundedCornerShape(8.dp))
                        .clickable { onUpdateBackground { it.copy(mode = mode) } }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (active) Color.Black else VexelColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CanvasBackgroundPreset.entries.forEach { preset ->
                val isSel = background.preset == preset
                val brush = Brush.linearGradient(
                    listOf(Color(preset.startArgb), Color(preset.endArgb))
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        onUpdateBackground { it.copy(mode = CanvasBackgroundMode.FIT_BG, preset = preset) }
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(brush)
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = if (isSel) VexelColors.Accent else VexelColors.Border,
                                shape = RoundedCornerShape(10.dp)
                            )
                    )
                    Text(
                        text = preset.label,
                        color = if (isSel) VexelColors.Accent else VexelColors.TextSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun extraSliderColors() = SliderDefaults.colors(
    thumbColor = VexelColors.Accent,
    activeTrackColor = VexelColors.Accent,
    inactiveTrackColor = VexelColors.SurfaceHighlight
)
