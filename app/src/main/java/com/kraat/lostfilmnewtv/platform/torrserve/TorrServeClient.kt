package com.kraat.lostfilmnewtv.platform.torrserve

private const val SILO_PACKAGE_NAME = "ru.yourok.torrserve.silo"

/** Приложение SiLO использует namespace `ru.yourok.torrserve`, но другой applicationId. */
private const val SILO_MAGNET_ACTIVITY_NAME = "ru.yourok.torrserve.ui.MagnetActivity"

/**
 * Клиент TorrServe, установленный на устройстве.
 *
 * MatriX — основной клиент: открывает ссылку через
 * [TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY] и умеет принимать torrent-файл
 * по `content://`. SiLO — запасной вариант: отдельное приложение
 * (`ru.yourok.torrserve.silo`), у него нет `PlayActivity`, ссылка передаётся
 * в `MagnetActivity`, которая принимает magnet-ссылку (или торрент-файл
 * скачивает сама), а прямые ссылки и `content://` отклоняет.
 */
enum class TorrServeClient(
    val packageName: String,
    val launcherActivity: String,
    val acceptsTorrentFileUri: Boolean,
) {
    MATRIX(
        packageName = TorrServeLauncher.TORRSERVE_PACKAGE,
        launcherActivity = TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
        acceptsTorrentFileUri = true,
    ),
    SILO(
        packageName = SILO_PACKAGE_NAME,
        launcherActivity = SILO_MAGNET_ACTIVITY_NAME,
        acceptsTorrentFileUri = false,
    ),
    ;

    companion object {
        const val SILO_PACKAGE = SILO_PACKAGE_NAME
        const val SILO_MAGNET_ACTIVITY = SILO_MAGNET_ACTIVITY_NAME

        /**
         * Порядок предпочтения, если на устройстве установлены оба клиента.
         * MatriX — основной (привычный запуск через PlayActivity), SiLO — запасной
         * вариант на случай, если MatriX нет или его запуск не удался.
         */
        val PREFERRED_ORDER = listOf(MATRIX, SILO)
    }
}
