package com.subnexa.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.subnexa.app.feature.editor.EditorScreen
import com.subnexa.app.feature.library.LibraryScreen

/** Destinations owned by the app. */
object AppRoute {
    const val LIBRARY = "library"
    const val EDITOR_PATTERN = "editor/{projectId}"

    /** Route for one project's editor. */
    fun editor(projectId: Long): String = "editor/$projectId"
}

/** The single navigation graph. */
@Composable
fun SubNexaNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    onOpenProject: (Long) -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = AppRoute.LIBRARY,
        modifier = modifier
    ) {
        composable(AppRoute.LIBRARY) {
            LibraryScreen(onOpenProject = onOpenProject)
        }
        composable(AppRoute.EDITOR_PATTERN) { entry ->
            EditorScreen(
                projectId = entry.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
