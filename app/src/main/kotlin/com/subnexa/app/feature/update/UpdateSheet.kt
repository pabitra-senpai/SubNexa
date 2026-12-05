package com.subnexa.app.feature.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.subnexa.app.BuildConfig
import com.subnexa.app.R
import com.subnexa.app.data.update.UpdateInfo
import com.subnexa.app.data.update.UpdateLogic
import com.subnexa.app.data.update.UpdateState
import com.subnexa.app.data.update.WhatsNew

/** Bottom sheet for the whole updater state machine. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
    state: UpdateState,
    onUpdateNow: (UpdateInfo) -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (state) {
                UpdateState.Idle -> Text(stringResource(R.string.update_title))
                UpdateState.Checking -> {
                    Text(stringResource(R.string.update_checking), style = MaterialTheme.typography.titleLarge)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                UpdateState.UpToDate -> {
                    Text(stringResource(R.string.update_up_to_date), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                is UpdateState.Available -> AvailableContent(
                    info = state.info,
                    onUpdateNow = { onUpdateNow(state.info) },
                    onLater = onLater,
                    onSkip = onSkip
                )
                is UpdateState.Downloading -> {
                    Text(stringResource(R.string.update_downloading), style = MaterialTheme.typography.titleLarge)
                    LinearProgressIndicator(
                        progress = { state.percent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.update_progress, state.percent))
                }
                UpdateState.Verifying -> {
                    Text(stringResource(R.string.update_verifying), style = MaterialTheme.typography.titleLarge)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                UpdateState.ReadyToInstall -> {
                    Text(stringResource(R.string.update_ready), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.update_ready_body))
                    Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.update_install))
                    }
                }
                UpdateState.NeedsInstallPermission -> {
                    Text(stringResource(R.string.update_permission_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.update_permission_body))
                    Button(
                        onClick = { openInstallPermission(LocalContext.current) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.update_open_settings)) }
                    TextButton(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.update_install))
                    }
                }
                UpdateState.Installing -> {
                    Text(stringResource(R.string.update_installing), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.update_installing_body))
                }
                is UpdateState.Failed -> {
                    Text(stringResource(R.string.update_failed), style = MaterialTheme.typography.titleLarge)
                    Text(state.reason, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.update_retry)) }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                    }
                }
            }
            if (state !is UpdateState.Available && state !is UpdateState.Failed) {
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_done))
                }
            }
        }
    }
}

@Composable
private fun AvailableContent(
    info: UpdateInfo,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit
) {
    Text(
        stringResource(R.string.update_available, info.versionName),
        style = MaterialTheme.typography.titleLarge
    )
    val asset = UpdateLogic.assetFor(BuildConfig.VARIANT, info)
    if (asset != null) {
        Text(
            stringResource(R.string.update_size, (asset.size / (1024 * 1024)).toInt()),
            style = MaterialTheme.typography.bodyMedium
        )
    } else {
        Text(
            stringResource(R.string.update_variant_missing, BuildConfig.VARIANT),
            color = MaterialTheme.colorScheme.error
        )
    }
    if (UpdateLogic.isBelowMinimum(BuildConfig.VERSION_CODE, info.minVersionCode)) {
        Text(
            stringResource(R.string.update_required),
            color = MaterialTheme.colorScheme.error
        )
    }
    if (info.notes.isNotBlank()) {
        Text(stringResource(R.string.update_notes), style = MaterialTheme.typography.titleSmall)
        Text(info.notes, style = MaterialTheme.typography.bodyMedium)
    }
    Button(
        onClick = onUpdateNow,
        enabled = asset != null,
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(R.string.update_now)) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) }
        TextButton(onClick = onSkip) { Text(stringResource(R.string.update_skip)) }
    }
}

/** One-time release notes shown after the new version starts. */
@Composable
fun WhatsNewDialog(whatsNew: WhatsNew, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.whats_new_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) { Text(whatsNew.notes) }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

private fun openInstallPermission(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
