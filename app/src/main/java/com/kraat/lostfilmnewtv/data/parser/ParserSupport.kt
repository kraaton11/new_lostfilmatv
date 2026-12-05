package com.kraat.lostfilmnewtv.data.parser

import android.util.Log
import java.io.IOException

/**
 * Страница получена, но разобрать её не удалось: изменилась вёрстка LostFilm, вместо данных
 * пришла страница обслуживания/капчи или ответ не в ожидаемом формате.
 *
 * Наследуется от [IOException], чтобы существующие `catch (IOException)` в репозитории
 * превращали её в обычную «ошибку загрузки с повтором», а не в тихо пустой список,
 * который затирает кеш и обрывает пагинацию.
 */
class LostFilmMarkupException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Лог предупреждений парсеров. В обычных JVM-тестах `android.util.Log` бросает
 * «not mocked», поэтому вызов защищён: диагностика не должна ломать разбор.
 */
internal fun logParserWarning(tag: String, message: String, throwable: Throwable? = null) {
    try {
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
    } catch (_: RuntimeException) {
        // Нет Android-окружения (чистый JVM-тест) — просто пропускаем.
    }
}

internal val whitespaceRegex = Regex("""\s+""")
