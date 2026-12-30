package com.vexelcut.editor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteSweep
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexelcut.editor.model.HighlightInputMode
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.RemovalFillMode
import com.vexelcut.editor.ui.theme.VexelColors

@Composable
fun RemoveToolPanel(
    removals: List<IconRemovalRegion>,
    selectedRemovalId: String?,
    pendingStrokeCount: Int,
    inputMode: HighlightInputMode,
    brushRadiusFraction: Float,
    fillMode: RemovalFillMode,
    instantRemove: Boolean,
    showAllClipsToggle: Boolean,
    applyToAllClips: Boolean,
    onSelectInputMode: (HighlightInputMode) -> Unit,
    onBrushRadiusChange: (Float) -> Unit,
    onSelectFillMode: (RemovalFillMode) -> Unit,
    onToggleInstantRemove: (Boolean) -> Unit,
    onToggleApplyToAllClips: (Boolean) -> Unit,
    onUndoStroke: () -> Unit,
    onClearStrokes: () -> Unit,
    onApplyRemove: () -> Unit,
    onSelectRemoval: (String?) -> Unit,
    onDeleteRemoval: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        // Row 1: Highlight Tool (Brush / Box / Instant) + Stroke Undo / Clear + Remove Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ModeChip(
                label = "Brush",
                icon = Icons.Rounded.Brush,
                active = inputMode == HighlightInputMode.BRUSH,
                onClick = { onSelectInputMode(HighlightInputMode.BRUSH) }
            )
            ModeChip(
                label = "Box",
                icon = Icons.Rounded.CropFree,
                active = inputMode == HighlightInputMode.BOX,
                onClick = { onSelectInputMode(HighlightInputMode.BOX) }
            )
            ModeChip(
                label = "Instant",
                icon = Icons.Rounded.Bolt,
                active = instantRemove,
                onClick = { onToggleInstantRemove(!instantRemove) }
            )

            Spacer(Modifier.weight(1f))

            if (pendingStrokeCount > 0) {
                SmallIconBtn(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    contentDesc = "Undo stroke",
                    onClick = onUndoStroke
                )
                SmallIconBtn(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDesc = "Clear highlight",
                    isDanger = true,
                    onClick = onClearStrokes
                )
            }

            Button(
                onClick = onApplyRemove,
                enabled = pendingStrokeCount > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VexelColors.Accent,
                    contentColor = Color.Black,
                    disabledContainerColor = VexelColors.SurfaceHighlight,
                    disabledContentColor = VexelColors.TextMuted
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = when {
                        pendingStrokeCount > 0 -> "Remove ($pendingStrokeCount)"
                        instantRemove -> "Auto ON"
                        else -> "Remove"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        // Row 2: Smart Fill Strategy (Auto Smart / Underneath Transparent / Nearby Fill) + Scope
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Fill:",
                color = VexelColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            RemovalFillMode.entries.forEach { mode ->
                val active = fillMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) VexelColors.Accent.copy(alpha = 0.2f) else VexelColors.SurfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (active) VexelColors.Accent else VexelColors.Border,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectFillMode(mode) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (active) VexelColors.Accent else VexelColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }

            if (showAllClipsToggle) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (applyToAllClips) VexelColors.Secondary.copy(alpha = 0.2f) else VexelColors.SurfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (applyToAllClips) VexelColors.Secondary else VexelColors.Border,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onToggleApplyToAllClips(!applyToAllClips) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (applyToAllClips) "All Clips" else "This Clip",
                        color = if (applyToAllClips) VexelColors.Secondary else VexelColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Row 3: Brush Size slider (in Brush mode) or Box mode hint
        if (inputMode == HighlightInputMode.BRUSH) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Brush",
                    color = VexelColors.TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.width(42.dp)
                )
                Slider(
                    value = brushRadiusFraction,
                    onValueChange = onBrushRadiusChange,
                    valueRange = 0.01f..0.09f,
                    colors = SliderDefaults.colors(
                        thumbColor = VexelColors.Secondary,
                        activeTrackColor = VexelColors.Secondary,
                        inactiveTrackColor = VexelColors.SurfaceHighlight
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                )
                Text(
                    text = "${((brushRadiusFraction / 0.09f) * 100).toInt()}%",
                    color = VexelColors.Secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(36.dp)
                )
            }
        } else {
            Text(
                text = "Drag a rectangle around the icon or object on the preview above.",
                color = VexelColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 3.dp)
            )
        }

        Spacer(Modifier.height(4.dp))

        // Row 4: Applied Removals strip (tap to inspect/change fill mode, tap x to restore icon) or hint
        if (removals.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Removed:",
                    color = VexelColors.TextMuted,
                    fontSize = 10.sp
                )
                removals.forEachIndexed { idx, reg ->
                    val isSel = reg.id == selectedRemovalId
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) VexelColors.Accent.copy(alpha = 0.18f) else VexelColors.SurfaceElevated)
                            .border(
                                width = 1.dp,
                                color = if (isSel) VexelColors.Accent else VexelColors.Border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectRemoval(if (isSel) null else reg.id) }
                            .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${idx + 1} ${reg.fillMode.label}",
                            color = if (isSel) VexelColors.Accent else VexelColors.TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(VexelColors.Danger.copy(alpha = 0.22f))
                                .clickable { onDeleteRemoval(reg.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Restore icon",
                                tint = VexelColors.Danger,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Text(
                text = if (instantRemove) {
                    "Instant ON: Erases immediately when you lift your finger (no Remove tap needed)"
                } else {
                    fillMode.hint
                },
                color = if (instantRemove) VexelColors.Secondary else VexelColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) VexelColors.Secondary else VexelColors.SurfaceElevated)
            .clickable { onClick() }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.White else VexelColors.TextPrimary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = if (active) Color.White else VexelColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SmallIconBtn(
    icon: ImageVector,
    contentDesc: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isDanger) VexelColors.Danger.copy(alpha = 0.2f) else VexelColors.SurfaceElevated)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (isDanger) VexelColors.Danger else VexelColors.TextPrimary,
            modifier = Modifier.size(16.dp)
        )
    }
}
