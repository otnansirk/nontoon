package io.github.otnansirk.nontoon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TakeoutImportTest {
    private val json = """
        [{"header":"YouTube","title":"Watched Lagu Santai 2026","titleUrl":"https://www.youtube.com/watch?v\u003dAAAAAAAAAAA",
          "subtitles":[{"name":"Musik ID","url":"https://www.youtube.com/channel/UC1"}],"time":"2026-12-30T10:00:00.000Z","products":["YouTube"]},
         {"header":"YouTube","title":"Watched Ad thing","titleUrl":"https://www.youtube.com/watch?v\u003dBBBBBBBBBBB",
          "details":[{"name":"From Google Ads"}],"time":"2026-12-30T09:00:00.000Z"},
         {"header":"YouTube","title":"Watched a video that has been removed","time":"2026-12-29T09:00:00.000Z"},
         {"header":"YouTube","title":"Watched Lagu Santai 2026","titleUrl":"https://www.youtube.com/watch?v\u003dAAAAAAAAAAA",
          "subtitles":[{"name":"Musik ID","url":"https://www.youtube.com/channel/UC1"}],"time":"2026-12-01T10:00:00.000Z"},
         {"header":"YouTube","title":"Watched Berita Pagi","titleUrl":"https://www.youtube.com/watch?v\u003dCCCCCCCCCCC",
          "subtitles":[{"name":"News","url":"https://www.youtube.com/channel/UC2"}],"time":"2026-11-01T10:00:00Z"}]
    """.trimIndent()

    private fun cell(body: String) = """<div class="outer-cell mdl-cell"><div class="content-cell">$body</div></div>"""

    private val htmlEn = "<html><body>" +
        cell("""Watched&nbsp;<a href="https://www.youtube.com/watch?v=DDDDDDDDDDD">Tom &amp; Jerry</a><br><a href="https://www.youtube.com/channel/UC3">Cartoons</a><br>May 1, 2024, 12:34:56 PM WIB<br></div><div class="content-cell"><b>Products:</b><br>YouTube""") +
        cell("""Watched&nbsp;<a href="https://www.youtube.com/watch?v=EEEEEEEEEEE">https://www.youtube.com/watch?v=EEEEEEEEEEE</a><br>Apr 30, 2024, 1:00:00 PM WIB<br>""") +
        cell("""Watched&nbsp;<a href="https://www.youtube.com/watch?v=FFFFFFFFFFF">Promo</a><br>Apr 29, 2024, 1:00:00 PM WIB<br><b>Details:</b><br>From Google Ads""") +
        "</body></html>"

    private val htmlId = "<html><body>" +
        cell("""Menonton&nbsp;<a href="https://www.youtube.com/watch?v=GGGGGGGGGGG">Resep Rendang</a><br><a href="https://www.youtube.com/channel/UC4">Dapur</a><br>1 Mei 2024, 12.34.56 WIB<br>""") +
        "</body></html>"

    @Test fun json() {
        val list = TakeoutImport.read(json.byteInputStream(), "watch-history.json")
        assertEquals(listOf("AAAAAAAAAAA", "CCCCCCCCCCC"), list.map { it.item.url.takeLast(11) })
        assertEquals("Lagu Santai 2026", list[0].item.title)
        assertEquals("Musik ID", list[0].item.channel)
        assertEquals(java.time.Instant.parse("2026-12-30T10:00:00Z").toEpochMilli(), list[0].watchedAt) // latest watch kept
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", list[0].item.thumbnailUrl)
    }

    @Test fun htmlEnglish() {
        val list = TakeoutImport.read(htmlEn.byteInputStream(), "watch-history.html")
        assertEquals(1, list.size) // removed video + ad skipped
        assertEquals("Tom & Jerry", list[0].item.title)
        assertEquals("Cartoons", list[0].item.channel)
        assertTrue(list[0].watchedAt > 0)
    }

    @Test fun htmlIndonesian() {
        val list = TakeoutImport.read(htmlId.byteInputStream(), "riwayat-tontonan.html")
        assertEquals("Resep Rendang", list.single().item.title)
        assertTrue(TakeoutImport.parseDate("1 Mei 2024, 12.34.56 WIB") != null)
    }

    @Test fun zipPicksWatchHistory() {
        val bytes = ByteArrayOutputStream().also { b ->
            ZipOutputStream(b).use { z ->
                z.putNextEntry(ZipEntry("Takeout/YouTube and YouTube Music/history/search-history.json")); z.write("[]".toByteArray())
                z.putNextEntry(ZipEntry("Takeout/YouTube and YouTube Music/history/watch-history.json")); z.write(json.toByteArray())
            }
        }.toByteArray()
        assertEquals(2, TakeoutImport.read(bytes.inputStream(), "takeout.zip").size)
    }

    @Test fun prefix() {
        assertEquals("Watched ", TakeoutImport.commonPrefix(List(10) { "Watched video $it" }))
        assertEquals("Telah menonton ", TakeoutImport.commonPrefix(List(10) { "Telah menonton klip $it" }))
        assertEquals("Regardé ", TakeoutImport.commonPrefix(listOf("Regardé A b", "Regardé C", "Regardé D e")))
        assertEquals("", TakeoutImport.commonPrefix(listOf("Lagu A", "Berita B", "Lagu C")))
    }

    @Test fun playlistCsvNewLayout() {
        val csv = "Video ID,Playlist video creation timestamp\nAAAAAAAAAAA,2024-01-02T03:04:05+00:00\nBBBBBBBBBBB,2024-01-03T03:04:05+00:00\n"
        val p = TakeoutImport.parsePlaylistCsv(csv, "Takeout/YouTube and YouTube Music/playlists/Road trip-videos.csv")!!
        assertEquals("Road trip", p.name)
        assertEquals(listOf("AAAAAAAAAAA", "BBBBBBBBBBB"), p.videos.map { it.first.url.takeLast(11) })
        assertTrue(p.videos[0].second > 0)
        assertEquals("", p.videos[0].first.title) // filled later from oEmbed
    }

    @Test fun playlistCsvOldLayout() {
        val csv = "Playlist Id,Channel Id,Time Created,Time Updated,Title,Description,Visibility\n" +
            "PLxyz,UCabc,2020-01-01 00:00:00 UTC,2020-01-02 00:00:00 UTC,\"Lagu, Santai\",,Private\n\n" +
            "Video Id,Time Added\nCCCCCCCCCCC,2020-01-01 00:00:00 UTC\n"
        val p = TakeoutImport.parsePlaylistCsv(csv, "playlists/whatever.csv")!!
        assertEquals("Lagu, Santai", p.name)
        assertEquals(1, p.videos.size)
    }

    @Test fun metadataCsvIsNotAPlaylist() {
        val csv = "Playlist ID,Add new videos to top,Playlist title (original)\nPLabcdefghijklmnopqrstuvwxyz012345,False,Road trip\n"
        assertEquals(null, TakeoutImport.parsePlaylistCsv(csv, "playlists/playlists.csv"))
        val subs = "Channel Id,Channel Url,Channel Title\nUCabcdefghijklmnopqrstuv,http://x,Name\n"
        assertEquals(null, TakeoutImport.parsePlaylistCsv(subs, "subscriptions/subscriptions.csv"))
    }

    @Test fun zipReadsHistoryAndPlaylists() {
        val bytes = ByteArrayOutputStream().also { b ->
            ZipOutputStream(b).use { z ->
                z.putNextEntry(ZipEntry("Takeout/YouTube and YouTube Music/history/watch-history.json")); z.write(json.toByteArray())
                z.putNextEntry(ZipEntry("Takeout/YouTube and YouTube Music/playlists/playlists.csv")); z.write("Playlist ID,x\nPL1,y\n".toByteArray())
                z.putNextEntry(ZipEntry("Takeout/YouTube and YouTube Music/playlists/Watch later-videos.csv"))
                z.write("Video ID,Playlist video creation timestamp\nDDDDDDDDDDD,2024-01-02T03:04:05+00:00\n".toByteArray())
            }
        }.toByteArray()
        val r = TakeoutImport.readAll(bytes.inputStream(), "takeout.zip")
        assertEquals(2, r.watched.size)
        assertEquals(listOf("Watch later"), r.playlists.map { it.name })
    }
}
