package com.kraat.lostfilmnewtv.platform.torrserve

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Собирает magnet-ссылку из содержимого .torrent-файла.
 *
 * SiLO принимает magnet-ссылку (или торрент-файл скачивает сам) и отклоняет
 * прямые https-ссылки и content://, поэтому для него torrent превращается
 * в magnet с тем же info-hash и списком трекеров из файла.
 */
// Граничные проверки bencode прекращают разбор при первом некорректном смещении.
@Suppress("ReturnCount", "TooManyFunctions")
object TorrentMagnetBuilder {
    private const val DECIMAL_BASE = 10

    private const val MAX_DEPTH = 16
    private const val MAX_STRING_LENGTH = 1 shl 20
    private const val MAX_TRACKERS = 10

    fun buildMagnet(torrentBytes: ByteArray): String? {
        if (torrentBytes.isEmpty()) return null

        val entries = readTopLevelEntries(torrentBytes) ?: return null
        val infoSpan = entries["info"] ?: return null
        if (torrentBytes[infoSpan.start] != DICT_START) return null

        val infoHash = infoHash(torrentBytes, infoSpan)
        val name = stringValue(torrentBytes, entries["name"])
            ?: infoName(torrentBytes, infoSpan)

        return buildString {
            append("magnet:?xt=urn:btih:").append(infoHash)
            if (!name.isNullOrBlank()) {
                append("&dn=").append(name.urlEncoded())
            }
            trackers(torrentBytes, entries).forEach { tracker ->
                append("&tr=").append(tracker.urlEncoded())
            }
        }
    }

