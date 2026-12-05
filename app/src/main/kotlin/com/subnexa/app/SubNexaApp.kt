package com.subnexa.app

import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.subnexa.app.core.designsystem.SubNexaTheme
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.core.navigation.SubNexaNavHost
import com.subnexa.app.feature.library.FirstRunOverlay
import com.subnexa.app.feature.library.FirstRunViewModel
import kotlinx.coroutines.launch

/** Root composable: theme, snackbar host, navigation and the first-run guide. */
@Composable
fun SubNexaApp(modifier: Modifier = Modifier) {
    // Phase 1/2 use the dark-first default; Settings is wired in Phase 8.
    SubNexaTheme(mode = ThemeMode.DARK) {
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val navController = rememberNavController()
        val editorPending = stringResource(R.string.phase_editor_pending)

        val firstRun: FirstRunViewModel = hiltViewModel()
        val firstRunDone by firstRun.done.collectAsStateWithLifecycle()

        Scaffold(
            modifier = modifier,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            SubNexaNavHost(
                navController = navController,
                modifier = Modifier.padding(padding),
                onOpenProject = { scope.launch { snackbarHostState.showSnackbar(editorPending) } }
            )
        }

        if (!firstRunDone) {
            FirstRunOverlay(onDone = firstRun::complete)
        }
    }
}
