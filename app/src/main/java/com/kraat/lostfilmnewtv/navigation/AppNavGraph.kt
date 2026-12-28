package com.kraat.lostfilmnewtv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.kraat.lostfilmnewtv.di.AppGraphEntryPoint
import com.kraat.lostfilmnewtv.ui.auth.AuthUiState
import com.kraat.lostfilmnewtv.ui.auth.AuthViewModel
import com.kraat.lostfilmnewtv.ui.components.StartupSplashScreen
import dagger.hilt.android.EntryPointAccessors

@Composable
fun AppNavGraph(initialDetailsUrl: String? = null, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val appGraphEntryPoint = remember(appContext) {
        EntryPointAccessors.fromApplication(appContext, AppGraphEntryPoint::class.java)
    }

    // AuthViewModel scoped to the NavHost — один экземпляр на весь граф
    val authViewModel: AuthViewModel = hiltViewModel()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthenticated = authState is AuthUiState.Authenticated

    val favorites = appGraphEntryPoint.favoritesRepository()
    val revision by favorites.sessionChanges.collectAsStateWithLifecycle(favorites.sessionRevision)

    // Drop the old back stack, saved results and screen ViewModels together.
    // AuthViewModel stays with the activity until the login/logout action completes.
    key(revision) {
        val owner = rememberViewModelStoreOwner()
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
            val navController = rememberNavController()
            LaunchedEffect(initialDetailsUrl, authState) {
                if (authState == AuthUiState.Checking) return@LaunchedEffect
                initialDetailsUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    navController.navigate(AppDestination.Details.createRoute(url)) {
                        launchSingleTop = true
                    }
                    onOpened()
                }
            }

            if (authState == AuthUiState.Checking) {
                StartupSplashScreen()
            } else {
                NavHost(
                    navController = navController,
                    startDestination = AppDestination.Home.route,
                ) {
                    homeGraph(
                        context,
                        navController,
                        appGraphEntryPoint,
                        authViewModel,
                        isAuthenticated,
                    )
                    detailsGraph(navController, appGraphEntryPoint)
                    seriesOverviewGraph()
                    movieOverviewGraph()
                    seriesGuideGraph(navController)
                    searchGraph(navController)
                    historyGraph(isAuthenticated, navController)
                    scheduleGraph(navController)
                    settingsGraph(navController, authViewModel, isAuthenticated)
                    authGraph(navController, authViewModel)
                }
            }
        }
    }
}
