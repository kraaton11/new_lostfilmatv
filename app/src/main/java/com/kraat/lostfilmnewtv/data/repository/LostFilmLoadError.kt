package com.kraat.lostfilmnewtv.data.repository

import androidx.annotation.StringRes
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal fun AppStrings.loadError(failure: Exception, @StringRes fallback: Int): String =
    when (failure) {
        is UnknownHostException, is SocketException, is SocketTimeoutException ->
            this[R.string.lostfilm_connection_failed]
        else -> this[fallback]
    }
