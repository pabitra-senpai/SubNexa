package com.subnexa.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.rememberNavController
import com.subnexa.app.core.designsystem.SubNexaTheme
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.core.navigation.SubNexaNavHost
import kotlinx.coroutines.launch

/** Root composable: theme, snackbar host, navigation and the SAF entry point. */
@Composable
fun SubNexaApp(modifier: Modifier = Modifier) {
    // Phase 1 uses the dark-first default; Settings is wired in Phase 8.
    SubNexaTheme(mode = ThemeMode.DARK) {
        val context = LocalContext.current
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val navController = rememberNavController()
        val selectedMessage = stringResource(R.string.video_selected)

        val openVideoLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            persistReadPermission(context, uri)
            val name = displayName(context, uri)
            scope.launch { snackbarHostState.showSnackbar(selectedMessage.format(name)) }
        }

        Scaffold(
            modifier = modifier,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            SubNexaNavHost(
                navController = navController,
                modifier = Modifier.padding(padding),
                onOpenVideo = { openVideoLauncher.launch(arrayOf("video/*")) }
            )
        }
    }
}

/** Keeps SAF access alive across restarts when the provider allows it. */
private fun persistReadPermission(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    } catch (_: SecurityException) {
        // Some providers do not support persisted grants; the relink flow
        // (Phase 2) handles a later loss of access.
    }
}

/** Reads a display name through OpenableColumns; never exposes the raw path. */
private fun displayName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) {
                val value = it.getString(index)
                if (!value.isNullOrBlank()) return value
            }
        }
    }
    return uri.lastPathSegment ?: "video"
}
