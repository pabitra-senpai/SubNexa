package com.subnexa.app.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.subnexa.app.R
import com.subnexa.app.data.media.SubtitleTrackInfo
import com.subnexa.app.data.media.TrackScanState

/** Track picker shown when a video contains text subtitle tracks (F3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackPickerSheet(
    scan: TrackScanState,
    counts: Map<Int, Int>,
    progress: Float,
    onEstimate: (SubtitleTrackInfo) -> Unit,
    onUse: (SubtitleTrackInfo) -> Unit,
    onImportFile: () -> Unit,
    onWhisper: () -> Unit,
    onDismiss: () -> Unit
) {
    val tracks = (scan as? TrackScanState.Found)?.tracks ?: emptyList()
    val textTracks = tracks.filter { it.isText && !it.isCe }
    val imageTracks = tracks.filter { !it.isText && !it.isCe }
    val ceTracks = tracks.filter { it.isCe }
    var selected by remember { mutableStateOf<SubtitleTrackInfo?>(textTracks.firstOrNull()) }

    LaunchedEffect(textTracks) { textTracks.forEach(onEstimate) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.track_picker_title), style = MaterialTheme.typography.titleLarge)
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(textTracks, key = { it.index }) { track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected?.index == track.index, onClick = { selected = track })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    R.string.track_row,
                                    track.language ?: stringResource(R.string.track_unknown_language),
                                    track.mime.substringAfterLast('/'),
                                    counts[track.index] ?: 0
                                )
                            )
                            if (track.isDefault || track.isForced) {
                                Text(
                                    stringResource(
                                        R.string.track_flags,
                                        track.isDefault, track.isForced
                                    ),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
                if (imageTracks.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.track_image_note, imageTracks.size),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (ceTracks.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.track_ce_note, ceTracks.size),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (progress > 0f && progress < 1f) LinearProgressIndicator(progress = { progress })
            Button(
                onClick = { selected?.let(onUse) },
                enabled = selected != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.track_use)) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = onImportFile) { Text(stringResource(R.string.track_import_file)) }
                TextButton(onClick = onWhisper) { Text(stringResource(R.string.track_whisper)) }
            }
        }
    }
}

/** Honest status dialog for image-only, no-track and error paths. */
@Composable
fun TrackMessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.track_message_title)) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } }
    )
}
