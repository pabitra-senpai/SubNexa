package com.subnexa.app.feature.library

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SubNexaCard
import com.subnexa.app.core.designsystem.SubNexaEmptyState
import com.subnexa.app.core.designsystem.SubNexaFab
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.SubNexaPrimaryButton
import com.subnexa.app.core.designsystem.SubNexaTopBar
import com.subnexa.app.feature.transcribe.WhisperSetupSheet
import com.subnexa.app.core.designsystem.TimecodeText
import com.subnexa.app.data.repo.ProjectSort
import com.subnexa.app.data.repo.ProjectSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Library home: project grid, sorting, CRUD and relink. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenProject: (Long) -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel: LibraryViewModel = hiltViewModel()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var sortExpanded by remember { mutableStateOf(false) }
    var relinkTarget by remember { mutableStateOf<Long?>(null) }

    val openVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            persistReadPermission(context, uri)
            viewModel.openVideo(uri.toString())
        }
    }
    val pickVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) viewModel.openVideo(uri.toString())
    }
    val openVideo = { openVideoLauncher.launch(arrayOf("video/*")) }
    val pickVideo = {
        pickVideoLauncher.launch(
            ActivityResultContracts.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val subtitleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importIntoNewProject(uri.toString()) }

    val relinkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            persistReadPermission(context, uri)
            relinkTarget?.let { viewModel.relink(it, uri.toString()) }
        }
        relinkTarget = null
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.Message -> snackbarHostState.showSnackbar(event.text)
                is LibraryEvent.OpenEditor -> onOpenProject(event.projectId)
            }
        }
    }

    val whisperUri = state.whisperSetupUri
    if (whisperUri != null) {
        WhisperSetupSheet(
            videoUri = whisperUri,
            onDismiss = viewModel::dismissWhisperSetup,
            onStarted = viewModel::openExistingProject
        )
    }
    val scan = state.scanState
    if (scan != null && scan !is com.subnexa.app.data.media.TrackScanState.Scanning) {
        TrackPickerSheet(
            scan = scan,
            counts = state.trackCounts,
            progress = state.extractionProgress,
            onEstimate = viewModel::estimateCues,
            onUse = viewModel::useTrack,
            onImportFile = {
                viewModel.importFileInstead()
                subtitleLauncher.launch(SUBTITLE_MIMES)
            },
            onWhisper = viewModel::whisperInstead,
            onDismiss = viewModel::importFileInstead
        )
    }
    val trackMessage = state.trackMessage
    if (trackMessage != null) {
        TrackMessageDialog(trackMessage, viewModel::dismissTrackMessage)
    }

    if (state.renameTarget != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelRename,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = state.renameText,
                    onValueChange = viewModel::changeRenameText,
                    singleLine = true,
                    label = { Text(stringResource(R.string.library_project_name)) }
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmRename) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelRename) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SubNexaTopBar(
                title = stringResource(R.string.library_title),
                actions = {
                    androidx.compose.material3.IconButton(onClick = onOpenModels) {
                        androidx.compose.material3.Icon(
                            SubNexaIcons.Storage,
                            contentDescription = stringResource(R.string.models_title)
                        )
                    }
                    androidx.compose.material3.IconButton(onClick = onOpenSettings) {
                        androidx.compose.material3.Icon(
                            SubNexaIcons.Settings,
                            contentDescription = stringResource(R.string.action_settings)
                        )
                    }
                    Box {
                        IconButton(onClick = { sortExpanded = true }) {
                            Icon(
                                SubNexaIcons.More,
                                contentDescription = stringResource(R.string.library_sort)
                            )
                        }
                        DropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false }
                        ) {
                            ProjectSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(option)) },
                                    onClick = {
                                        viewModel.setSort(option)
                                        sortExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            SubNexaFab(
                icon = SubNexaIcons.Add,
                label = stringResource(R.string.library_open_video),
                onClick = openVideo
            )
        }
    ) { padding ->
        if (projects.isEmpty()) {
            SubNexaEmptyState(
                title = stringResource(R.string.library_empty_title),
                body = stringResource(R.string.library_empty_body),
                actionLabel = stringResource(R.string.library_open_video),
                onAction = openVideo,
                secondaryActionLabel = stringResource(R.string.library_pick_video),
                onSecondaryAction = pickVideo,
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(projects, key = { it.project.id }) { summary ->
                    ProjectCard(
                        summary = summary,
                        needsRelink = summary.project.id in state.needsRelink,
                        onClick = { onOpenProject(summary.project.id) },
                        onRename = { viewModel.startRename(summary.project.id, summary.project.name) },
                        onDuplicate = { viewModel.duplicate(summary.project.id) },
                        onDelete = { viewModel.delete(summary.project.id) },
                        onRelink = {
                            relinkTarget = summary.project.id
                            relinkLauncher.launch(arrayOf("video/*"))
                        }
                    )
                }
            }
        }
    }

    val pendingUndo = state.pendingUndo
    LaunchedEffect(pendingUndo) {
        if (pendingUndo != null) {
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.library_deleted, pendingUndo.project.name),
                actionLabel = context.getString(R.string.action_undo)
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoDelete()
            } else {
                viewModel.dismissUndo()
            }
        }
    }

}

