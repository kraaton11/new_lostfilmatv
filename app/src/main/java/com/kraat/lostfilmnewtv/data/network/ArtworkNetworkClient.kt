package com.kraat.lostfilmnewtv.data.network

import coil3.Extras
import coil3.network.NetworkClient
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import kotlinx.coroutines.withContext

internal val IS_BACKDROP = Extras.Key(false)

// NetworkFetcher checks disk before entering this client and decodes after the body is consumed.
internal class ArtworkNetworkClient(
    private val delegate: NetworkClient,
    private val admission: RequestAdmission = lostFilmAdmission,
) : NetworkClient {
    override suspend fun <T> executeRequest(
        request: NetworkRequest,
        block: suspend (NetworkResponse) -> T,
    ): T {
        val demand = if (request.extras[IS_BACKDROP] ==
            true
        ) {
            RequestDemand.background
        } else {
            RequestDemand.preview
        }
        return withContext(demand) {
            admission.execute { delegate.executeRequest(request, block) }
        }
    }
}
