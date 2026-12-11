package com.kraat.lostfilmnewtv.data.mirror

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Built-in LostFilm mirror hosts. A user may also configure any other mirror in Settings;
 * such a custom mirror is trusted because the user explicitly selected it, so it is accepted
 * through [LostFilmBaseUrl] rather than this list.
 */
private val lostFilmMirrorHosts = setOf(
    "lostfilm.today",
    "lostfilm.tv",
    "lostfilm.download",
)

internal fun String.isKnownLostFilmMirror(): Boolean =
    removePrefix("www.").removePrefix("static.") in lostFilmMirrorHosts

/** Owns the active mirror for one application component. */
@Singleton
class LostFilmBaseUrl @Inject constructor() {
    companion object {
        const val DEFAULT = "https://www.lostfilm.today"
        internal val failoverMirrors =
            listOf("https://www.lostfilm.download", "https://www.lostfilm.tv")
        val selectableMirrors = listOf(DEFAULT) + failoverMirrors
    }

    internal data class Selection(
        val activeUrl: String,
        val automatic: Boolean,
        val revision: Long = 0,
    )

    internal val failoverMutex = Mutex()

    @Volatile
    internal var selection = Selection(DEFAULT, false)
        private set

    private var preferredUrl = DEFAULT
    private val current = MutableStateFlow(DEFAULT)
    val url: StateFlow<String> = current.asStateFlow()

    fun get(): String = selection.activeUrl

    @Synchronized
    fun set(value: String) {
        preferredUrl = value.trim().trimEnd('/').ifBlank { DEFAULT }
        publish(Selection(preferredUrl, selection.automatic, selection.revision + 1))
    }

    @Synchronized
    fun setAutomatic(enabled: Boolean) {
        publish(
            Selection(
                if (enabled) selection.activeUrl else preferredUrl,
                enabled,
                selection.revision + 1,
            ),
        )
    }

    @Synchronized
    internal fun switchMirror(expected: Selection, url: String): Boolean {
        if (selection !== expected || !expected.automatic || url !in failoverMirrors) return false
        publish(expected.copy(activeUrl = url))
        return true
    }

    private fun publish(value: Selection) {
        selection = value
        current.value = value.activeUrl
    }
}
