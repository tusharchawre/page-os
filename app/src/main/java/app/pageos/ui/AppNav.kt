package app.pageos.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pageos.ui.library.LibraryScreen
import app.pageos.ui.reader.ReaderScreen
import kotlinx.serialization.Serializable

@Serializable object LibraryRoute
@Serializable data class ReaderRoute(val bookId: String)

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = LibraryRoute,
        enterTransition = { fadeIn(tween(180)) },
        exitTransition = { fadeOut(tween(180)) },
    ) {
        composable<LibraryRoute> {
            LibraryScreen(onOpenBook = { nav.navigate(ReaderRoute(it.id)) { launchSingleTop = true } })
        }
        composable<ReaderRoute> {
            // popBackStack to Library (not navigateUp) so a double tap on Back can't pop past it.
            ReaderScreen(onBack = { nav.popBackStack(LibraryRoute, inclusive = false) })
        }
    }
}
