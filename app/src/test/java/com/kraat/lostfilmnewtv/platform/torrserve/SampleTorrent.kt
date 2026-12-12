package com.kraat.lostfilmnewtv.platform.torrserve

import java.net.URLEncoder
import java.security.MessageDigest

/** Минимальный корректный .torrent для тестов magnet-сборки. */
internal object SampleTorrent {
    const val NAME = "file.mkv"
    const val ANNOUNCE = "http://tracker.example.com/announce"
    const val ANNOUNCE_LIST_ITEM = "udp://tracker.example.org:1337/announce"

    fun bytes(): ByteArray = buildString {
        append("d")
        append(bencode("announce")).append(bencode(ANNOUNCE))
        append(bencode("announce-list"))
        append("l").append("l").append(bencode(ANNOUNCE_LIST_ITEM)).append("e").append("e")
        append(bencode("info")).append(info())
        append("e")
    }.toByteArray()

    fun info(): String = buildString {
        append("d")
        append(bencode("length")).append("i1024e")
        append(bencode("name")).append(bencode(NAME))
        append(bencode("piece length")).append("i16384e")
        append(bencode("pieces")).append(bencode("01234567890123456789"))
        append("e")
    }

    fun infoHash(): String =
        MessageDigest.getInstance("SHA-1")
            .digest(info().toByteArray())
            .joinToString(separator = "") { "%02x".format(it) }

    fun magnet(): String = buildString {
        append("magnet:?xt=urn:btih:").append(infoHash())
        append("&dn=").append(NAME)
        append("&tr=").append(ANNOUNCE.urlEncoded())
        append("&tr=").append(ANNOUNCE_LIST_ITEM.urlEncoded())
    }

    private fun bencode(value: String): String = "${value.toByteArray().size}:$value"

    private fun String.urlEncoded(): String =
        URLEncoder.encode(this, "UTF-8").replace("+", "%20")
}
