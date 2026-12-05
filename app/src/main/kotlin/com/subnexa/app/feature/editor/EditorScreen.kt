package com.subnexa.app.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.SubNexaTopBar
import com.subnexa.app.core.designsystem.TimecodeText
import com.subnexa.app.feature.preview.PreviewScreen
import com.subnexa.app.feature.timeline.Timeline
import com.subnexa.core.format.formatEditorTime
import kotlinx.coroutines.delay

/** Portrait editor: preview pinned at the top, timeline, edit card and toolbar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    projectId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel: EditorViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val subtitleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.import(uri) }

    val controller = rememberPreviewController(state.project?.videoUri) { ms ->
        viewModel.updatePosition(ms)
    }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let {
                viewModel.updatePosition(it.currentPosition())
                viewModel.updatePlaying(it.isPlaying())
            }
            delay(50)
        }
    }

    val message = state.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    if (state.previewVisible) {
        PreviewScreen(
            controller = controller,
            cues = state.cues,
            positionMs = state.positionMs,
            style = state.style,
            onPosition = viewModel::updatePosition,
            onClose = { viewModel.setSheet(EditorSheet.PREVIEW, false) }
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SubNexaTopBar(
                title = state.project?.name ?: stringResource(R.string.editor_title),
                navigationIcon = SubNexaIcons.Back,
                onNavigateUp = onBack,
                actions = {
                    TextButton(onClick = { subtitleLauncher.launch(SUBTITLE_MIME_TYPES) }) {
                        Text(stringResource(R.string.editor_import))
                    }
                    TextButton(onClick = { viewModel.setSheet(EditorSheet.EXPORT, true) }) {
                        Text(stringResource(R.string.editor_export))
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolbarIcon(SubNexaIcons.Add, R.string.editor_add, viewModel::addCue)
                    ToolbarIcon(SubNexaIcons.ContentCopy, R.string.editor_split, viewModel::splitAtPlayhead)
                    ToolbarIcon(SubNexaIcons.Save, R.string.editor_merge, viewModel::mergeWithNext)
                    ToolbarIcon(SubNexaIcons.Delete, R.string.action_delete, viewModel::deleteCues)
                    ToolbarIcon(SubNexaIcons.Undo, R.string.action_undo, viewModel::undo, state.canUndo)
                    ToolbarIcon(SubNexaIcons.Redo, R.string.editor_redo, viewModel::redo, state.canRedo)
                    if (state.selection.size > 1) {
                        TextButton(onClick = { viewModel.shiftTime(-1_000) }) {
                            Text(stringResource(R.string.editor_shift_earlier))
                        }
                        TextButton(onClick = { viewModel.shiftTime(1_000) }) {
                            Text(stringResource(R.string.editor_shift_later))
                        }
                        ToolbarIcon(SubNexaIcons.Edit, R.string.editor_set_style) {
                            viewModel.setSheet(EditorSheet.APPEARANCE, true)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                if (!state.previewVisible) {
                    VideoPreview(
                        controller = controller,
                        cues = state.cues,
                        positionMs = state.positionMs,
                        style = state.style,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = {
                    if (controller?.isPlaying() == true) controller.pause() else controller?.play()
                }) {
                    Icon(
                        if (state.isPlaying) SubNexaIcons.Pause else SubNexaIcons.Play,
                        contentDescription = stringResource(R.string.editor_play_pause)
                    )
                }
                TimecodeText(
                    text = "${formatEditorTime(state.positionMs)} / ${formatEditorTime(state.project?.durationMs ?: 0)}"
                )
                TextButton(onClick = { viewModel.setSheet(EditorSheet.OVERVIEW, true) }) {
                    Text(stringResource(R.string.editor_cues, state.cues.size))
                }
                IconButton(onClick = { viewModel.setSheet(EditorSheet.APPEARANCE, true) }) {
                    Icon(SubNexaIcons.Edit, contentDescription = stringResource(R.string.editor_appearance))
                }
                IconButton(onClick = { viewModel.setSheet(EditorSheet.PREVIEW, true) }) {
                    Icon(SubNexaIcons.Fullscreen, contentDescription = stringResource(R.string.editor_preview))
                }
            }
            Timeline(
                cues = state.cues,
                durationMs = state.project?.durationMs ?: 0,
                positionMs = state.positionMs,
                selection = state.selection,
                waveform = state.waveform,
                snapping = state.snapping,
                onToggleSelect = viewModel::toggleSelection,
                onClearSelection = viewModel::clearSelection,
                onMove = viewModel::moveCue,
                onTrim = { index, edge, time -> viewModel.trimCue(index, edge, time) },
                onScrub = { ms ->
                    controller?.seekTo(ms)
                    viewModel.updatePosition(ms)
                },
                onSelect = { index ->
                    viewModel.select(index)
                    state.cues.getOrNull(index)?.let {
                        controller?.seekTo(it.startMs)
                        viewModel.updatePosition(it.startMs)
                    }
                }
            )
            EditCard(
                cues = state.cues,
                selection = state.selection,
                onTextChange = viewModel::setText,
                onNudge = viewModel::nudge,
                onPrevious = {
                    val current = state.selection.firstOrNull() ?: return@EditCard
                    if (current > 0) {
                        viewModel.select(current - 1)
                        state.cues.getOrNull(current - 1)?.let { controller?.seekTo(it.startMs) }
                    }
                },
                onNext = {
                    val current = state.selection.firstOrNull() ?: return@EditCard
                    if (current + 1 < state.cues.size) {
                        viewModel.select(current + 1)
                        state.cues.getOrNull(current + 1)?.let { controller?.seekTo(it.startMs) }
                    }
                },
                onQualityClick = { viewModel.fixSafeIssues() }
            )
        }
    }

    EditorSheets(viewModel, state, onDismissMessage = viewModel::consumeMessage)
}

@Composable
private fun ToolbarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelRes: Int,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = stringResource(labelRes), modifier = Modifier.size(24.dp))
    }
}

private val SUBTITLE_MIME_TYPES = arrayOf(
    "application/x-subrip", "text/vtt", "text/plain", "application/json", "text/*", "*/*"
)
