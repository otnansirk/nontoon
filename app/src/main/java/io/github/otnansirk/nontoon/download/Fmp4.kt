package io.github.otnansirk.nontoon.download

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Joins a video-only and an audio-only *fragmented* MP4 (how the site serves its separate streams) into one
 * fragmented MP4 by copying whole fragments: ftyp, a moov with both tracks, a sidx (for seeking), then the
 * fragments interleaved by time. No sample-by-sample work, so a 1.5-hour video takes seconds instead of minutes.
 *
 * Returns false (and writes nothing useful) when a file isn't laid out the expected way; the caller then falls back
 * to the system muxer.
 */
object Fmp4 {
    private class Box(val type: String, val offset: Long, val size: Long, val header: Int)

    private class Fragment(
        val moofOffset: Long, val moofSize: Int, val mdatOffset: Long, val mdatSize: Long,
        val start: Long, val lastDuration: Long, // media timescale ticks
    ) {
        val size get() = moofSize + mdatSize
    }

    private class Track(
        val ftyp: ByteArray, val mvhd: ByteArray, val trak: ByteArray, val trex: ByteArray,
        val timescale: Long, val fragments: List<Fragment>,
    )

    fun join(video: File, audio: File, out: File): Boolean {
        val v = RandomAccessFile(video, "r").use { read(it.channel) } ?: return false
        val a = RandomAccessFile(audio, "r").use { read(it.channel) } ?: return false
        if (v.fragments.isEmpty() || a.fragments.isEmpty()) return false

        // Groups for the sidx: each video fragment + the audio fragments that start during it
        val groups = ArrayList<List<Pair<Track, Fragment>>>()
        var ai = 0
        v.fragments.forEachIndexed { i, f ->
            val end = if (i + 1 < v.fragments.size) v.fragments[i + 1].start else Long.MAX_VALUE
            val g = arrayListOf<Pair<Track, Fragment>>(v to f)
            while (ai < a.fragments.size && (end == Long.MAX_VALUE || a.fragments[ai].start * v.timescale < end * a.timescale)) {
                g += a to a.fragments[ai++]
            }
            groups += g
        }
        if (groups.size > 0xFFFF) return false

        val moov = box("moov", patchNextTrackId(v.mvhd), patchTrack(v.trak, 1), patchTrack(a.trak, 2),
            box("mvex", patchTrex(v.trex, 1), patchTrex(a.trex, 2)))

        val sidx = ByteBuffer.allocate(12 + 4 + 4 + 8 + 8 + 4 + groups.size * 12)
        sidx.putInt(sidx.capacity()).put("sidx".toByteArray()).putInt(1 shl 24) // version 1
        sidx.putInt(1).putInt(v.timescale.toInt()).putLong(v.fragments[0].start).putLong(0).putShort(0).putShort(groups.size.toShort())
        groups.forEachIndexed { i, g ->
            val size = g.sumOf { it.second.size }
            if (size >= 1L shl 31) return false
            val f = v.fragments[i]
            val dur = if (i + 1 < v.fragments.size) v.fragments[i + 1].start - f.start else f.lastDuration
            sidx.putInt(size.toInt()).putInt(dur.toInt()).putInt(0x90000000.toInt())
        }

        RandomAccessFile(video, "r").use { vf ->
            RandomAccessFile(audio, "r").use { af ->
                RandomAccessFile(out, "rw").use { of ->
                    of.setLength(0)
                    val dst = of.channel
                    dst.write(ByteBuffer.wrap(v.ftyp))
                    dst.write(ByteBuffer.wrap(moov))
                    dst.write(ByteBuffer.wrap(sidx.array()))
                    var seq = 1
                    for (g in groups) for ((t, f) in g) {
                        val src = if (t === v) vf.channel else af.channel
                        val moof = ByteArray(f.moofSize)
                        readFully(src, f.moofOffset, moof)
                        patchMoof(moof, seq++, if (t === v) 1 else 2)
                        dst.write(ByteBuffer.wrap(moof))
                        copy(src, f.mdatOffset, f.mdatSize, dst)
                    }
                }
            }
        }
        return true
    }

    // --- reading ------------------------------------------------------------------------------------------------

