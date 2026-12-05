package com.subnexa.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.subnexa.app.feature.library.LibraryScreen

/** Destinations owned by the app. New screens are added here in later phases. */
object AppRoute {
    const val LIBRARY = "library"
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
    }
}