/** One grid cell: thumbnail, name, duration, cue count and source badge. */
@Composable
private fun ProjectCard(
    summary: ProjectSummary,
    needsRelink: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onRelink: () -> Unit
) {
    val project = summary.project
    val hasCues = summary.cueCount > 0
    var menuExpanded by remember { mutableStateOf(false) }
    var thumbnail by remember(project.thumbnailPath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(project.thumbnailPath) {
        val path = project.thumbnailPath ?: return@LaunchedEffect
        thumbnail = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }

    SubNexaCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!hasCues) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = MaterialTheme.colorScheme.outline,
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                            )
                        )
                    }
                } else Modifier
            ),
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            val image = thumbnail
            if (image != null) {
                Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(SubNexaIcons.Video, contentDescription = null, modifier = Modifier.size(40.dp))
            }
        }
        Text(
            text = project.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        TimecodeText(text = formatDuration(project.durationMs))
        Text(
            text = stringResource(R.string.library_card_meta, summary.cueCount, sourceLabel(project.sourceType)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (needsRelink) {
            TextButton(onClick = onRelink) {
                Text(stringResource(R.string.library_relink_video))
            }
        } else if (!hasCues) {
            TextButton(onClick = onClick) {
                Text(stringResource(R.string.library_add_subtitles))
            }
        }
        Box(modifier = Modifier.align(Alignment.End)) {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(SubNexaIcons.More, contentDescription = stringResource(R.string.library_project_actions))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_rename)) },
                    onClick = { menuExpanded = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_duplicate)) },
                    onClick = { menuExpanded = false; onDuplicate() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete)) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun sortLabel(option: ProjectSort) = when (option) {
    ProjectSort.RECENT -> stringResource(R.string.library_sort_recent)
    ProjectSort.NAME -> stringResource(R.string.library_sort_name)
    ProjectSort.DURATION -> stringResource(R.string.library_sort_duration)
}

@Composable
private fun sourceLabel(type: com.subnexa.app.data.db.SourceType) = when (type) {
    com.subnexa.app.data.db.SourceType.EMBEDDED -> stringResource(R.string.source_embedded)
    com.subnexa.app.data.db.SourceType.WHISPER -> stringResource(R.string.source_whisper)
    com.subnexa.app.data.db.SourceType.IMPORTED -> stringResource(R.string.source_imported)
    com.subnexa.app.data.db.SourceType.MANUAL -> stringResource(R.string.source_manual)
}

/** mm:ss or h:mm:ss presentation for project cards. */
internal fun formatDuration(durationMs: Long): String {
    val total = durationMs / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private val SUBTITLE_MIMES = arrayOf(
    "application/x-subrip", "text/vtt", "text/plain", "application/json", "text/*", "*/*"
)

private fun persistReadPermission(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // Photo Picker URIs may not be persistable; relink handles later loss.
    }
}
