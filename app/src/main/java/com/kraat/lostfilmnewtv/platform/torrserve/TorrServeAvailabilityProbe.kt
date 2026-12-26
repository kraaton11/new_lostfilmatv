package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class TorrServeAvailabilityProbe @Inject constructor(
    @ApplicationContext private val context: Context,
) :
    TorrServeAvailabilityChecker,
    TorrServeClientResolver {

    override suspend fun isAvailable(): Boolean = resolveClient() != null

    override suspend fun resolveClient(): TorrServeClient? = resolveClients().firstOrNull()

    override suspend fun resolveClients(): List<TorrServeClient> = withContext(Dispatchers.IO) {
        TorrServeClient.PREFERRED_ORDER.filter(::isInstalled)
    }

    private fun isInstalled(client: TorrServeClient): Boolean {
        val intent = Intent(
            Intent.ACTION_VIEW,
        ).setClassName(client.packageName, client.launcherActivity)
        return context.packageManager.resolveActivity(intent, 0) != null
    }
}
