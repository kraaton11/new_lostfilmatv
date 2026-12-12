package com.kraat.lostfilmnewtv.ui.locale

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Принудительная русская локаль интерфейса.
 *
 * Строки в `values/` — русские, а `values-en/` — английский перевод. На телевизоре
 * с английской системой Android выбирал `values-en`, и интерфейс становился
 * английским, хотя оригинальное приложение LostFilm всегда на русском.
 *
 * Локаль применяется к контексту приложения и активити, поэтому ресурсы, форматирование
 * дат и чисел везде используют русский.
 */
object AppLocale {
    val RUSSIAN: Locale = Locale.forLanguageTag("ru-RU")

    fun wrap(base: Context): Context {
        Locale.setDefault(RUSSIAN)
        val configuration = Configuration(base.resources.configuration).apply {
            setLocale(RUSSIAN)
        }
        return base.createConfigurationContext(configuration)
    }
}
