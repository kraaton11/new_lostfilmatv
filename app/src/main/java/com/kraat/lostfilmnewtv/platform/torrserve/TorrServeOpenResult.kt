package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import java.net.SocketTimeoutException

sealed interface TorrServeOpenResult {
    data object Success : TorrServeOpenResult
    data object LaunchError : TorrServeOpenResult

    sealed interface ServerFailure : TorrServeOpenResult
    data object Unavailable : ServerFailure
    data object BufferError : ServerFailure
    data object ServerTimeout : ServerFailure
    data class PreparationError(val httpStatus: Int? = null) : ServerFailure
}

internal fun IOException.serverFailure(): TorrServeOpenResult.ServerFailure = when (this) {
    is StreamBufferException -> TorrServeOpenResult.BufferError
    is SocketTimeoutException -> TorrServeOpenResult.ServerTimeout
    is TorrentHttpException -> TorrServeOpenResult.PreparationError(status)
    else -> TorrServeOpenResult.PreparationError()
}
