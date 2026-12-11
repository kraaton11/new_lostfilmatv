package com.kraat.lostfilmnewtv.navigation

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kraat.lostfilmnewtv.di.AppGraphEntryPoint
import com.kraat.lostfilmnewtv.ui.auth.AuthScreen
import com.kraat.lostfilmnewtv.ui.auth.AuthUiState
import com.kraat.lostfilmnewtv.ui.auth.AuthViewModel
import com.kraat.lostfilmnewtv.ui.details.DetailsRoute
import com.kraat.lostfilmnewtv.ui.guide.SeriesGuideRoute
import com.kraat.lostfilmnewtv.ui.history.HistoryRoute
import com.kraat.lostfilmnewtv.ui.home.HomeActions
import com.kraat.lostfilmnewtv.ui.home.HomeScreen
import com.kraat.lostfilmnewtv.ui.home.HomeScreenServices
import com.kraat.lostfilmnewtv.ui.home.HomeViewModel
import com.kraat.lostfilmnewtv.ui.home.NavItem
import com.kraat.lostfilmnewtv.ui.overview.MovieOverviewRoute
import com.kraat.lostfilmnewtv.ui.overview.SeriesOverviewRoute
import com.kraat.lostfilmnewtv.ui.schedule.ScheduleRoute
import com.kraat.lostfilmnewtv.ui.search.SearchRoute
import com.kraat.lostfilmnewtv.ui.settings.SettingsRoute
import com.kraat.lostfilmnewtv.ui.settings.SettingsViewModel
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val HOME_WATCHED_DETAILS_URL_KEY = "home.watched_details_url"
private const val HOME_WATCHED_CHANGED_STATE_KEY = "home.watched_changed_state"
private const val HOME_FAVORITE_CHANGED_DETAILS_URL_KEY = "home.favorite_changed_details_url"
private const val HOME_FAVORITE_CHANGED_STATE_KEY = "home.favorite_changed_state"

