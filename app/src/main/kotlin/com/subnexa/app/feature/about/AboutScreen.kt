package com.subnexa.app.feature.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.subnexa.app.BuildConfig
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SectionLabel
import com.subnexa.app.core.designsystem.SubNexaCard
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.SubNexaTopBar

/** About, version information and third-party licenses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            SubNexaTopBar(
                title = stringResource(R.string.about_title),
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
            item {
                SubNexaCard {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.about_variant, BuildConfig.VARIANT, BuildConfig.BUILD_TYPE),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.about_offline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { SectionLabel(stringResource(R.string.about_licenses)) }
            items(ThirdPartyLicenses.entries) { entry ->
                SubNexaCard {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    Text(entry.license, style = MaterialTheme.typography.labelMedium)
                    Text(
                        entry.notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                SubNexaCard {
                    Text(stringResource(R.string.about_source), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "https://github.com/${BuildConfig.GITHUB_REPO}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.about_no_warranty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
