package com.kraat.lostfilmnewtv.navigation

import android.content.Context
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kraat.lostfilmnewtv.di.AppGraphEntryPoint
import com.kraat.lostfilmnewtv.ui.auth.AuthScreen
import com.kraat.lostfilmnewtv.ui.auth.AuthViewModel
import com.kraat.lostfilmnewtv.ui.components.TvErrorEvent
import com.kraat.lostfilmnewtv.ui.components.TvTransientError
import com.kraat.lostfilmnewtv.ui.details.DetailsRoute
import com.kraat.lostfilmnewtv.ui.details.DetailsViewModel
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
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding
import com.kraat.lostfilmnewtv.updates.AppUpdateRefreshResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val SETTINGS_ENTER_DURATION_MS = 150
private const val HOME_FAVORITE_CHANGED_DETAILS_URL_KEY = "home.favorite_changed_details_url"
private const val HOME_FAVORITE_CHANGED_STATE_KEY = "home.favorite_changed_state"

internal fun NavGraphBuilder.homeGraph(
    context: Context,
    navController: NavController,
    appGraphEntryPoint: AppGraphEntryPoint,
    authViewModel: AuthViewModel,
    isAuthenticated: Boolean,
) {
    // ── Home ──────────────────────────────────────────────────────────────
    composable(
        route = AppDestination.Home.route,
        exitTransition = {
            if (targetState.destination.route == AppDestination.Settings.route) {
                fadeOut(tween(SETTINGS_ENTER_DURATION_MS))
            } else {
                null
            }
        },
        popExitTransition = { null },
    ) { backStackEntry ->
        val homeViewModel: HomeViewModel = hiltViewModel()
        val state by homeViewModel.uiState.collectAsStateWithLifecycle()
        val savedAppUpdate by homeViewModel.savedAppUpdate.collectAsStateWithLifecycle()
        val selectedNavItem by homeViewModel.selectedNavItem.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        var updateError by remember { mutableStateOf<TvErrorEvent?>(null) }
        var updateInstallJob by remember { mutableStateOf<Job?>(null) }
        var isUpdateDownloading by remember { mutableStateOf(false) }
        var updateDownloadProgress by remember { mutableStateOf<Int?>(null) }

        LaunchedEffect(Unit) {
            homeViewModel.onNavItemSelected(NavItem.HOME)
        }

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
                onCardFocused = homeViewModel::onCardFocused,
                loadReleasePreview = homeViewModel::loadReleasePreview,
                readContinueFilter = homeViewModel::readContinueFilter,
                readContinueAllEpisodes = homeViewModel::readContinueAllEpisodes,
                onContinueOptionsSelected = homeViewModel::onContinueOptionsSelected,
                onContinuingChanged = homeViewModel::onContinuingChanged,
                onModeSelected = homeViewModel::onModeSelected,
                onRailModeSelected = homeViewModel::onRailModeSelected,
                cancelRailSelection = homeViewModel::cancelRailSelection,
                onModeSortSelected = homeViewModel::onCatalogSortSelected,
                onLatestFavoriteEpisodesSelected = homeViewModel::onLatestFavoriteEpisodesSelected,
                onModeFilterSelected = homeViewModel::onReleaseFilterSelected,
                onFavoriteSeriesSelected = homeViewModel::onFavoriteSeriesSelected,
                onSeriesStatusSelected = homeViewModel::onSeriesStatusSelected,
                onOpenDetails = { url ->
                    navController.navigate(AppDestination.Details.createRoute(url))
                },
                onOpenSeriesOverview = { url ->
                    navController.navigate(AppDestination.SeriesOverview.createRoute(url))
                },
                onSeriesFocus = homeViewModel::onSeriesFocus,
                onOpenSeries = { url ->
                    homeViewModel.onSeriesOpening(url)
                    val item = state.modeData(state.selectedMode).items.firstOrNull {
                        it.detailsUrl == url
                    }
                    navController.navigate(
                        AppDestination.Details.createSeriesRoute(
                            url,
                            item?.titleRu.orEmpty(),
                            item?.posterUrl.orEmpty(),
                        ),
                    )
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
                        navController.navigate(AppDestination.Auth.route)
                    }
                },
                onSearchClick = { navController.navigate(AppDestination.Search.route) },
                onHistoryClick = { navController.navigate(AppDestination.History.route) },
                onScheduleClick = { navController.navigate(AppDestination.Schedule.route) },
                onSettingsClick = {
                    navController.navigate(AppDestination.Settings.createRoute())
                },
                onHomeMenuLabelsVisibilitySelected =
                homeViewModel::onHomeMenuLabelsVisibilityChanged,
                onUpdateClick = {
                    if (savedAppUpdate != null && updateInstallJob?.isActive != true) {
                        updateError = null
                        updateInstallJob = scope.launch {
                            try {
                                val result =
                                    appGraphEntryPoint.appUpdateCoordinator()
                                        .refreshSavedUpdateState()
                                if (result !is AppUpdateRefreshResult.UpdateSaved) {
                                    updateError = result.updateError()
                                    return@launch
                                }
                                val apkUrl = result.savedUpdate.apkUrl
                                val outcome = appGraphEntryPoint.releaseApkLauncher().launch(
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
                                updateError = outcome.launchError(context)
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
        Box(Modifier.fillMaxSize().padding(ScreenPadding), contentAlignment = Alignment.TopEnd) {
            TvTransientError(updateError) { updateError = null }
        }
    }
}

private val detailsArguments = listOf(
    navArgument(AppDestination.Details.DETAILS_URL_ARG) { type = NavType.StringType },
    navArgument(AppDestination.Details.SERIES_TITLE) {
        type = NavType.StringType
        nullable = true
    },
    navArgument(AppDestination.Details.SERIES_POSTER) {
        type = NavType.StringType
        nullable = true
    },
)

internal fun NavGraphBuilder.detailsGraph(
    navController: NavController,
    appGraphEntryPoint: AppGraphEntryPoint,
) {
    // ── Details ───────────────────────────────────────────────────────────
    composable(
        route = AppDestination.Details.route,
        arguments = detailsArguments,
    ) { backStackEntry ->
        val detailsUrl = Uri.decode(
            backStackEntry.arguments?.getString(
                AppDestination.Details.DETAILS_URL_ARG,
            ).orEmpty(),
        )
        val viewModel: DetailsViewModel = hiltViewModel()
        val fallback by viewModel.guideFallback.collectAsStateWithLifecycle()
        LaunchedEffect(fallback) {
            fallback?.let { url ->
                navController.navigate(AppDestination.SeriesGuide.createRoute(url)) {
                    popUpTo(backStackEntry.destination.id) { inclusive = true }
                }
            }
        }
        DetailsRoute(
            useVimuIntegration = true,
            viewModel = viewModel,
            detailsUrl = detailsUrl,
            preferredPlaybackQuality =
            appGraphEntryPoint.playbackPreferencesStore().readDefaultQuality(),
            watchedMarkingMode =
            appGraphEntryPoint.playbackPreferencesStore().readWatchedMarkingMode(),
            actionHandler = appGraphEntryPoint.torrServeActionHandler(),
            linkBuilder = appGraphEntryPoint.torrServeLinkBuilder(),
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
                navController.navigate(AppDestination.Auth.route)
            },
            onChannelContentChanged = appGraphEntryPoint.homeChannelSyncManager()::syncNow,
        )
    }
}

internal fun NavGraphBuilder.seriesOverviewGraph() {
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
}

internal fun NavGraphBuilder.movieOverviewGraph() {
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
}

internal fun NavGraphBuilder.seriesGuideGraph(navController: NavController) {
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
}

internal fun NavGraphBuilder.searchGraph(navController: NavController) {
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
}

internal fun NavGraphBuilder.historyGraph(isAuthenticated: Boolean, navController: NavController) {
    composable(AppDestination.History.route) {
        HistoryRoute(
            isAuthenticated = isAuthenticated,
            onSignIn = {
                navController.navigate(AppDestination.Auth.route)
            },
            onOpenSeries = { url ->
                navController.navigate(AppDestination.SeriesGuide.createRoute(url))
            },
        )
    }
}

internal fun NavGraphBuilder.scheduleGraph(navController: NavController) {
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
}

internal fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    authViewModel: AuthViewModel,
    isAuthenticated: Boolean,
) {
    // ── Settings ──────────────────────────────────────────────────────────
    composable(
        route = AppDestination.Settings.route,
        enterTransition = {
            if (initialState.destination.route == AppDestination.Home.route) {
                fadeIn(tween(SETTINGS_ENTER_DURATION_MS))
            } else {
                null
            }
        },
        popEnterTransition = { null },
        arguments = settingsArguments,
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
                    navController.navigate(AppDestination.Auth.route)
                }
            },
        )
    }
}

internal fun NavGraphBuilder.authGraph(
    navController: NavController,
    authViewModel: AuthViewModel,
) {
    // ── Auth ──────────────────────────────────────────────────────────────
    composable(AppDestination.Auth.route) {
        AuthScreen(
            viewModel = authViewModel,
            onAuthComplete = { navController.popBackStack() },
            onNavigateBack = { navController.popBackStack() },
        )
    }
}

private val settingsArguments = listOf(
    navArgument("section") {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    },
)