    private fun read(ch: FileChannel): Track? {
        val top = boxes(ch, 0, ch.size())
        val ftyp = top.firstOrNull { it.type == "ftyp" }?.let { bytes(ch, it) } ?: return null
        val moovBox = top.firstOrNull { it.type == "moov" } ?: return null
        val moov = bytes(ch, moovBox)
        val moovKids = children(moov, 8)
        val mvhd = moovKids.firstOrNull { it.type == "mvhd" }?.let { slice(moov, it) } ?: return null
        val traks = moovKids.filter { it.type == "trak" }
        if (traks.size != 1) return null
        val trak = slice(moov, traks[0])
        val mvex = moovKids.firstOrNull { it.type == "mvex" }?.let { slice(moov, it) } ?: return null
        val trex = children(mvex, 8).firstOrNull { it.type == "trex" }?.let { slice(mvex, it) } ?: return null
        val timescale = mdhdTimescale(trak) ?: return null

        val fragments = ArrayList<Fragment>()
        var i = 0
        while (i < top.size) {
            val b = top[i]
            if (b.type == "moof") {
                val mdat = top.getOrNull(i + 1)?.takeIf { it.type == "mdat" } ?: return null
                if (b.size > 1 shl 20) return null
                val moof = bytes(ch, b)
                val info = parseMoof(moof) ?: return null
                fragments += Fragment(b.offset, b.size.toInt(), mdat.offset, mdat.size, info.first, info.second)
                i += 2
            } else i++
        }
        return Track(ftyp, mvhd, trak, trex, timescale, fragments)
    }

    /** (base decode time, duration of the fragment) when the moof is self-contained (default-base-is-moof). */
    private fun parseMoof(moof: ByteArray): Pair<Long, Long>? {
        val kids = children(moof, 8)
        val trafs = kids.filter { it.type == "traf" }
        if (trafs.size != 1 || kids.none { it.type == "mfhd" }) return null
        val traf = slice(moof, trafs[0])
        val tk = children(traf, 8)
        val tfhd = tk.firstOrNull { it.type == "tfhd" }?.let { slice(traf, it) } ?: return null
        val tfdt = tk.firstOrNull { it.type == "tfdt" }?.let { slice(traf, it) } ?: return null
        val truns = tk.filter { it.type == "trun" }
        if (truns.size != 1) return null
        val trun = slice(traf, truns[0])

        val hf = int(tfhd, 8) and 0xFFFFFF
        if (hf and 0x1 != 0 || hf and 0x20000 == 0) return null // needs offsets relative to the moof
        var p = 16
        if (hf and 0x2 != 0) p += 4
        val defaultDuration = if (hf and 0x8 != 0) int(tfhd, p).toLong() and 0xFFFFFFFFL else 0L

        val start = if (tfdt[8].toInt() == 1) long(tfdt, 12) else int(tfdt, 12).toLong() and 0xFFFFFFFFL

        val rf = int(trun, 8) and 0xFFFFFF
        if (rf and 0x1 == 0) return null // data offset required
        val count = int(trun, 12)
        var duration = 0L
        if (rf and 0x100 != 0) {
            var q = 16 + 4 + (if (rf and 0x4 != 0) 4 else 0)
            val per = listOf(0x100, 0x200, 0x400, 0x800).count { rf and it != 0 } * 4
            repeat(count) { duration += int(trun, q).toLong() and 0xFFFFFFFFL; q += per }
        } else duration = defaultDuration * count
        return start to duration
    }

    private fun mdhdTimescale(trak: ByteArray): Long? {
        val mdia = children(trak, 8).firstOrNull { it.type == "mdia" }?.let { slice(trak, it) } ?: return null
        val mdhd = children(mdia, 8).firstOrNull { it.type == "mdhd" }?.let { slice(mdia, it) } ?: return null
        val off = if (mdhd[8].toInt() == 1) 8 + 4 + 16 else 8 + 4 + 8
        return int(mdhd, off).toLong().takeIf { it > 0 }
    }

    // --- patching -----------------------------------------------------------------------------------------------

    private fun patchNextTrackId(mvhd: ByteArray) = mvhd.copyOf().also { putInt(it, it.size - 4, 3) }

