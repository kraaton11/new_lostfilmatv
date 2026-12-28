package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import java.io.IOException

internal data class ReadContext(
    val selection: LostFilmBaseUrl.Selection,
    val revision: Long,
    val authenticated: Boolean,
)

// Each registry belongs to one loader, operation and client. Never key on arbitrary query data.
internal suspend fun <V> SingleFlight<Pair<ReadContext, String>, V>.readPage(
    context: ReadContext,
    url: String,
    load: suspend () -> V,
): V {
    if (!url.startsWith(context.selection.activeUrl + "/") ||
        '?' in url ||
        '#' in url
    ) {
        return load()
    }
    return read(context to url, load)
}

internal fun ReadContext.checkCurrent(current: ReadContext) {
    if (revision != current.revision ||
        authenticated != current.authenticated ||
        selection.revision != current.selection.revision
    ) {
        throw IOException("Read context changed")
    }
}
