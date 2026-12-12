package com.kraat.lostfilmnewtv.playback

enum class WatchedMarkingMode(val storageValue: String) {
    /** Автоматически отмечать просмотренным после возвращения из плеера. */
    AUTO("auto"),

    /** Никогда не отмечать просмотренным автоматически. */
    DISABLED("disabled"),
    ;

    companion object {
        fun fromStorageValue(value: String?): WatchedMarkingMode = when (value) {
            DISABLED.storageValue -> DISABLED
            // Устаревшее значение удалённого режима «Спросить после возврата»:
            // поведение теперь совпадает с AUTO, поэтому плавно мигрируем на него.
            else -> AUTO
        }
    }
}
