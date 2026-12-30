package com.vexelcut.editor.ui.components

import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vexelcut.editor.model.MediaOverlay
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.ui.theme.VexelColors

@Composable
fun OverlayToolPanel(
    overlays: List<MediaOverlay>,
    selectedOverlay: MediaOverlay?,
    onAddOverlayClick: () -> Unit,
    onSelectOverlay: (String) -> Unit,
    onUpdateOverlay: (String, (MediaOverlay) -> MediaOverlay) -> Unit,
    onDeleteOverlay: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        if (overlays.isEmpty() || selectedOverlay == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddOverlayClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VexelColors.Accent,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Image / Video Overlay", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            if (overlays.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    overlays.forEachIndexed { idx, ov ->
                        OverlayThumbChip(ov, "#${idx + 1}", false) { onSelectOverlay(ov.id) }
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = VexelColors.TextMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Layer another photo or video on top and drag it anywhere on the preview.",
                        color = VexelColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        } else {
            // Active overlay controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                overlays.forEachIndexed { idx, ov ->
                    OverlayThumbChip(ov, "#${idx + 1}", ov.id == selectedOverlay.id) { onSelectOverlay(ov.id) }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.SurfaceHighlight)
                        .clickable { onAddOverlayClick() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("+ Add", color = VexelColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (selectedOverlay.type == MediaType.VIDEO) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(VexelColors.SurfaceElevated)
                            .clickable {
                                onUpdateOverlay(selectedOverlay.id) { it.copy(isMuted = !it.isMuted) }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            if (selectedOverlay.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Mute Overlay",
                            tint = VexelColors.TextPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VexelColors.Danger.copy(alpha = 0.2f))
                        .clickable { onDeleteOverlay(selectedOverlay.id) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Remove Overlay",
                        tint = VexelColors.Danger,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                Slider(
                    value = selectedOverlay.scaleFraction,
                    onValueChange = { v -> onUpdateOverlay(selectedOverlay.id) { it.copy(scaleFraction = v) } },
                    valueRange = 0.15f..1.0f,
                    colors = overlaySliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${(selectedOverlay.scaleFraction * 100).toInt()}%", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(38.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                Slider(
                    value = selectedOverlay.opacity,
                    onValueChange = { v -> onUpdateOverlay(selectedOverlay.id) { it.copy(opacity = v) } },
                    valueRange = 0.15f..1.0f,
                    colors = overlaySliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${(selectedOverlay.opacity * 100).toInt()}%", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(38.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rotate", color = VexelColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                Slider(
                    value = selectedOverlay.rotationDegrees,
                    onValueChange = { v -> onUpdateOverlay(selectedOverlay.id) { it.copy(rotationDegrees = v) } },
                    valueRange = -180f..180f,
                    colors = overlaySliderColors(),
                    modifier = Modifier.weight(1f).height(24.dp)
                )
                Text("${selectedOverlay.rotationDegrees.toInt()}°", color = VexelColors.Accent, fontSize = 11.sp, modifier = Modifier.width(38.dp))
            }
        }
    }
}

@Composable
private fun OverlayThumbChip(
    overlay: MediaOverlay,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) VexelColors.Accent.copy(alpha = 0.2f) else VexelColors.SurfaceElevated)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) VexelColors.Accent else VexelColors.Border,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = Uri.parse(overlay.uriString),
            contentDescription = overlay.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (isSelected) VexelColors.Accent else VexelColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun overlaySliderColors() = SliderDefaults.colors(
    thumbColor = VexelColors.Accent,
    activeTrackColor = VexelColors.Accent,
    inactiveTrackColor = VexelColors.SurfaceHighlight
)
