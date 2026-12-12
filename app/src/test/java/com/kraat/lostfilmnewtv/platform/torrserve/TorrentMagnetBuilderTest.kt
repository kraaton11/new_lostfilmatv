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
}