    private fun infoHash(torrentBytes: ByteArray, infoSpan: Span): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(torrentBytes, infoSpan.start, infoSpan.endExclusive - infoSpan.start)
        return digest.digest().joinToString(separator = "") { "%02x".format(it) }
    }

    private fun trackers(torrentBytes: ByteArray, entries: Map<String, Span>): List<String> {
        val result = LinkedHashSet<String>()
        stringValue(torrentBytes, entries["announce"])?.let(result::add)
        entries["announce-list"]?.let { collectStringList(torrentBytes, it, result) }
        return result.filter { it.isNotBlank() }.take(MAX_TRACKERS)
    }

    private fun infoName(torrentBytes: ByteArray, infoSpan: Span): String? {
        var name: String? = null
        readDictEntries(torrentBytes, infoSpan.start, 0) { key, span ->
            if (key == "name") name = stringValue(torrentBytes, span)
        }
        return name
    }

    private fun readTopLevelEntries(torrentBytes: ByteArray): Map<String, Span>? {
        val entries = LinkedHashMap<String, Span>()
        val end = readDictEntries(torrentBytes, 0, 0) { key, span ->
            if (!entries.containsKey(key)) entries[key] = span
        } ?: return null
        return if (end == torrentBytes.size) entries else null
    }

    private fun readDictEntries(
        data: ByteArray,
        startPos: Int,
        depth: Int,
        onEntry: (String, Span) -> Unit,
    ): Int? {
        if (depth > MAX_DEPTH || startPos >= data.size || data[startPos] != DICT_START) return null

        var pos = startPos + 1
        while (true) {
            if (pos >= data.size) return null
            if (data[pos] == DICT_END) return pos + 1

            val key = readText(data, pos) ?: return null
            val valueStart = key.second
            val valueEnd = valueEnd(data, valueStart, depth + 1) ?: return null
            onEntry(key.first, Span(valueStart, valueEnd))
            pos = valueEnd
        }
    }

    private fun valueEnd(data: ByteArray, pos: Int, depth: Int): Int? {
        if (depth > MAX_DEPTH || pos >= data.size) return null
        return when (data[pos]) {
            INT_START -> {
                var cursor = pos + 1
                while (cursor < data.size && data[cursor] != INT_END) cursor++
                if (cursor >= data.size) null else cursor + 1
            }

            LIST_START -> readListEnd(data, pos, depth + 1)
            DICT_START -> readDictEntries(data, pos, depth + 1) { _, _ -> }
            // Пропускаемые строки (например, pieces у крупных торрентов) не материализуем
            // и не ограничиваем лимитом MAX_STRING_LENGTH — нужна только их граница.
            else -> readStringSpan(data, pos)?.second
        }
    }

    private fun readStringSpan(data: ByteArray, pos: Int): Pair<Unit, Int>? {
        var cursor = pos
        var length = 0L
        if (cursor >= data.size || !data[cursor].isDigit()) return null

        while (cursor < data.size && data[cursor].isDigit()) {
            length = length * DECIMAL_BASE + (data[cursor] - DIGIT_ZERO)
            if (length > data.size) return null
            cursor++
        }
        if (cursor >= data.size || data[cursor] != BYTE_SEPARATOR) return null

        val end = cursor + 1 + length.toInt()
        if (end > data.size) return null
        return Unit to end
    }

    private fun readListEnd(data: ByteArray, startPos: Int, depth: Int): Int? {
        if (depth > MAX_DEPTH) return null

        // Границы вложенных списков ищем без рекурсии. Глубину извлечения
        // трекеров по-прежнему ограничивает collectStringList.
        var nesting = 1
        var pos = startPos + 1
        while (pos < data.size) {
            when (data[pos]) {
                LIST_START -> nesting++
                LIST_END -> if (--nesting == 0) return pos + 1
                else -> {
                    pos = valueEnd(data, pos, depth + 1) ?: return null
                    continue
                }
            }
            pos++
        }
        return null
    }

    private fun collectStringList(
        data: ByteArray,
        span: Span,
        result: MutableSet<String>,
        depth: Int = 0,
    ) {
        if (depth > MAX_DEPTH || span.start >= data.size || data[span.start] != LIST_START) return

        var pos = span.start + 1
        while (pos < span.endExclusive && pos < data.size) {
            if (data[pos] == LIST_END) return
            val itemEnd = valueEnd(data, pos, depth + 1) ?: return
            if (data[pos] == LIST_START) {
                collectStringList(data, Span(pos, itemEnd), result, depth + 1)
            } else {
                stringValue(data, Span(pos, itemEnd))?.let(result::add)
            }
            pos = itemEnd
        }
    }

    private fun readText(data: ByteArray, pos: Int): Pair<String, Int>? {
        var cursor = pos
        var length = 0
        if (cursor >= data.size || !data[cursor].isDigit()) return null

        while (cursor < data.size && data[cursor].isDigit()) {
            length = length * DECIMAL_BASE + (data[cursor] - DIGIT_ZERO)
            if (length > MAX_STRING_LENGTH) return null
            cursor++
        }
        if (cursor >= data.size || data[cursor] != BYTE_SEPARATOR) return null

        val start = cursor + 1
        val end = start + length
        if (end > data.size) return null
        return String(data, start, length, Charsets.UTF_8) to end
    }

    private fun stringValue(data: ByteArray, span: Span?): String? {
        if (span == null) return null
        val (text, after) = readText(data, span.start) ?: return null
        return if (after == span.endExclusive) text else null
    }

    private fun Byte.isDigit(): Boolean = this in DIGIT_ZERO..DIGIT_NINE

    private fun String.urlEncoded(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")

    private data class Span(val start: Int, val endExclusive: Int)

    private const val DICT_START = 'd'.code.toByte()
    private const val DICT_END = 'e'.code.toByte()
    private const val LIST_START = 'l'.code.toByte()
    private const val LIST_END = 'e'.code.toByte()
    private const val INT_START = 'i'.code.toByte()
    private const val INT_END = 'e'.code.toByte()
    private const val BYTE_SEPARATOR = ':'.code.toByte()
    private const val DIGIT_ZERO = '0'.code.toByte()
    private const val DIGIT_NINE = '9'.code.toByte()
}
