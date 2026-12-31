package io.github.otnansirk.nontoon.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

class BackupTest {
    private val sample = JSONObject().put("app", "nontoon").put("version", 1).put("feeds", org.json.JSONArray()).toString()

    @Test fun readsGzip() {
        val bytes = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).bufferedWriter().use { it.write(sample) } }.toByteArray()
        assertEquals(1, Backup.read(bytes.inputStream()).getInt("version"))
    }

    @Test fun readsPlainJson() {
        assertEquals("nontoon", Backup.read(sample.byteInputStream()).getString("app"))
    }

    @Test fun rejectsOtherFiles() {
        assertThrows(IOException::class.java) { Backup.read("""{"app":"other"}""".byteInputStream()) }
        assertThrows(IOException::class.java) { Backup.read("PK not json".byteInputStream()) }
    }

    @Test fun portableSwapsLocalThumbnail() {
        val item = VideoItem("https://www.youtube.com/watch?v=AAAAAAAAAAA", "t", "c", null, 10, "file:///data/x.jpg", -1, null, false)
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", item.portable().thumbnailUrl)
        val remote = item.copy(thumbnailUrl = "https://i.ytimg.com/vi/AAAAAAAAAAA/hq720.jpg")
        assertEquals(remote, remote.portable())
    }
}
