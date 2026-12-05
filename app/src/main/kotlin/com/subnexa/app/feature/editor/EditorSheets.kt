package com.subnexa.app.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.subnexa.app.R
import com.subnexa.app.data.model.SubtitleAlignment
import com.subnexa.app.data.model.SubtitlePosition
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.feature.export.ExportService
import com.subnexa.core.format.SubtitleFormat
import com.subnexa.core.format.WriteOptions
import com.subnexa.core.format.formatEditorTime
import com.subnexa.core.model.Cue
import com.subnexa.core.quality.QualityChecker

/** All editor sheets and dialogs in one place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorSheets(viewModel: EditorViewModel, state: EditorUiState, onDismissMessage: () -> Unit) {
    if (state.appearanceVisible) {
        ModalBottomSheet(onDismissRequest = { viewModel.setSheet(EditorSheet.APPEARANCE, false) }) {
            AppearanceSheet(state.style, viewModel::setStyle)
        }
    }
    if (state.exportVisible) {
        ModalBottomSheet(onDismissRequest = { viewModel.setSheet(EditorSheet.EXPORT, false) }) {
            ExportSheet(viewModel, state)
        }
    }
    if (state.overviewVisible) {
        ModalBottomSheet(onDismissRequest = { viewModel.setSheet(EditorSheet.OVERVIEW, false) }) {
            CueOverviewSheet(
                cues = state.cues,
                onReplaceAll = viewModel::replaceAllText,
                onJump = { index ->
                val cue = state.cues.getOrNull(index) ?: return@CueOverviewSheet
                viewModel.select(index)
                viewModel.updatePosition(cue.startMs)
                viewModel.setSheet(EditorSheet.OVERVIEW, false)
            })
        }
    }
    val pending = state.pendingImport
    if (pending != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissImport,
            title = { Text(stringResource(R.string.import_overlap_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.import_overlap_body,
                        pending.result.cues.size,
                        QualityChecker.check(pending.result.cues).count { it.type.name == "OVERLAP" }
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.applyImport(true) }) {
                    Text(stringResource(R.string.import_normalize))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.applyImport(false) }) {
                    Text(stringResource(R.string.import_keep))
                }
            }
        )
    }
}

/** Live style editor; every change updates the overlay immediately. */
@Composable
private fun AppearanceSheet(style: SubtitleStyle, onChange: (SubtitleStyle) -> Unit) {
    val presets = listOf(0xFFE8EAFF, 0xFFFFFFFF, 0xFFFFB020, 0xFF3DD68C)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.appearance_size), Modifier.weight(1f))
            Slider(
                value = style.fontSizeSp.toFloat(),
                onValueChange = { onChange(style.copy(fontSizeSp = it.toInt().coerceIn(12, 48))) },
                valueRange = 12f..48f
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.appearance_outline), Modifier.weight(1f))
            Slider(
                value = style.outlineDp.toFloat(),
                onValueChange = { onChange(style.copy(outlineDp = it.toInt().coerceIn(0, 6))) },
                valueRange = 0f..6f
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { color ->
                androidx.compose.material3.Button(onClick = { onChange(style.copy(colorArgb = color)) }) {
                    Text("■", color = Color(color))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.appearance_background), Modifier.weight(1f))
            Switch(
                checked = style.backgroundBox,
                onCheckedChange = { onChange(style.copy(backgroundBox = it)) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitlePosition.entries.forEach { position ->
                FilterChip(
                    selected = style.position == position,
                    onClick = { onChange(style.copy(position = position)) },
                    label = { Text(position.name.lowercase()) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleAlignment.entries.forEach { alignment ->
                FilterChip(
                    selected = style.alignment == alignment,
                    onClick = { onChange(style.copy(alignment = alignment)) },
                    label = { Text(alignment.name.lowercase()) }
                )
            }
        }
    }
}

/** Format choice, BOM option, Save (SAF) and Share (FileProvider). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(viewModel: EditorViewModel, state: EditorUiState) {
    var format by remember { mutableStateOf(SubtitleFormat.SRT) }
    var bom by remember { mutableStateOf(false) }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) viewModel.exportTo(uri, format, WriteOptions(bom = bom)) }
    val shareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.export_title), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleFormat.entries.forEach { option ->
                FilterChip(
                    selected = format == option,
                    onClick = { format = option },
                    label = { Text(option.name) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.export_bom), Modifier.weight(1f))
            Switch(checked = bom, onCheckedChange = { bom = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Button(onClick = { createDocument.launch("subtitles.${format.name.lowercase()}") }) {
                Text(stringResource(R.string.export_save))
            }
            androidx.compose.material3.Button(onClick = {
                viewModel.share(format) { intent -> shareLauncher.launch(intent) }
            }) {
                Text(stringResource(R.string.export_share))
            }
        }
    }
}

/** Searchable, virtualized cue list used for navigation only. */
@Composable
private fun CueOverviewSheet(
    cues: List<Cue>,
    onReplaceAll: (String, String) -> Unit,
    onJump: (Int) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    val filtered = remember(query, cues) {
        cues.mapIndexed { index, cue -> index to cue }
            .filter { query.isBlank() || it.second.text.contains(query, true) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text(stringResource(R.string.overview_search)) },
            modifier = Modifier.fillMaxWidth()
        )
        if (query.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.overview_replace_with)) },
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onReplaceAll(query, replacement) }) {
                    Text(stringResource(R.string.overview_replace_all))
                }
            }
            Text(stringResource(R.string.overview_results, filtered.size))
        }
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(filtered) { index, entry ->
                val cue = entry.second
                TextButton(
                    onClick = { onJump(entry.first) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "%d  %s  %s".format(
                            index + 1,
                            formatEditorTime(cue.startMs),
                            cue.text.replace('\n', ' ')
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