    private fun patchTrex(trex: ByteArray, id: Int) = trex.copyOf().also { putInt(it, 12, id) }

    private fun patchTrack(trak: ByteArray, id: Int): ByteArray {
        val t = trak.copyOf()
        val tkhd = children(t, 8).firstOrNull { it.type == "tkhd" } ?: throw IOException("no tkhd")
        val o = tkhd.offset.toInt()
        val idAt = o + 12 + if (t[o + 8].toInt() == 1) 16 else 8
        putInt(t, idAt, id)
        return t
    }

    private fun patchMoof(moof: ByteArray, seq: Int, id: Int) {
        val kids = children(moof, 8)
        kids.first { it.type == "mfhd" }.let { putInt(moof, it.offset.toInt() + 12, seq) }
        val traf = kids.first { it.type == "traf" }
        val tfhd = childrenAt(moof, traf.offset.toInt() + 8, (traf.offset + traf.size).toInt()).first { it.type == "tfhd" }
        putInt(moof, tfhd.offset.toInt() + 12, id)
    }

    // --- box helpers --------------------------------------------------------------------------------------------

    private fun boxes(ch: FileChannel, from: Long, to: Long): List<Box> {
        val out = ArrayList<Box>()
        val head = ByteBuffer.allocate(16)
        var pos = from
        while (pos + 8 <= to) {
            head.clear(); head.limit(16)
            ch.read(head, pos)
            var size = head.getInt(0).toLong() and 0xFFFFFFFFL
            val type = String(head.array(), 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) { size = head.getLong(8); header = 16 }
            if (size == 0L) size = to - pos
            if (size < header || pos + size > to) throw IOException("bad box $type")
            out += Box(type, pos, size, header)
            pos += size
        }
        return out
    }

    private fun children(b: ByteArray, start: Int) = childrenAt(b, start, b.size)

    private fun childrenAt(b: ByteArray, start: Int, end: Int): List<Box> {
        val out = ArrayList<Box>()
        var p = start
        while (p + 8 <= end) {
            val size = int(b, p).toLong() and 0xFFFFFFFFL
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || p + size > end) break
            out += Box(type, p.toLong(), size, 8)
            p += size.toInt()
        }
        return out
    }

    private fun slice(b: ByteArray, box: Box) = b.copyOfRange(box.offset.toInt(), (box.offset + box.size).toInt())

    private fun bytes(ch: FileChannel, box: Box): ByteArray {
        if (box.size > 16 shl 20) throw IOException("box too big")
        return ByteArray(box.size.toInt()).also { readFully(ch, box.offset, it) }
    }

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val size = 8 + parts.sumOf { it.size }
        val buf = ByteBuffer.allocate(size).putInt(size).put(type.toByteArray(Charsets.ISO_8859_1))
        parts.forEach { buf.put(it) }
        return buf.array()
    }

    private fun readFully(ch: FileChannel, pos: Long, into: ByteArray) {
        val buf = ByteBuffer.wrap(into)
        var p = pos
        while (buf.hasRemaining()) { val n = ch.read(buf, p); if (n < 0) throw IOException("short read"); p += n }
    }

    private fun copy(src: FileChannel, pos: Long, size: Long, dst: FileChannel) {
        var done = 0L
        while (done < size) {
            val n = src.transferTo(pos + done, size - done, dst)
            if (n <= 0) throw IOException("copy failed")
            done += n
        }
    }

    private fun int(b: ByteArray, p: Int) =
        (b[p].toInt() and 0xFF shl 24) or (b[p + 1].toInt() and 0xFF shl 16) or (b[p + 2].toInt() and 0xFF shl 8) or (b[p + 3].toInt() and 0xFF)

    private fun long(b: ByteArray, p: Int) = (int(b, p).toLong() and 0xFFFFFFFFL shl 32) or (int(b, p + 4).toLong() and 0xFFFFFFFFL)

    private fun putInt(b: ByteArray, p: Int, v: Int) {
        b[p] = (v ushr 24).toByte(); b[p + 1] = (v ushr 16).toByte(); b[p + 2] = (v ushr 8).toByte(); b[p + 3] = v.toByte()
    }
}
