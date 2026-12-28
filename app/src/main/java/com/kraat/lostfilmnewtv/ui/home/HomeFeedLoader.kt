package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.lastOrNull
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
    private val onFreshAllNewContent: (Long?) -> Unit,
    private val focusedKey: () -> String?,
    private val continueFilteredFeed: (Int) -> Unit,
) {
    private val requestLock = Any()
    private var loadJob: Job? = null
    private var pagingPage: Int? = null

    // До свежей страницы пагинация не должна отменять обновление даже при видимых карточках.
    private var pendingFirstPage: Long? = null
    private var deferredEnd: Pair<ReleaseWatchFilter, String>? = null
    private var requestGeneration = 0L

    private fun startRequest(
        page: Int? = null,
        transform: (HomeUiState) -> HomeUiState,
        collect: suspend CoroutineScope.(Long) -> Unit,
    ) {
        val job = synchronized(requestLock) {
            if (page != null && pendingFirstPage != null) {
                // Если фокус останется на последней карточке, нового onFocusChanged не будет.
                deferredEnd = focusedEnd()
                return
            }
            deferredEnd = null
            if (page != null && page == pagingPage && uiState.value.isPaging) return
            val generation = ++requestGeneration
            loadJob?.cancel()
            pagingPage = page
            pendingFirstPage = generation.takeIf { page == null }
            val demand = uiState.demandFor(HomeFeedMode.AllNew)
            uiState.update(transform)
            scope.launch(ioDispatcher + demand, start = CoroutineStart.LAZY) {
                collect(generation)
            }.also { loadJob = it }
        }
        job.start()
    }

    private fun focusedEnd(): Pair<ReleaseWatchFilter, String>? {
        val state = uiState.value
        if (state.selectedMode != HomeFeedMode.AllNew) return null
        val last = state.visibleNewItems.lastOrNull()?.detailsUrl
        return if (last != null && last == focusedKey()) state.newReleaseFilter to last else null
    }

    private fun resumeDeferredPaging(generation: Long) {
        synchronized(requestLock) {
            if (generation != requestGeneration) return
            val end = deferredEnd ?: return
            deferredEnd = null
            val state = uiState.value
            if (state.hasNextPage && state.pagingErrorMessage == null && end == focusedEnd()) {
                collectNextPage(state.nextPage, isPagingRequest = true)
            }
        }
    }

    private fun updateCurrentRequest(generation: Long, transform: (HomeUiState) -> HomeUiState) {
        synchronized(requestLock) {
            if (generation == requestGeneration) uiState.update(transform)
        }
    }

    private fun finishFirstPage(generation: Long) {
        synchronized(requestLock) {
            if (pendingFirstPage == generation) pendingFirstPage = null
        }
    }

    internal fun isActive(): Boolean = synchronized(requestLock) { loadJob?.isActive == true }

    internal fun loadPage(pageNumber: Int, isPagingRequest: Boolean) {
        if (pageNumber == 1 && !isPagingRequest) {
            observeAllNewPage()
            return
        }
        collectNextPage(pageNumber, isPagingRequest)
    }

    // При обновлении не сбрасываем фокус на первую карточку, пока проверяем
    // уже открытые страницы и соседнюю, куда могла сместиться выбранная серия.
    private suspend fun restoreFocusedPage(first: PageState.Content): PageState.Content {
        val state = uiState.value
        val key = if (state.selectedMode == HomeFeedMode.AllNew) focusedKey() else null
        val selected = key?.let {
            state.visibleNewItems.firstOrNull { item -> item.detailsUrl == it }
        }
        if (selected == null || (selected.pageNumber == 1 && first.samePrefix(state))) return first
        var page = first
        while (page.canSearchThrough(selected.pageNumber) &&
            page.items.none { it.detailsUrl == key } &&
            focusedKey() == key
        ) {
            val next = page.pageNumber + 1
            val result = repository.observePage(next).lastOrNull()
            if (result is PageState.Content && result.isCompletePage(next)) {
                page = result
            } else {
                page = page.afterFailedPaging(result)
                break
            }
        }
        return page
    }

    internal fun observeAllNewPage() {
        startRequest(transform = { state ->
            state.copy(
                isInitialLoading = state.items.isEmpty(),
                fullScreenErrorMessage = null,
            ).updateMode(HomeFeedMode.AllNew) { md ->
                md.copy(
                    isPaging = false,
                    pagingErrorMessage = null,
                    contentState = if (md.items.isEmpty()) {
                        HomeModeContentState.Loading
                    } else {
                        md.contentState
                    },
                )
            }
        }) { generation ->
            var sawFreshContent = false
            repository.observePage(1)
                .onCompletion { cause ->
                    finishFirstPage(generation)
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
                .collect { emission ->
                    ensureActive()
                    when (emission) {
                        is PageState.Content -> {
                            val fresh = emission.isFreshContent()
                            val result = if (fresh) restoreFocusedPage(emission) else emission
                            ensureActive()
                            updateCurrentRequest(generation) { state ->
                                // Первая страница из Room может быть короче уже загруженной ленты.
                                if (!fresh && state.items.isNotEmpty()) {
                                    return@updateCurrentRequest state.copy(
                                        fullScreenErrorMessage = result.refreshErrorMessage,
                                    )
                                }
                                state.copy(
                                    isInitialLoading = false,
                                    fullScreenErrorMessage = result.refreshErrorMessage,
                                ).updateMode(HomeFeedMode.AllNew) { md ->
                                    md.copy(
                                        items = result.items,
                                        isPaging = false,
                                        pagingErrorMessage = result.pagingErrorMessage,
                                        nextPage = result.pageNumber + 1,
                                        hasNextPage = result.hasNextPage,
                                        contentState = result.homeContentState(),
                                    )
                                }.let(resolveSelection)
                            }
                            if (fresh && !sawFreshContent) {
                                sawFreshContent = true
                                onFreshAllNewContent(emission.fetchedAt)
                                finishFirstPage(generation)
                            }
                        }
                        is PageState.Error -> updateCurrentRequest(generation) { state ->
                            state.copy(
                                isInitialLoading = false,
                                fullScreenErrorMessage = emission.message,
                            ).updateMode(HomeFeedMode.AllNew) { md ->
                                if (md.items.isEmpty()) {
                                    md.copy(
                                        contentState = HomeModeContentState.Error(emission.message),
                                    )
                                } else {
                                    md
                                }
                            }.let(resolveSelection)
                        }
                    }
                }
            ensureActive()
            continueFilteredFeed(0)
            if (sawFreshContent &&
                uiState.value.fullScreenErrorMessage == null
            ) {
                resumeDeferredPaging(generation)
            }
        }
    }

    internal fun collectNextPage(pageNumber: Int, isPagingRequest: Boolean) {
        // Поздний ответ предыдущей загрузки может перезаписать уже применённую страницу.
        val initialState = uiState.value
        val startingFilter = initialState.newReleaseFilter
        val startingVisibleCount = initialState.visibleNewItems.size
        startRequest(page = pageNumber.takeIf { isPagingRequest }, transform = { state ->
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
        }) { generation ->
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
                            updateCurrentRequest(generation) { state ->
                                state.copy(
                                    isInitialLoading = false,
                                    fullScreenErrorMessage = null,
                                ).updateMode(HomeFeedMode.AllNew) { md ->
                                    md.copy(
                                        items = updatedItems,
                                        isPaging = false,
                                        pagingErrorMessage = result.pagingErrorMessage,
                                        nextPage = if (result.pagingErrorMessage == null) {
                                            result.pageNumber + 1
                                        } else {
                                            pageNumber
                                        },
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
                            updateCurrentRequest(generation) { state ->
                                if (isPagingRequest &&
                                    state.modeData(HomeFeedMode.AllNew).items.isNotEmpty()
                                ) {
                                    return@updateCurrentRequest state.updateMode(
                                        HomeFeedMode.AllNew,
                                    ) { md ->
                                        md.copy(
                                            isPaging = false,
                                            pagingErrorMessage = result.message,
                                        )
                                    }
                                }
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
                ensureActive()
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
                    updateCurrentRequest(generation) { state ->
                        state.updateMode(HomeFeedMode.AllNew) { md -> md.copy(isPaging = false) }
                    }
                }
            }
        }
    }
}

private fun PageState.Content.canSearchThrough(lastPage: Int) =
    hasNextPage && pageNumber <= lastPage

private fun PageState.Content.samePrefix(state: HomeUiState) =
    items.map { it.detailsUrl } == state.items.take(items.size).map { it.detailsUrl }

private fun PageState.Content.homeContentState() =
    if (items.isEmpty() && refreshErrorMessage != null) {
        HomeModeContentState.Error(refreshErrorMessage)
    } else {
        HomeModeContentState.Content(items)
    }

private fun PageState.Content.isCompletePage(number: Int) =
    pagingErrorMessage == null && pageNumber == number

private fun PageState.Content.isFreshContent() = !isStale && refreshErrorMessage == null

private fun PageState.Content.afterFailedPaging(result: PageState?) = when (result) {
    is PageState.Error -> copy(pagingErrorMessage = result.message)
    is PageState.Content -> result.copy(pageNumber = this.pageNumber)
    null -> this
}
