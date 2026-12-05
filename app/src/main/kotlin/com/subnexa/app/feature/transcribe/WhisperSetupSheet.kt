package com.subnexa.app.feature.transcribe

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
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
import com.subnexa.app.data.models.ModelAvailability
import com.subnexa.engine.whisper.WhisperLanguage

/** Whisper setup sheet: model, language, task, background and honest warnings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhisperSetupSheet(
    videoUri: String,
    onDismiss: () -> Unit,
    onStarted: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel: WhisperSetupViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* The service still runs if the grant is denied; progress is in the app UI. */ }

    LaunchedEffect(videoUri) { viewModel.prepare(videoUri) }

    LaunchedEffect(state.startedProjectId) {
        state.startedProjectId?.let(onStarted)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.whisper_setup_title), style = MaterialTheme.typography.titleLarge)
            ModelSelector(state.models)
            SearchableLanguageList(state, viewModel::setLanguageQuery, viewModel::setLanguage)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { viewModel.setTask("transcribe") }) {
                    Text(stringResource(R.string.whisper_task_transcribe))
                }
                TextButton(onClick = { viewModel.setTask("translate") }) {
                    Text(stringResource(R.string.whisper_task_translate))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.whisper_background))
                Switch(checked = state.background, onCheckedChange = viewModel::setBackground)
            }
            if (state.batterySaver) {
                Text(
                    stringResource(R.string.whisper_battery_warning),
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                stringResource(R.string.whisper_quality_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.interruptedWindows > 0) {
                Text(stringResource(R.string.whisper_interrupted, state.interruptedWindows))
                TextButton(onClick = { viewModel.cancel() }) {
                    Text(stringResource(R.string.whisper_keep_partial))
                }
            }
            val progress = state.progress
            if (progress is TranscriptionState.Transcribing) {
                LinearProgressIndicator(progress = { progress.percent / 100f })
                Text(stringResource(R.string.whisper_progress, progress.percent))
                TextButton(onClick = viewModel::cancel) { Text(stringResource(R.string.action_cancel)) }
            }
            val message = state.message
            if (message != null) {
                Text(message, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    viewModel.start()
                },
                enabled = state.models.isNotEmpty() && state.progress !is TranscriptionState.Transcribing,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.whisper_start)) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun ModelSelector(models: List<ModelAvailability>) {
    if (models.isEmpty()) {
        Text(stringResource(R.string.whisper_no_models))
        return
    }
    Column {
        models.forEach { availability ->
            Text(
                "${availability.entry.name} · ${availability.entry.sizeBytes / (1024 * 1024)} MB",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun SearchableLanguageList(
    state: WhisperSetupUiState,
    onQuery: (String) -> Unit,
    onSelect: (String) -> Unit
) {
    val filtered = remember(state.languageQuery, state.languages) {
        val query = state.languageQuery
        if (query.isBlank()) state.languages.take(5)
        else state.languages.filter {
            it.code.contains(query, true) || it.name.contains(query, true)
        }.take(20)
    }
    OutlinedTextField(
        value = state.languageQuery,
        onValueChange = onQuery,
        singleLine = true,
        label = { Text(stringResource(R.string.whisper_language_search)) },
        modifier = Modifier.fillMaxWidth()
    )
    Text(stringResource(R.string.whisper_language_selected, state.selectedLanguage))
    LazyColumn(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        item {
            TextButton(onClick = { onSelect("auto") }) {
                Text(stringResource(R.string.whisper_language_auto))
            }
        }
        items(filtered) { language: WhisperLanguage ->
            TextButton(onClick = { onSelect(language.code) }, modifier = Modifier.fillMaxWidth()) {
                Text("${language.code} — ${language.name}")
            }
        }
    }
}
