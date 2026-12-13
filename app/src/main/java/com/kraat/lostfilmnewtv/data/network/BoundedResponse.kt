package com.kraat.lostfilmnewtv.data.network

import java.io.IOException
import okhttp3.ResponseBody

internal const val RESPONSE_LIMIT = 2L * 1024 * 1024

internal fun ResponseBody.requireBounded(): ResponseBody {
    if (contentLength() > RESPONSE_LIMIT || source().request(RESPONSE_LIMIT + 1)) {
        throw IOException("Response exceeds 2 MiB")
    }
    return this
}
