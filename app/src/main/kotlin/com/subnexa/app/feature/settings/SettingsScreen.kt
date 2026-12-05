package com.subnexa.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.subnexa.app.BuildConfig
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SectionLabel
import com.subnexa.app.core.designsystem.SubNexaCard
import com.subnexa.app.core.designsystem.SubNexaTopBar
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.data.model.SubtitleAlignment
import com.subnexa.app.data.model.SubtitlePosition
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.engine.whisper.WhisperLanguage
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Settings: appearance, transcription, downloads, updates, storage and diagnostics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showStyleSheet by remember { mutableStateOf(false) }
    val defaultStyle = remember(state.settings.defaultStyleJson) {
        runCatching {
            Json.decodeFromString<SubtitleStyle>(state.settings.defaultStyleJson)
        }.getOrDefault(SubtitleStyle.Default)
    }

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
                title = stringResource(R.string.action_settings),
                navigationIcon = SubNexaIcons.Back,
                onNavigateUp = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { SectionLabel(stringResource(R.string.settings_appearance)) }
            item {
                SubNexaCard {
                    ChoiceSetting(
                        title = stringResource(R.string.settings_theme),
                        value = themeLabel(state.settings.themeMode),
                        options = listOf(
                            ThemeMode.SYSTEM.name to stringResource(R.string.settings_theme_system),
                            ThemeMode.DARK.name to stringResource(R.string.settings_theme_dark),
                            ThemeMode.LIGHT.name to stringResource(R.string.settings_theme_light)
                        ),
                        onSelect = { viewModel.setTheme(ThemeMode.valueOf(it)) }
                    )
                }
            }

            item { SectionLabel(stringResource(R.string.settings_subtitles)) }
            item {
                SubNexaCard {
                    SwitchSetting(
                        title = stringResource(R.string.settings_snapping),
                        subtitle = stringResource(R.string.settings_snapping_body),
                        checked = state.settings.snapping,
                        onChange = viewModel::setSnapping
                    )
                    ChoiceSetting(
                        title = stringResource(R.string.settings_language),
                        value = languageLabel(state.languages, state.settings.language),
                        options = languageOptions(state.languages),
                        onSelect = viewModel::setLanguage
                    )
                    ChoiceSetting(
                        title = stringResource(R.string.settings_default_model),
                        value = state.models.firstOrNull { it.entry.id == state.settings.defaultModelId }
                            ?.entry?.name ?: state.settings.defaultModelId,
                        options = state.models.map {
                            it.entry.id to
                                "${it.entry.name}${if (it.installed) " ✓" else ""}"
                        },
                        onSelect = viewModel::setDefaultModel
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showStyleSheet = true }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.settings_default_style),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            stringResource(R.string.settings_default_style_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_downloads)) }
            item {
                SubNexaCard {
                    SwitchSetting(
                        title = stringResource(R.string.models_wifi_only),
                        subtitle = stringResource(R.string.settings_wifi_only_body),
                        checked = state.settings.wifiOnly,
                        onChange = viewModel::setWifiOnly
                    )
                    ChoiceSetting(
                        title = stringResource(R.string.settings_update_channel),
                        value = channelLabel(state.settings.updateChannel),
                        options = listOf(
                            "stable" to stringResource(R.string.settings_channel_stable),
                            "beta" to stringResource(R.string.settings_channel_beta)
                        ),
                        onSelect = viewModel::setChannel
                    )
                    SwitchSetting(
                        title = stringResource(R.string.settings_daily_check),
                        subtitle = stringResource(R.string.settings_daily_check_body),
                        checked = state.settings.dailyUpdateCheck,
                        onChange = viewModel::setDailyUpdateCheck
                    )
                }
            }

            item { SectionLabel(stringResource(R.string.settings_updates)) }
            item {
                SubNexaCard {
                    Text(
                        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VARIANT),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (state.updateRequired) {
                        Text(
                            stringResource(R.string.settings_update_required),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = viewModel::checkForUpdates) {
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_storage)) }
            item {
                SubNexaCard {
                    Text(
                        stringResource(
                            R.string.settings_storage_models,
                            viewModel.formatBytes(state.modelStorageBytes)
                        )
                    )
                    Text(
                        stringResource(
                            R.string.settings_storage_cache,
                            viewModel.formatBytes(state.cacheBytes)
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onOpenModels) {
                            Text(stringResource(R.string.models_title))
                        }
                        TextButton(onClick = {
                            viewModel.clearCache()
                            viewModel.refreshStorage()
                        }) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_about_section)) }
            item {
                SubNexaCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAbout)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.settings_about),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            stringResource(R.string.settings_about_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = viewModel::shareDiagnostics) {
                        Text(stringResource(R.string.diagnostics_share))
                    }
                }
            }
        }
    }

    if (showStyleSheet) {
        DefaultStyleSheet(
            style = defaultStyle,
            onChange = viewModel::setDefaultStyle,
            onDismiss = { showStyleSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultStyleSheet(
    style: SubtitleStyle,
    onChange: (SubtitleStyle) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(style) }
    ModalBottomSheet(onDismissRequest = { onChange(draft); onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.settings_default_style),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                stringResource(R.string.settings_default_style_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.appearance_size), Modifier.weight(1f))
                Slider(
                    value = draft.fontSizeSp.toFloat(),
                    onValueChange = { draft = draft.copy(fontSizeSp = it.toInt().coerceIn(12, 48)) },
                    valueRange = 12f..48f
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.appearance_outline), Modifier.weight(1f))
                Slider(
                    value = draft.outlineDp.toFloat(),
                    onValueChange = { draft = draft.copy(outlineDp = it.toInt().coerceIn(0, 6)) },
                    valueRange = 0f..6f
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.appearance_background), Modifier.weight(1f))
                Switch(
                    checked = draft.backgroundBox,
                    onCheckedChange = { draft = draft.copy(backgroundBox = it) }
                )
            }
            Text(stringResource(R.string.appearance_color))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0xFFE8EAFFL to stringResource(R.string.appearance_color_default),
                    0xFFFFFFFFL to stringResource(R.string.appearance_color_white),
                    0xFFFFB020L to stringResource(R.string.appearance_color_amber),
                    0xFF3DD68CL to stringResource(R.string.appearance_color_green)
                ).forEach { (argb, label) ->
                    FilterChip(
                        selected = draft.colorArgb == argb,
                        onClick = { draft = draft.copy(colorArgb = argb) },
                        label = { Text(label) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtitlePosition.entries.forEach { position ->
                    FilterChip(
                        selected = draft.position == position,
                        onClick = { draft = draft.copy(position = position) },
                        label = { Text(position.name.lowercase()) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtitleAlignment.entries.forEach { alignment ->
                    FilterChip(
                        selected = draft.alignment == alignment,
                        onClick = { draft = draft.copy(alignment = alignment) },
                        label = { Text(alignment.name.lowercase()) }
                    )
                }
            }
            Button(onClick = { onChange(draft); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_done))
            }
        }
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ChoiceSetting(
    title: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    }
                )
            }
        }
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
    ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
    ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
}

@Composable
private fun channelLabel(channel: String): String = when (channel) {
    "beta" -> stringResource(R.string.settings_channel_beta)
    else -> stringResource(R.string.settings_channel_stable)
}

@Composable
private fun languageLabel(languages: List<WhisperLanguage>, code: String): String {
    if (code == "auto") return stringResource(R.string.whisper_language_auto)
    return languages.firstOrNull { it.code == code }?.let { "${it.code} — ${it.name}" } ?: code
}

@Composable
private fun languageOptions(languages: List<WhisperLanguage>): List<Pair<String, String>> {
    val auto = stringResource(R.string.whisper_language_auto)
    return remember(languages, auto) {
        listOf("auto" to auto) + languages.map { it.code to "${it.code} — ${it.name}" }
    }
}