@Composable
fun AppNavGraph(initialDetailsUrl: String? = null) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val appContext = context.applicationContext
    val appGraphEntryPoint = remember(appContext) {
        EntryPointAccessors.fromApplication(appContext, AppGraphEntryPoint::class.java)
    }

    // AuthViewModel scoped to the NavHost — один экземпляр на весь граф
    val authViewModel: AuthViewModel = hiltViewModel()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthenticated = authState is AuthUiState.Authenticated

    LaunchedEffect(initialDetailsUrl) {
        initialDetailsUrl?.takeIf { it.isNotBlank() }?.let { url ->
            navController.navigate(AppDestination.Details.createRoute(url)) {
                launchSingleTop = true
            }
        }
    }

    NavHost(navController = navController, startDestination = AppDestination.Home.route) {
        // ── Home ──────────────────────────────────────────────────────────────
        composable(AppDestination.Home.route) { backStackEntry ->
            val homeViewModel: HomeViewModel = hiltViewModel()
            val state by homeViewModel.uiState.collectAsStateWithLifecycle()
            val savedAppUpdate by homeViewModel.savedAppUpdate.collectAsStateWithLifecycle()
            val selectedNavItem by homeViewModel.selectedNavItem.collectAsStateWithLifecycle()
            var updateInstallJob by remember { mutableStateOf<Job?>(null) }
            var isUpdateDownloading by remember { mutableStateOf(false) }
            var updateDownloadProgress by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(Unit) {
                homeViewModel.onNavItemSelected(NavItem.HOME)
            }

            val watchedDetailsUrl by backStackEntry.savedStateHandle
                .getStateFlow<String?>(HOME_WATCHED_DETAILS_URL_KEY, null)
                .collectAsStateWithLifecycle()
            val watchedChangedState by backStackEntry.savedStateHandle
                .getStateFlow<Boolean?>(HOME_WATCHED_CHANGED_STATE_KEY, null)
                .collectAsStateWithLifecycle()
            val favoriteChangedDetailsUrl by backStackEntry.savedStateHandle
                .getStateFlow<String?>(HOME_FAVORITE_CHANGED_DETAILS_URL_KEY, null)
                .collectAsStateWithLifecycle()
            val favoriteChangedState by backStackEntry.savedStateHandle
                .getStateFlow<Boolean?>(HOME_FAVORITE_CHANGED_STATE_KEY, null)
                .collectAsStateWithLifecycle()

            LaunchedEffect(Unit) { homeViewModel.onStart() }
            var previousAuthState by remember { mutableStateOf(isAuthenticated) }
            LaunchedEffect(isAuthenticated) {
                if (isAuthenticated != previousAuthState) {
                    previousAuthState = isAuthenticated
                    homeViewModel.onFavoriteContentInvalidated()
                }
            }

            LaunchedEffect(watchedDetailsUrl, watchedChangedState) {
                val url = watchedDetailsUrl
                val isWatched = watchedChangedState
                if (url != null && isWatched != null) {
                    homeViewModel.onItemWatchedStateChanged(url, isWatched)
                    backStackEntry.savedStateHandle[HOME_WATCHED_DETAILS_URL_KEY] = null
                    backStackEntry.savedStateHandle[HOME_WATCHED_CHANGED_STATE_KEY] = null
                }
            }
            LaunchedEffect(favoriteChangedDetailsUrl, favoriteChangedState) {
                val url = favoriteChangedDetailsUrl
                val isFav = favoriteChangedState
                if (url != null && isFav != null) {
                    homeViewModel.onFavoriteStateChanged(url, isFav)
                    backStackEntry.savedStateHandle[HOME_FAVORITE_CHANGED_DETAILS_URL_KEY] = null
                    backStackEntry.savedStateHandle[HOME_FAVORITE_CHANGED_STATE_KEY] = null
                }
            }

            HomeScreen(
                state = state,
                services = HomeScreenServices(
                    isAuthenticated = isAuthenticated,
                    focusStateFlow = homeViewModel.focusState,
                    selectedNavItem = selectedNavItem,
                ),
                actions = HomeActions(
                    onItemFocused = homeViewModel::onItemFocused,
                    loadReleasePreview = homeViewModel::loadReleasePreview,
                    onModeSelected = homeViewModel::onModeSelected,
                    onCatalogSortSelected = homeViewModel::onCatalogSortSelected,
                    onReleaseFilterSelected = homeViewModel::onReleaseFilterSelected,
                    onFavoriteSeriesSelected = homeViewModel::onFavoriteSeriesSelected,
                    onSeriesStatusSelected = homeViewModel::onSeriesStatusSelected,
                    onOpenDetails = { url ->
                        navController.navigate(AppDestination.Details.createRoute(url))
                    },
                    onOpenSeriesOverview = { url ->
                        navController.navigate(AppDestination.SeriesOverview.createRoute(url))
                    },
                    onOpenSeriesGuide = { url ->
                        navController.navigate(AppDestination.SeriesGuide.createRoute(url))
                    },
                    onEndReached = homeViewModel::onEndReached,
                    onRetry = homeViewModel::onRetry,
                    onPagingRetry = homeViewModel::onPagingRetry,
                    onResume = homeViewModel::onResume,
                    onNavItemSelected = homeViewModel::onNavItemSelected,
                    onNavItemLongClick = { navItem ->
                        when (navItem) {
                            NavItem.SEARCH -> navController.navigate(AppDestination.Search.route)
                            NavItem.SCHEDULE -> navController.navigate(
                                AppDestination.Schedule.route,
                            )
                            NavItem.HISTORY -> navController.navigate(AppDestination.History.route)
                            NavItem.SETTINGS -> navController.navigate(
                                AppDestination.Settings.createRoute(),
                            )
                            else -> Unit
                        }
                    },
                    onAuthClick = {
                        if (isAuthenticated) {
                            authViewModel.logout()
                        } else {
                            navController.navigate(AppDestination.Auth.createRoute())
                        }
                    },
                    onSearchClick = { navController.navigate(AppDestination.Search.route) },
                    onHistoryClick = { navController.navigate(AppDestination.History.route) },
                    onScheduleClick = { navController.navigate(AppDestination.Schedule.route) },
                    onSettingsClick = {
                        navController.navigate(AppDestination.Settings.createRoute())
                    },
                    onHomeMenuLabelsVisibilitySelected = homeViewModel::onHomeMenuLabelsVisibilityChanged,
                    onUpdateClick = {
                        if (savedAppUpdate != null && updateInstallJob?.isActive != true) {
                            updateInstallJob = scope.launch {
                                try {
                                    val result = appGraphEntryPoint.appUpdateCoordinator().refreshSavedUpdateState()
                                    val apkUrl = when (result) {
                                        is AppUpdateRefreshResult.UpdateSaved -> result.savedUpdate.apkUrl
                                        is AppUpdateRefreshResult.UpToDate -> return@launch
                                        is AppUpdateRefreshResult.FailedKeptPrevious -> {
                                            Toast.makeText(
                                                context,
                                                result.message,
                                                Toast.LENGTH_LONG,
                                            ).show()
                                            return@launch
                                        }
                                        is AppUpdateRefreshResult.FailedEmpty -> {
                                            Toast.makeText(
                                                context,
                                                result.message,
                                                Toast.LENGTH_LONG,
                                            ).show()
                                            return@launch
                                        }
                                    }
                                    appGraphEntryPoint.releaseApkLauncher().launch(
                                        apkUrl = apkUrl,
                                        onDownloadingChange = { isDownloading ->
                                            isUpdateDownloading = isDownloading
                                            if (isDownloading) {
                                                updateDownloadProgress = null
                                            }
                                        },
                                        onDownloadProgress = { progress ->
                                            updateDownloadProgress = progress
                                        },
                                    )
                                } finally {
                                    isUpdateDownloading = false
                                    updateDownloadProgress = null
                                    updateInstallJob = null
                                }
                            }
                        }
                    },
                ),
                savedAppUpdate = savedAppUpdate,
                isUpdateDownloading = isUpdateDownloading,
                updateDownloadProgress = updateDownloadProgress,
            )
        }

        // ── Details ───────────────────────────────────────────────────────────
        composable(
            route = AppDestination.Details.route,
            arguments = listOf(
                navArgument(AppDestination.Details.DETAILS_URL_ARG) { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val detailsUrl = Uri.decode(
                backStackEntry.arguments?.getString(
                    AppDestination.Details.DETAILS_URL_ARG,
                ).orEmpty(),
            )
            DetailsRoute(
                detailsUrl = detailsUrl,
                preferredPlaybackQuality =
                appGraphEntryPoint.playbackPreferencesStore().readDefaultQuality(),
                watchedMarkingMode =
                appGraphEntryPoint.playbackPreferencesStore().readWatchedMarkingMode(),
                actionHandler = appGraphEntryPoint.torrServeActionHandler(),
                linkBuilder = appGraphEntryPoint.torrServeLinkBuilder(),
                onWatchedStateChanged = { url, isWatched ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(
                        HOME_WATCHED_DETAILS_URL_KEY,
                        url,
                    )
                    navController.previousBackStackEntry?.savedStateHandle?.set(
                        HOME_WATCHED_CHANGED_STATE_KEY,
                        isWatched,
                    )
                },
                onFavoriteContentChanged = { url, isFav ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(
                        HOME_FAVORITE_CHANGED_DETAILS_URL_KEY,
                        url,
                    )
                    navController.previousBackStackEntry?.savedStateHandle?.set(
                        HOME_FAVORITE_CHANGED_STATE_KEY,
                        isFav,
                    )
                },
                onOpenMovieOverview = { url ->
                    navController.navigate(AppDestination.MovieOverview.createRoute(url))
                },
                onOpenSeriesOverview = { url ->
                    navController.navigate(AppDestination.SeriesOverview.createRoute(url))
                },
                onOpenSeriesGuide = { url ->
                    navController.navigate(AppDestination.SeriesGuide.createRoute(url))
                },
                onAuthClick = {
                    navController.navigate(AppDestination.Auth.createRoute(autoStart = true))
                },
                onChannelContentChanged = appGraphEntryPoint.homeChannelSyncManager()::syncNow,
            )
        }

        // ── Series Overview ───────────────────────────────────────────────────
        composable(
            route = AppDestination.SeriesOverview.route,
            arguments = listOf(
                navArgument(AppDestination.SeriesOverview.DETAILS_URL_ARG) {
                    type = NavType.StringType
                },
            ),
        ) {
            SeriesOverviewRoute()
        }

        // ── Movie Overview ───────────────────────────────────────────────────
        composable(
            route = AppDestination.MovieOverview.route,
            arguments = listOf(
                navArgument(AppDestination.MovieOverview.DETAILS_URL_ARG) {
                    type = NavType.StringType
                },
            ),
        ) {
            MovieOverviewRoute()
        }

        // ── Series Guide ──────────────────────────────────────────────────────
        composable(
            route = AppDestination.SeriesGuide.route,
            arguments = listOf(
                navArgument(AppDestination.SeriesGuide.DETAILS_URL_ARG) {
                    type = NavType.StringType
                },
            ),
        ) {
            SeriesGuideRoute(
                onOpenDetails = { url ->
                    navController.navigate(AppDestination.Details.createRoute(url))
                },
            )
        }

        // ── Search ───────────────────────────────────────────────────────────
        composable(AppDestination.Search.route) {
            SearchRoute(
                onOpenItem = { item ->
                    when (item.kind) {
                        com.kraat.lostfilmnewtv.data.model.ReleaseKind.SERIES -> {
                            navController.navigate(
                                AppDestination.SeriesGuide.createRoute(item.targetUrl),
                            )
                        }
                        com.kraat.lostfilmnewtv.data.model.ReleaseKind.MOVIE -> {
                            navController.navigate(
                                AppDestination.Details.createRoute(item.targetUrl),
                            )
                        }
                    }
                },
            )
        }

        composable(AppDestination.History.route) {
            HistoryRoute(
                isAuthenticated = isAuthenticated,
                onSignIn = {
                    navController.navigate(AppDestination.Auth.createRoute(autoStart = true))
                },
                onOpenSeries = { url ->
                    navController.navigate(AppDestination.SeriesGuide.createRoute(url))
                },
            )
        }

        // ── Schedule ─────────────────────────────────────────────────────────
        composable(AppDestination.Schedule.route) {
            ScheduleRoute(
                onOpenItem = { item ->
                    when (item.kind) {
                        com.kraat.lostfilmnewtv.data.model.ReleaseKind.SERIES -> {
                            navController.navigate(
                                AppDestination.SeriesGuide.createRoute(item.targetUrl),
                            )
                        }
                        com.kraat.lostfilmnewtv.data.model.ReleaseKind.MOVIE -> {
                            navController.navigate(
                                AppDestination.Details.createRoute(item.targetUrl),
                            )
                        }
                    }
                },
            )
        }

        // ── Settings ──────────────────────────────────────────────────────────
        composable(
            route = AppDestination.Settings.route,
            arguments = listOf(
                navArgument("section") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val sectionArg = backStackEntry.arguments?.getString("section")
            val homeBackStack = remember(backStackEntry) {
                runCatching {
                    navController.getBackStackEntry(AppDestination.Home.route)
                }.getOrNull()
            }
            val homeViewModel: HomeViewModel? = homeBackStack?.let { hiltViewModel(it) }
            val settingsViewModel: SettingsViewModel = hiltViewModel()

            LaunchedEffect(settingsViewModel, homeViewModel) {
                if (homeViewModel == null) return@LaunchedEffect
                settingsViewModel.railVisibilityEvents.collect { isVisible ->
                    homeViewModel.onFavoritesRailVisibilityChanged(isVisible)
                }
            }
            LaunchedEffect(settingsViewModel, homeViewModel) {
                if (homeViewModel == null) return@LaunchedEffect
                settingsViewModel.homeMenuLabelsVisibilityEvents.collect { isVisible ->
                    homeViewModel.onHomeMenuLabelsVisibilityChanged(isVisible)
                }
            }
            LaunchedEffect(settingsViewModel, homeViewModel) {
                if (homeViewModel == null) return@LaunchedEffect
                settingsViewModel.homeModeVisibilityEvents.collect { (mode, isVisible) ->
                    homeViewModel.onHomeModeVisibilityChanged(mode, isVisible)
                }
            }

            SettingsRoute(
                viewModel = settingsViewModel,
                initialSection = sectionArg,
                isAuthenticated = isAuthenticated,
                onNavigateBack = { navController.popBackStack() },
                onAuthClick = {
                    if (isAuthenticated) {
                        authViewModel.logout()
                    } else {
                        navController.navigate(AppDestination.Auth.createRoute())
                    }
                },
            )
        }

        // ── Auth ──────────────────────────────────────────────────────────────
        composable(
            route = AppDestination.Auth.route,
            arguments = listOf(
                navArgument(AppDestination.Auth.AUTO_START_ARG) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { backStackEntry ->
            val autoStart =
                backStackEntry.arguments?.getBoolean(AppDestination.Auth.AUTO_START_ARG) ?: false
            AuthScreen(
                viewModel = authViewModel,
                autoStart = autoStart,
                onAuthComplete = { navController.popBackStack() },
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
