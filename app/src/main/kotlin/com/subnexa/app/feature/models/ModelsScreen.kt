package com.subnexa.app.feature.models

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import com.subnexa.app.core.designsystem.SubNexaCard
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.SubNexaTopBar

/** Model manager screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    val viewModel: ModelsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> if (uri != null) viewModel.import(uri) }

    val message = state.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            SubNexaTopBar(
                title = stringResource(R.string.models_title),
                navigationIcon = if (onBack != null) SubNexaIcons.Back else null,
                onNavigateUp = onBack
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.models_wifi_only))
                Switch(checked = state.wifiOnly, onCheckedChange = viewModel::setWifiOnly)
            }
            Text(
                stringResource(R.string.models_storage_used, state.storageUsed / (1024 * 1024)),
                style = MaterialTheme.typography.labelMedium
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.updateRequired) {
                    item {
                        SubNexaCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.settings_update_required),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                items(state.models, key = { it.entry.id }) { availability ->
                    val entry = availability.entry
                    SubNexaCard(modifier = Modifier.fillMaxWidth()) {
                        Text(entry.name, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.models_size, entry.sizeBytes / (1024 * 1024)))
                        Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
                        if (availability.recommended) {
                            Text(stringResource(R.string.models_recommended))
                        }
                        if (!availability.installed && !availability.allowedByTier) {
                            Text(
                                stringResource(R.string.models_tier_warning),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        val progress = state.progress[entry.id] ?: -1
                        if (progress in 0..100) LinearProgressIndicator(progress = { progress / 100f })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (availability.installed) {
                                TextButton(onClick = { viewModel.delete(entry) }) {
                                    Text(stringResource(R.string.action_delete))
                                }
                            } else {
                                TextButton(onClick = { viewModel.download(entry) }) {
                                    Text(stringResource(R.string.models_get))
                                }
                                TextButton(onClick = {
                                    viewModel.startImport(entry.id)
                                    importLauncher.launch(arrayOf("*/*"))
                                }) {
                                    Text(stringResource(R.string.models_import_file))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
