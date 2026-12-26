package com.kraat.lostfilmnewtv.playback

import android.content.Context
import android.net.nsd.NsdManager
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeAvailabilityProbe
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeClient
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.discoverTorrServe
import com.kraat.lostfilmnewtv.platform.torrserve.workingServers
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class TorrServeFinder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: Lazy<TorrentServerClient>,
    private val preferences: PlaybackPreferencesStore,
    private val clients: TorrServeAvailabilityProbe,
) {
    private val searchLock = Mutex()

    suspend fun find(): List<String> = withContext(Dispatchers.IO) {
        searchLock.withLock {
            try {
                val manager = context.getSystemService(NsdManager::class.java)
                if (manager == null) {
                    emptyList()
                } else {
                    discoverTorrServe(manager).workingServers(client.get())
                }
            } catch (_: SecurityException) {
                emptyList()
            }
        }
    }

    internal suspend fun selectServer(address: String) =
        preferences.saveMatrixAddressIfUnset(address)

    internal suspend fun onFirstLaunch() = withContext(Dispatchers.IO) {
        val marker = context.noBackupFilesDir.resolve("torrserve-discovery")
        discoverOnFirstLaunch(
            marker,
            preferences,
            matrixInstalled = { TorrServeClient.MATRIX in clients.resolveClients() },
            search = ::find,
        )
    }
}

internal data class FirstLaunchServers(
    val addresses: List<String> = emptyList(),
    val offerMatrix: Boolean = false,
)

internal suspend fun discoverOnFirstLaunch(
    marker: File,
    preferences: PlaybackPreferencesStore,
    matrixInstalled: suspend () -> Boolean = { false },
    search: suspend () -> List<String>,
): FirstLaunchServers {
    // Claim the attempt before searching, including when no server is found or settings exist.
    try {
        if (marker.createNewFile() && preferences.needsMatrixAddress()) {
            val servers = search().distinct()
            if (servers.size > 1 && preferences.needsMatrixAddress()) {
                return FirstLaunchServers(servers, offerMatrix = matrixInstalled())
            }
            servers.singleOrNull()?.let { preferences.saveMatrixAddressIfUnset(it) }
        }
    } catch (_: IOException) {
        // Discovery is optional. The normal playback and manual setup paths remain available.
    }
    return FirstLaunchServers()
}
