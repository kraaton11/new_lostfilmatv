package com.kraat.lostfilmnewtv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class HomeChannelRefreshBootstrapReceiver : BroadcastReceiver() {

    @Inject
    lateinit var homeChannelBackgroundScheduler: HomeChannelBackgroundScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val application = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(BOOT_TIMEOUT_MS) {
                    (application as? LostFilmApplication)?.awaitSettings()
                    homeChannelBackgroundScheduler.syncForCurrentMode()
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: IllegalStateException) {
                Log.w("HomeChannelBootstrap", "Channel settings unavailable", failure)
            } catch (failure: IOException) {
                Log.w("HomeChannelBootstrap", "Could not read channel settings", failure)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

private const val BOOT_TIMEOUT_MS = 8_000L
