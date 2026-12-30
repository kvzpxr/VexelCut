package com.vexelcut.editor.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Save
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vexelcut.editor.model.CoverConfig
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.model.formatDurationMs
import com.vexelcut.editor.ui.theme.VexelColors

@Composable
fun CoverToolPanel(
    project: VideoProject,
    onUpdateCover: ((CoverConfig) -> CoverConfig) -> Unit,
    onPickCustomImage: () -> Unit,
    onSaveCover: () -> Unit,
    onSeekPreview: (Long) -> Unit
) {
    val cover = project.cover
    val maxDuration = project.totalDurationMs.coerceAtLeast(1000L)
    val previewClip = project.clipAtTimelinePosition(cover.frameTimeMs)?.clip

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Mini Live Cover Preview Card
        Box(
            modifier = Modifier
                .size(width = 76.dp, height = 108.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
                .border(1.5.dp, VexelColors.Accent, RoundedCornerShape(8.dp))
        ) {
            val imgUri = if (cover.useCustomImage && !cover.customImageUri.isNullOrBlank()) {
                cover.customImageUri
            } else {
                previewClip?.uriString
            }
            if (!imgUri.isNullOrBlank()) {
                AsyncImage(
                    model = Uri.parse(imgUri),
                    contentDescription = "Cover preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (cover.title.isNotBlank()) {
                    Text(
                        text = cover.title,
                        color = Color(cover.titleColorArgb),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        textAlign = TextAlign.Center
                    )
                }
                if (cover.subtitle.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(cover.badgeColorArgb))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(cover.subtitle, color = Color.White, fontSize = 6.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPickCustomImage,
                    modifier = Modifier.weight(1f).height(34.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Photo", fontSize = 11.sp)
                }
                Button(
                    onClick = onSaveCover,
                    colors = ButtonDefaults.buttonColors(containerColor = VexelColors.Accent, contentColor = Color.Black),
                    modifier = Modifier.weight(1f).height(34.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (!cover.useCustomImage && project.clips.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatDurationMs(cover.frameTimeMs),
                        color = VexelColors.Accent,
                        fontSize = 10.sp,
                        modifier = Modifier.width(38.dp)
                    )
                    Slider(
                        value = cover.frameTimeMs.toFloat().coerceIn(0f, maxDuration.toFloat()),
                        onValueChange = { ms ->
                            val clamped = ms.toLong()
                            onUpdateCover { it.copy(frameTimeMs = clamped, useCustomImage = false) }
                            onSeekPreview(clamped)
                        },
                        valueRange = 0f..maxDuration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = VexelColors.Accent,
                            activeTrackColor = VexelColors.Accent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (cover.useCustomImage) {
                Text(
                    "Using custom photo · Use video frame",
                    color = VexelColors.Accent,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .padding(vertical = 6.dp)
                        .clickable { onUpdateCover { it.copy(useCustomImage = false) } }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = cover.title,
                    onValueChange = { v -> onUpdateCover { it.copy(title = v) } },
                    placeholder = { Text("Cover title", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VexelColors.Accent,
                        unfocusedBorderColor = VexelColors.Border,
                        focusedTextColor = VexelColors.TextPrimary,
                        unfocusedTextColor = VexelColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cover.subtitle,
                    onValueChange = { v -> onUpdateCover { it.copy(subtitle = v) } },
                    placeholder = { Text("Badge", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VexelColors.Accent,
                        unfocusedBorderColor = VexelColors.Border,
                        focusedTextColor = VexelColors.TextPrimary,
                        unfocusedTextColor = VexelColors.TextPrimary
                    ),
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
    }
}
