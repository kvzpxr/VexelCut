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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexelcut.editor.model.DefaultCoverIcon
import com.vexelcut.editor.model.WatermarkMask
import com.vexelcut.editor.model.WatermarkMaskType
import com.vexelcut.editor.ui.theme.VexelColors

@Composable
fun WatermarkToolPanel(
    masks: List<WatermarkMask>,
    selectedMask: WatermarkMask?,
    hasSavedDefaultPic: Boolean,
    onAddMask: (WatermarkMaskType, DefaultCoverIcon) -> Unit,
    onUseSavedDefaultPic: () -> Unit,
    onPickCustomPic: () -> Unit,
    onSelectMask: (String) -> Unit,
    onUpdateMask: (String, (WatermarkMask) -> WatermarkMask) -> Unit,
    onDeleteMask: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        if (masks.isEmpty() || selectedMask == null) {
            Text(
                text = "Cover a watermark with blur, a patch, a default icon, or your saved picture:",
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
                Button(
                    onClick = { onAddMask(WatermarkMaskType.BLUR, DefaultCoverIcon.VEXEL) },
                    colors = ButtonDefaults.buttonColors(containerColor = VexelColors.Accent, contentColor = Color.Black),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.BlurOn, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Blur Box", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                if (hasSavedDefaultPic) {
                    Button(
                        onClick = onUseSavedDefaultPic,
                        colors = ButtonDefaults.buttonColors(containerColor = VexelColors.SurfaceHighlight, contentColor = VexelColors.Accent),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Saved Pic", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = { onAddMask(WatermarkMaskType.DEFAULT_ICON, DefaultCoverIcon.VEXEL) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Icon", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onPickCustomPic,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (hasSavedDefaultPic) "Change Pic" else "Upload Pic", fontSize = 12.sp)
                }
            }
            if (masks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    masks.forEachIndexed { idx, m ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(VexelColors.SurfaceElevated)
                                .clickable { onSelectMask(m.id) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("Mask #${idx + 1} (${m.type.label})", color = VexelColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                }
            }
        } else {
            // Mode Switcher + Upload/Change Default Pic + Add + Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WatermarkMaskType.entries.filter { it != WatermarkMaskType.CUSTOM_PIC }.forEach { mode ->
                    val active = selectedMask.type == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) VexelColors.Accent else VexelColors.SurfaceElevated)
                            .clickable { onUpdateMask(selectedMask.id) { it.copy(type = mode) } }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            mode.label,
                            color = if (active) Color.Black else VexelColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                val isPicActive = selectedMask.type == WatermarkMaskType.CUSTOM_PIC
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isPicActive) VexelColors.Accent else VexelColors.SurfaceHighlight)
                        .clickable { onPickCustomPic() }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (isPicActive) "Change Pic" else "Upload Pic",
                        color = if (isPicActive) Color.Black else VexelColors.Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.SurfaceHighlight)
                        .clickable { onAddMask(WatermarkMaskType.BLUR, DefaultCoverIcon.VEXEL) }
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add mask", tint = VexelColors.Accent, modifier = Modifier.size(15.dp))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.Danger.copy(alpha = 0.2f))
                        .clickable { onDeleteMask(selectedMask.id) }
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete mask", tint = VexelColors.Danger, modifier = Modifier.size(15.dp))
                }
            }

            if (selectedMask.type == WatermarkMaskType.CUSTOM_PIC) {
                // Uploaded custom pic keeps its exact original aspect ratio — uniform Size/Scale only!
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Saved as default · Aspect ratio locked (original proportions)",
                    color = VexelColors.Success,
                    fontSize = 10.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Size", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                    Slider(
                        value = selectedMask.scale,
                        onValueChange = { v -> onUpdateMask(selectedMask.id) { it.copy(scale = v) } },
                        valueRange = 0.05f..2.5f,
                        colors = wmSliderColors(),
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                    Text("${(selectedMask.scale * 100).toInt()}%", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(40.dp))
                }
            } else {
                // Default icon picker row when in Icon mode
                if (selectedMask.type == WatermarkMaskType.DEFAULT_ICON) {
                    Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DefaultCoverIcon.entries.forEach { iconOption ->
                            val active = selectedMask.defaultIcon == iconOption
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF14141E))
                                    .border(
                                        width = if (active) 2.dp else 1.dp,
                                        color = if (active) VexelColors.Accent else VexelColors.Border,
                                        shape = CircleShape
                                    )
                                    .clickable { onUpdateMask(selectedMask.id) { it.copy(defaultIcon = iconOption) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = iconOption.glyph,
                                    color = Color(iconOption.accentArgb),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Width", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(46.dp))
                    Slider(
                        value = selectedMask.widthFraction,
                        onValueChange = { v -> onUpdateMask(selectedMask.id) { it.copy(widthFraction = v) } },
                        valueRange = 0.08f..0.85f,
                        colors = wmSliderColors(),
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                    Text("Height", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(44.dp).padding(start = 6.dp))
                    Slider(
                        value = selectedMask.heightFraction,
                        onValueChange = { v -> onUpdateMask(selectedMask.id) { it.copy(heightFraction = v) } },
                        valueRange = 0.04f..0.55f,
                        colors = wmSliderColors(),
                        modifier = Modifier.weight(1f).height(22.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                Slider(
                    value = selectedMask.opacity,
                    onValueChange = { v -> onUpdateMask(selectedMask.id) { it.copy(opacity = v) } },
                    valueRange = 0.35f..1.0f,
                    colors = wmSliderColors(),
                    modifier = Modifier.weight(1f).height(22.dp)
                )
                Text("${(selectedMask.opacity * 100).toInt()}%", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(36.dp))
            }
        }
    }
}

@Composable
private fun wmSliderColors() = SliderDefaults.colors(
    thumbColor = VexelColors.Accent,
    activeTrackColor = VexelColors.Accent,
    inactiveTrackColor = VexelColors.SurfaceHighlight
)
