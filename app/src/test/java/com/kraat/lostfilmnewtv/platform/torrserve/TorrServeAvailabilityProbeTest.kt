package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TorrServeAvailabilityProbeTest {

    @Before
    fun resetPackageManagerState() {
        ShadowPackageManager.reset()
    }

    @Test
    fun available_whenTorrServeMainActivityResolves() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        registerMatrix(context)

        val probe = TorrServeAvailabilityProbe(context)

        assertTrue(probe.isAvailable())
        assertEquals(TorrServeClient.MATRIX, probe.resolveClient())
    }

    @Test
    fun unavailable_whenTorrServeMainActivityDoesNotResolve() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val probe = TorrServeAvailabilityProbe(context)

        assertFalse(probe.isAvailable())
        assertNull(probe.resolveClient())
    }

    @Test
    fun available_whenOnlySiloResolves() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        registerSilo(context)

        val probe = TorrServeAvailabilityProbe(context)

        assertTrue(probe.isAvailable())
        assertEquals(TorrServeClient.SILO, probe.resolveClient())
    }

    @Test
    fun prefersMatrix_whenBothClientsAreInstalled() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        registerMatrix(context)
        registerSilo(context)

        val probe = TorrServeAvailabilityProbe(context)

        assertEquals(TorrServeClient.MATRIX, probe.resolveClient())
        assertEquals(
            listOf(TorrServeClient.MATRIX, TorrServeClient.SILO),
            probe.resolveClients(),
        )
    }

    private fun registerMatrix(context: android.content.Context) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = TorrServeLauncher.TORRSERVE_PACKAGE
                name = TorrServeLauncher.TORRSERVE_MAIN_ACTIVITY
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).setClassName(
                TorrServeLauncher.TORRSERVE_PACKAGE,
                TorrServeLauncher.TORRSERVE_MAIN_ACTIVITY,
            ),
            resolveInfo,
        )
    }

    private fun registerSilo(context: android.content.Context) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = TorrServeClient.SILO_PACKAGE
                name = TorrServeClient.SILO_MAGNET_ACTIVITY
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW).setClassName(
                TorrServeClient.SILO_PACKAGE,
                TorrServeClient.SILO_MAGNET_ACTIVITY,
            ),
            resolveInfo,
        )
    }
}
