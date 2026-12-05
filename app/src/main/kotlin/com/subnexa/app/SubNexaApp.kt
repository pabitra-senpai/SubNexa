package com.subnexa.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.subnexa.app.core.designsystem.SubNexaTheme
import com.subnexa.app.core.navigation.AppRoute
import com.subnexa.app.core.navigation.SubNexaNavHost
import com.subnexa.app.feature.library.FirstRunOverlay
import com.subnexa.app.feature.library.FirstRunViewModel
import com.subnexa.app.feature.update.AppViewModel
import com.subnexa.app.feature.update.UpdateSheet
import com.subnexa.app.feature.update.WhatsNewDialog

/** Root composable: persisted theme, snackbar host, navigation, updater and first-run guide. */
@Composable
fun SubNexaApp(modifier: Modifier = Modifier) {
    val appViewModel: AppViewModel = hiltViewModel()
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()

    SubNexaTheme(mode = themeMode) {
        val snackbarHostState = remember { SnackbarHostState() }
        val navController = rememberNavController()

        val firstRun: FirstRunViewModel = hiltViewModel()
        val firstRunDone by firstRun.done.collectAsStateWithLifecycle()

        Scaffold(
            modifier = modifier,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            SubNexaNavHost(
                navController = navController,
                modifier = Modifier.padding(padding),
                onOpenProject = { id -> navController.navigate(AppRoute.editor(id)) },
                onOpenModels = { navController.navigate(AppRoute.MODELS) },
                onOpenSettings = { navController.navigate(AppRoute.SETTINGS) }
            )
        }

        val updateState by appViewModel.updateState.collectAsStateWithLifecycle()
        val sheetOpen by appViewModel.updateSheetOpen.collectAsStateWithLifecycle()
        if (sheetOpen) {
            UpdateSheet(
                state = updateState,
                onUpdateNow = appViewModel::updateNow,
                onInstall = appViewModel::install,
                onRetry = appViewModel::retry,
                onLater = appViewModel::later,
                onSkip = appViewModel::skip,
                onDismiss = appViewModel::dismissSheet
            )
        }

        val whatsNew by appViewModel.whatsNew.collectAsStateWithLifecycle()
        whatsNew?.let { notes ->
            WhatsNewDialog(whatsNew = notes, onDismiss = appViewModel::dismissWhatsNew)
        }

        if (!firstRunDone) {
            FirstRunOverlay(onDone = firstRun::complete)
        }
    }
}
