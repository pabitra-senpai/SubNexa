package com.subnexa.app.feature.library

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SubNexaEmptyState
import com.subnexa.app.core.designsystem.SubNexaFab
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.SubNexaTopBar

/** Library home. Phase 1 shows the empty state; project cards arrive in Phase 2. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = { SubNexaTopBar(title = stringResource(R.string.library_title)) },
        floatingActionButton = {
            SubNexaFab(
                icon = SubNexaIcons.Add,
                label = stringResource(R.string.library_open_video),
                onClick = onOpenVideo
            )
        }
    ) { padding ->
        SubNexaEmptyState(
            title = stringResource(R.string.library_empty_title),
            body = stringResource(R.string.library_empty_body),
            actionLabel = stringResource(R.string.library_open_video),
            onAction = onOpenVideo,
            modifier = Modifier.padding(padding)
        )
    }
}
