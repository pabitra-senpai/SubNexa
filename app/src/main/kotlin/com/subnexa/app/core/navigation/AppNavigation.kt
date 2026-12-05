package com.subnexa.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.subnexa.app.feature.about.AboutScreen
import com.subnexa.app.feature.editor.EditorScreen
import com.subnexa.app.feature.library.LibraryScreen
import com.subnexa.app.feature.models.ModelsScreen
import com.subnexa.app.feature.settings.SettingsScreen

/** Destinations owned by the app. */
object AppRoute {
    const val LIBRARY = "library"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val EDITOR_PATTERN = "editor/{projectId}"

    /** Route for one project's editor. */
    fun editor(projectId: Long): String = "editor/$projectId"
}

/** The single navigation graph. */
@Composable
fun SubNexaNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    onOpenProject: (Long) -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = AppRoute.LIBRARY,
        modifier = modifier
    ) {
        composable(AppRoute.LIBRARY) {
            LibraryScreen(
                onOpenProject = onOpenProject,
                onOpenModels = onOpenModels,
                onOpenSettings = onOpenSettings
            )
        }
        composable(AppRoute.MODELS) {
            ModelsScreen(onBack = { navController.popBackStack() })
        }
        composable(AppRoute.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenModels = onOpenModels,
                onOpenAbout = { navController.navigate(AppRoute.ABOUT) }
            )
        }
        composable(AppRoute.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
        composable(AppRoute.EDITOR_PATTERN) { entry ->
            EditorScreen(
                projectId = entry.arguments?.getString("projectId")?.toLongOrNull() ?: -1L,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
