package com.kraat.lostfilmnewtv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
                (application as? LostFilmApplication)?.awaitSettings()
                homeChannelBackgroundScheduler.syncForCurrentMode()
            } catch (failure: IOException) {
                Log.w("HomeChannelBootstrap", "Could not read channel settings", failure)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
