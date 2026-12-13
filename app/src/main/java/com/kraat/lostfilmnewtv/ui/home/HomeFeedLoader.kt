package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.PageState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Загрузка ленты «новые» (первая страница через observePage и пагинация).
 * Вынесено из HomeViewModel без изменения поведения: состояние по-прежнему
 * живёт в VM, лоадер только запускает корутины и применяет результат.
 */
internal class HomeFeedLoader(
    private val repository: com.kraat.lostfilmnewtv.data.repository.LostFilmRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uiState: MutableStateFlow<HomeUiState>,
    private val resolveSelection: (HomeUiState) -> HomeUiState,
    private val homeChannelSyncManager: com.kraat.lostfilmnewtv.tvchannel.HomeChannelSyncManager,
    private val onFreshAllNewContent: () -> Unit,
    private val continueFilteredFeed: (Int) -> Unit,
) {
    private var loadJob: Job? = null

    internal fun isActive(): Boolean = loadJob?.isActive == true

    internal fun loadPage(pageNumber: Int, isPagingRequest: Boolean) {
        if (pageNumber == 1 && !isPagingRequest) {
            observeAllNewPage()
            return
        }
        collectNextPage(pageNumber, isPagingRequest)
    }

    internal fun observeAllNewPage() {
        loadJob?.cancel()
        uiState.update { state ->
            state.copy(
                isInitialLoading = true,
                fullScreenErrorMessage = null,
            ).updateMode(HomeFeedMode.AllNew) { md ->
                md.copy(
                    isPaging = false,
                    pagingErrorMessage = null,
                    contentState = HomeModeContentState.Loading,
                )
            }
        }
        loadJob = scope.launch(ioDispatcher) {
            var hadCacheEmission = false
            var sawFreshContent = false
            repository.observePage(1)
                .onCompletion { cause ->
                    // Синхронизируем канал после сохранения свежей страницы в Room.
                    // Отдельная корутина позволяет коллектору завершиться сразу.
                    //
                    // Отмену пропускаем. Сбор первой страницы отменяют пагинация
                    // и повторная загрузка страницы 1 из onResume/onRetry, а сам
                    // ViewModel — при очистке; во всех случаях лента недогружена,
                    // поэтому публиковать её в канал рано, а syncNow идемпотентен
                    // и отработает при следующей успешной загрузке.
                    if (cause == null && sawFreshContent) {
                        scope.launch(ioDispatcher) {
                            homeChannelSyncManager.syncNow()
                        }
                    }
                }
                .collect { result ->
                    when (result) {
                        is PageState.Content -> {
                            val isStale = result.isStale
                            uiState.update { state ->
                                state.copy(
                                    isInitialLoading = false,
                                    fullScreenErrorMessage = null,
                                ).updateMode(HomeFeedMode.AllNew) { md ->
                                    md.copy(
                                        items = result.items,
                                        isPaging = false,
                                        pagingErrorMessage = result.pagingErrorMessage,
                                        nextPage = result.pageNumber + 1,
                                        hasNextPage = result.hasNextPage,
                                        contentState = HomeModeContentState.Content(
                                            result.items,
                                        ),
                                    )
                                }.let(resolveSelection)
                            }
                            when {
                                isStale -> hadCacheEmission = true
                                // sawFreshContent отмечает приход свежей страницы
                                // (isStale = false) — только тогда канал
                                // синхронизируется, как и до прогрессивной ленты.
                                // Свежий кэш попадает сюда тоже (в observePage
                                // isStale = !cacheFresh), и там это оправдано;
                                // stale-эмиссия и ошибка — нет.
                                // lastAllNewRefreshAt — про гейт onResume, не про канал.
                                else -> if (!sawFreshContent) {
                                    sawFreshContent = true
                                    onFreshAllNewContent()
                                }
                            }
                        }
                        is PageState.Error -> {
                            if (hadCacheEmission) {
                                uiState.update { state ->
                                    state.copy(
                                        isInitialLoading = false,
                                    ).updateMode(HomeFeedMode.AllNew) { md ->
                                        md.copy(
                                            isPaging = false,
                                            pagingErrorMessage = result.message,
                                        )
                                    }.let(resolveSelection)
                                }
                            } else {
                                uiState.update { state ->
                                    state.copy(
                                        isInitialLoading = false,
                                        fullScreenErrorMessage = result.message,
                                    ).updateMode(HomeFeedMode.AllNew) { md ->
                                        md.copy(
                                            isPaging = false,
                                            pagingErrorMessage = null,
                                            contentState = HomeModeContentState.Error(
                                                result.message,
                                            ),
                                        )
                                    }.let(resolveSelection)
                                }
                            }
                        }
                    }
                }
            continueFilteredFeed(0)
        }
    }

    internal fun collectNextPage(pageNumber: Int, isPagingRequest: Boolean) {
        // Поздний ответ предыдущей загрузки может перезаписать уже применённую страницу.
        val initialState = uiState.value
        val startingFilter = initialState.newReleaseFilter
        val startingVisibleCount = initialState.visibleNewItems.size
        loadJob?.cancel()
        uiState.update { state ->
            state.copy(
                isInitialLoading = !isPagingRequest,
                fullScreenErrorMessage = if (isPagingRequest) {
                    state.fullScreenErrorMessage
                } else {
                    null
                },
            ).updateMode(HomeFeedMode.AllNew) { md ->
                md.copy(
                    isPaging = isPagingRequest,
                    pagingErrorMessage = null,
                    contentState = if (isPagingRequest) {
                        md.contentState
                    } else {
                        HomeModeContentState.Loading
                    },
                )
            }
        }
        loadJob = scope.launch(ioDispatcher) {
            var appliedEmission = false
            try {
                repository.observePage(pageNumber).collect { result ->
                    when (result) {
                        is PageState.Content -> {
                            // Кэш-эмиссия при пагинации — не новые данные: спиннер
                            // должен остаться, пока не придёт свежая страница. Но если
                            // кэш отдаёт pagingErrorMessage, эмиссию применять нужно —
                            // иначе пользователь теряет сообщение и кнопку повтора.
                            if (result.isStale && result.pagingErrorMessage == null) return@collect
                            appliedEmission = true
                            val updatedItems = result.items
                            uiState.update { state ->
                                state.copy(
                                    isInitialLoading = false,
                                    fullScreenErrorMessage = null,
                                ).updateMode(HomeFeedMode.AllNew) { md ->
                                    md.copy(
                                        items = updatedItems,
                                        isPaging = false,
                                        pagingErrorMessage = result.pagingErrorMessage,
                                        nextPage = result.pageNumber + 1,
                                        hasNextPage = result.hasNextPage,
                                        contentState = HomeModeContentState.Content(updatedItems),
                                    )
                                }.let(resolveSelection)
                            }
                            if (!isPagingRequest) {
                                homeChannelSyncManager.syncNow()
                            }
                        }
                        is PageState.Error -> {
                            appliedEmission = true
                            uiState.update { state ->
                                state.copy(
                                    isInitialLoading = false,
                                    fullScreenErrorMessage = result.message,
                                ).updateMode(HomeFeedMode.AllNew) { md ->
                                    md.copy(
                                        isPaging = false,
                                        pagingErrorMessage = null,
                                        contentState = HomeModeContentState.Error(result.message),
                                    )
                                }.let(resolveSelection)
                            }
                        }
                    }
                }
                if (appliedEmission) {
                    val visibleCount = if (uiState.value.newReleaseFilter ==
                        startingFilter
                    ) {
                        startingVisibleCount
                    } else {
                        0
                    }
                    continueFilteredFeed(visibleCount)
                }
            } finally {
                // Страховка для реализаций репозитория, чей observePage завершается
                // после одной cache-эмиссии: эмиссия пропущена, а flow уже закрыт —
                // гасим спиннер, иначе он крутится вечно. Нынешний
                // LostFilmRepositoryImpl так не заканчивает, но полагаться на это
                // нельзя.
                if (!appliedEmission) {
                    uiState.update { state ->
                        state.updateMode(HomeFeedMode.AllNew) { md -> md.copy(isPaging = false) }
                    }
                }
            }
        }
    }
}
