package com.kraat.lostfilmnewtv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.kraat.lostfilmnewtv.R
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.kraat.lostfilmnewtv.di.AppGraphEntryPoint
import com.kraat.lostfilmnewtv.ui.auth.AuthUiState
import com.kraat.lostfilmnewtv.ui.auth.AuthViewModel
import dagger.hilt.android.EntryPointAccessors

@Composable
fun AppNavGraph(initialDetailsUrl: String? = null, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val appContext = context.applicationContext
    val appGraphEntryPoint = remember(appContext) {
        EntryPointAccessors.fromApplication(appContext, AppGraphEntryPoint::class.java)
    }

    // AuthViewModel scoped to the NavHost — один экземпляр на весь граф
    val authViewModel: AuthViewModel = hiltViewModel()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthenticated = authState is AuthUiState.Authenticated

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
        Image(
            painter = painterResource(R.drawable.launch_wordmark),
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
                .background(colorResource(R.color.launch_background)),
            contentScale = ContentScale.None,
        )
    } else {
        NavHost(navController = navController, startDestination = AppDestination.Home.route) {
            homeGraph(context, navController, appGraphEntryPoint, authViewModel, isAuthenticated)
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
