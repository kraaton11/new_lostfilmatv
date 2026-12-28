package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

// Carry the original owner through nested metadata, preview and playback requests.
// Only the final Room write shares the changeSession lock, never network I/O.
internal class AccountRead(
    private val favorites: FavoritesRepository,
    private val session: Long,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AccountRead>

    private val revision = favorites.favoriteChanges.value.revision
    val current: Boolean get() = session == favorites.sessionRevision

    fun reconcile(details: ReleaseDetails): ReleaseDetails =
        favorites.favoriteChanges.value.applyTo(details.copy(accountRevision = session), revision)

    suspend fun write(block: suspend () -> Unit): Boolean =
        favorites.writeForSession(session, block)
}

internal suspend fun writeAccountData(block: suspend () -> Unit) =
    checkNotNull(coroutineContext[AccountRead]).write(block)

internal suspend fun ReleaseDetails.currentFavorite() =
    checkNotNull(coroutineContext[AccountRead]).reconcile(this)
