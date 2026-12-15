package com.kraat.lostfilmnewtv.platform.torrserve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TorrentMagnetBuilderTest {

    @Test
    fun buildsMagnetWithInfoHashNameAndTrackers() {
        val magnet = TorrentMagnetBuilder.buildMagnet(SampleTorrent.bytes())

        assertEquals(SampleTorrent.magnet(), magnet)
    }

    @Test
    fun usesInfoNameWhenTopLevelNameIsMissing() {
        val torrent = buildString {
            append("d")
            append("4:info").append(SampleTorrent.info())
            append("e")
        }.toByteArray()

        val magnet = TorrentMagnetBuilder.buildMagnet(torrent)

        assertEquals("magnet:?xt=urn:btih:${SampleTorrent.infoHash()}&dn=file.mkv", magnet)
    }

    @Test
    fun returnsNullWhenInfoDictionaryIsMissing() {
        val torrent = "d4:name8:file.mkve".toByteArray()

        assertNull(TorrentMagnetBuilder.buildMagnet(torrent))
    }

    @Test
    fun returnsNullForNonTorrentPayload() {
        assertNull(TorrentMagnetBuilder.buildMagnet("<html>not a torrent</html>".toByteArray()))
        assertNull(TorrentMagnetBuilder.buildMagnet(ByteArray(0)))
    }

    @Test
    fun buildsMagnetWhenPiecesExceedStringLimit() {
        // pieces у крупных торрентов (сезон-паков) больше лимита на материализуемые
        // строки; пропускаемые значения не должны ломать сборку magnet.
        val largePieces = "x".repeat((1 shl 20) + 1024)
        val info = buildString {
            append("d")
            append("6:pieces").append(bencodeBytes(largePieces.toByteArray()))
            append("4:name").append(bencodeBytes(SampleTorrent.NAME.toByteArray()))
            append("e")
        }
        val torrent = buildString {
            append("d")
            append("4:info").append(info)
            append("e")
        }.toByteArray()

        val magnet = TorrentMagnetBuilder.buildMagnet(torrent)

        val expectedHash = java.security.MessageDigest.getInstance("SHA-1")
            .digest(info.toByteArray())
            .joinToString(separator = "") { "%02x".format(it) }
        assertEquals("magnet:?xt=urn:btih:$expectedHash&dn=${SampleTorrent.NAME}", magnet)
    }

    @Test
    fun doesNotOverflowOnDeeplyNestedAnnounceList() {
        val deepList = buildString {
            repeat(200) { append("l") }
            append(bencodeBytes(SampleTorrent.ANNOUNCE_LIST_ITEM.toByteArray()))
            repeat(200) { append("e") }
        }
        val torrent = buildString {
            append("d")
            append("4:info").append(SampleTorrent.info())
            append("13:announce-list").append(deepList)
            append("e")
        }.toByteArray()

        // Не должен падать со StackOverflowError; magnet по-прежнему собирается.
        val magnet = TorrentMagnetBuilder.buildMagnet(torrent)

        assertEquals(
            "magnet:?xt=urn:btih:${SampleTorrent.infoHash()}&dn=${SampleTorrent.NAME}",
            magnet,
        )
    }

    private fun bencodeBytes(value: ByteArray): String =
        "${value.size}:" + String(value, Charsets.UTF_8)

    @Test
    fun rejectsTrailingBytesAndInvalidInfo() {
        assertNull(TorrentMagnetBuilder.buildMagnet(SampleTorrent.bytes() + byteArrayOf(0)))
        assertNull(
            TorrentMagnetBuilder.buildMagnet(SampleTorrent.bytes().dropLast(1).toByteArray()),
        )
        assertNull(TorrentMagnetBuilder.buildMagnet("d4:info1:xe".toByteArray()))
    }
}
