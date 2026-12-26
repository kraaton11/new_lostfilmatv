package com.kraat.lostfilmnewtv.platform.torrserve

internal const val SILO_ENABLED = false

private const val SILO_PACKAGE_NAME = "ru.yourok.torrserve.silo"

/** Приложение SiLO использует namespace `ru.yourok.torrserve`, но другой applicationId. */
private const val SILO_MAGNET_ACTIVITY_NAME = "ru.yourok.torrserve.ui.MagnetActivity"

enum class TorrServeClient(
    val packageName: String,
    val launcherActivity: String,
) {
    MATRIX(
        packageName = TorrServeLauncher.TORRSERVE_PACKAGE,
        launcherActivity = TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
    ),
    SILO(
        packageName = SILO_PACKAGE_NAME,
        launcherActivity = SILO_MAGNET_ACTIVITY_NAME,
    ),
    ;

    companion object {
        const val SILO_PACKAGE = SILO_PACKAGE_NAME
        const val SILO_MAGNET_ACTIVITY = SILO_MAGNET_ACTIVITY_NAME

        val PREFERRED_ORDER = if (SILO_ENABLED) listOf(MATRIX, SILO) else listOf(MATRIX)
    }
}
