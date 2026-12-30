package com.vexelcut.editor.ui.screens

import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoFilter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.ProjectMode
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.VideoProject
import com.vexelcut.editor.ui.theme.VexelColors
import com.vexelcut.editor.viewmodel.EditorViewModel
import java.io.File

@Composable
fun ProjectsHomeScreen(
    viewModel: EditorViewModel,
    onProjectReady: () -> Unit,
    onOpenProject: (String) -> Unit
) {
    val projects by viewModel.projects.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    var deleting by remember { mutableStateOf<VideoProject?>(null) }
    var renaming by remember { mutableStateOf<VideoProject?>(null) }
    val newest = remember(projects) { projects.sortedByDescending { it.updatedAt } }

    // Media is picked first, so a project never starts empty.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.createProjectWithMedia(ProjectMode.IMAGE_EDIT, listOf(uri), onProjectReady)
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.createProjectWithMedia(ProjectMode.VIDEO_CREATION, uris, onProjectReady)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .background(VexelColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("VexelCut", color = VexelColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            StartButton(
                label = "New project",
                detail = "Videos and photos",
                icon = Icons.Rounded.Add,
                background = VexelColors.Accent,
                content = Color.Black,
                height = 96
            ) {
                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            StartButton(
                label = "Edit photo",
                detail = "Filters, text and clean-up",
                icon = Icons.Rounded.PhotoFilter,
                background = VexelColors.SurfaceElevated,
                content = VexelColors.TextPrimary,
                height = 64
            ) {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = "Projects",
                color = VexelColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (newest.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp)
                ) {
                    Icon(
                        Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = VexelColors.TextMuted,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Your projects will show up here", color = VexelColors.TextMuted, fontSize = 13.sp)
                }
            }
        }
        items(newest, key = { it.id }) { project ->
            ProjectCard(
                project = project,
                onOpen = { onOpenProject(project.id) },
                onRename = { renaming = project },
                onDelete = { deleting = project }
            )
        }
    }

    importProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = VexelColors.SurfaceElevated,
            title = { Text("Importing media", color = VexelColors.TextPrimary) },
            text = {
                Column {
                    Text(progress.label, color = VexelColors.TextSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        color = VexelColors.Accent,
                        trackColor = VexelColors.SurfaceHighlight,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {}
        )
    }

    renaming?.let { project ->
        var name by remember(project.id) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = VexelColors.SurfaceElevated,
            title = { Text("Rename project", color = VexelColors.TextPrimary) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(project.id, name)
                    renaming = null
                }) { Text("Save", color = VexelColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel", color = VexelColors.TextSecondary) }
            }
        )
    }

    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = VexelColors.SurfaceElevated,
            title = { Text("Delete project?", color = VexelColors.TextPrimary) },
            text = {
                Text(
                    "\"${project.name}\" will be deleted. This can't be undone.",
                    color = VexelColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(project.id)
                    deleting = null
                }) { Text("Delete", color = VexelColors.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel", color = VexelColors.TextSecondary) }
            }
        )
    }
}

@Composable
private fun StartButton(
    label: String,
    detail: String,
    icon: ImageVector,
    background: Color,
    content: Color,
    height: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, color = content, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = content.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun ProjectCard(
    project: VideoProject,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coverPath = project.cover.savedCoverPath
    val first = project.clips.firstOrNull()
    val thumbnail = remember(coverPath, project.cover.customImageUri, project.cover.useCustomImage, first?.uriString, first?.trimStartMs) {
        val builder = ImageRequest.Builder(context)
        when {
            !coverPath.isNullOrBlank() && File(coverPath).exists() -> builder.data(File(coverPath)).build()
            project.cover.useCustomImage && !project.cover.customImageUri.isNullOrBlank() ->
                builder.data(Uri.parse(project.cover.customImageUri)).build()
            first != null -> {
                builder.data(Uri.parse(first.uriString))
                if (first.type == MediaType.VIDEO) builder.videoFrameMillis(first.trimStartMs)
                builder.build()
            }
            else -> null
        }
    }

    Column(Modifier.clickable(onClick = onOpen)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(10.dp))
                .background(VexelColors.Surface),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null) {
                AsyncImage(
                    model = thumbnail,
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Movie, contentDescription = null, tint = VexelColors.TextMuted)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                if (project.mode == ProjectMode.IMAGE_EDIT) {
                    Icon(Icons.Rounded.Image, contentDescription = "Photo", tint = Color.White, modifier = Modifier.size(12.dp))
                } else {
                    Text(TimelineMath.formatRuler(project.totalDurationMs), color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(top = 6.dp)
            ) {
                Text(
                    text = project.name,
                    color = VexelColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DateUtils.getRelativeTimeSpanString(
                        project.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                    ).toString(),
                    color = VexelColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            Box {
                Box(
                    Modifier
                        .size(32.dp)
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Project options",
                        tint = VexelColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = VexelColors.Danger) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = VexelColors.Danger)
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
