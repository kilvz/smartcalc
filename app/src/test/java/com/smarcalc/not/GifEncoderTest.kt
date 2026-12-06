package com.smarcalc.not

import com.smarcalc.not.util.GifEncoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class GifEncoderTest {

    /** Dekoder GIF/LZW independen (dari spesifikasi) untuk memvalidasi hasil encoder. */
    private fun decodeAllFrames(bytes: ByteArray, width: Int, height: Int): List<IntArray> {
        var pos = 13 // header (6) + logical screen descriptor (7)
        val packedLsd = bytes[10].toInt() and 0xFF
        if (packedLsd and 0x80 != 0) pos += 3 * (1 shl ((packedLsd and 0x07) + 1))
        val frames = mutableListOf<IntArray>()
        fun skipSubBlocks() {
            while (true) {
                val sz = bytes[pos++].toInt() and 0xFF
                if (sz == 0) break
                pos += sz
            }
        }
        while (pos < bytes.size) {
            when (bytes[pos].toInt() and 0xFF) {
                0x21 -> {
                    val label = bytes[pos + 1].toInt() and 0xFF
                    pos += 2
                    if (label == 0xF9) {
                        val sz = bytes[pos++].toInt() and 0xFF
                        pos += sz + 1 // data + block terminator
                    } else {
                        // application/comment/plaintext: satu blok ukuran tetap lalu sub-blok
                        val sz = bytes[pos++].toInt() and 0xFF
                        pos += sz
                        skipSubBlocks()
                    }
                }
                0x2C -> {
                    val fw = (bytes[pos + 5].toInt() and 0xFF) or ((bytes[pos + 6].toInt() and 0xFF) shl 8)
                    val fh = (bytes[pos + 7].toInt() and 0xFF) or ((bytes[pos + 8].toInt() and 0xFF) shl 8)
                    val packed = bytes[pos + 9].toInt() and 0xFF
                    pos += 10
                    if (packed and 0x80 != 0) pos += 3 * (1 shl ((packed and 0x07) + 1))
                    val minCode = bytes[pos++].toInt() and 0xFF
                    val data = mutableListOf<Byte>()
                    while (true) {
                        val sz = bytes[pos++].toInt() and 0xFF
                        if (sz == 0) break
                        for (i in 0 until sz) data.add(bytes[pos++])
                    }
                    assertEquals(width, fw)
                    assertEquals(height, fh)
                    frames.add(lzwDecode(data.toByteArray(), minCode, fw * fh))
                }
                0x3B -> break
                else -> break
            }
        }
        return frames
    }

    private fun lzwDecode(data: ByteArray, minCode: Int, expected: Int): IntArray {
        var bitPos = 0
        fun read(bits: Int): Int? {
            if (bitPos + bits > data.size * 8) return null
            var v = 0
            for (i in 0 until bits) {
                val byteIdx = (bitPos + i) / 8
                val bitIdx = (bitPos + i) % 8
                if (((data[byteIdx].toInt() and 0xFF) shr bitIdx) and 1 == 1) v = v or (1 shl i)
            }
            bitPos += bits
            return v
        }
        val clear = 1 shl minCode
        val eoi = clear + 1
        var dict: MutableList<ByteArray> = mutableListOf()
        fun reset() {
            dict = MutableList(clear) { byteArrayOf(it.toByte()) }
            dict.add(byteArrayOf()) // clear
            dict.add(byteArrayOf()) // eoi
        }
        reset()
        var codeSize = minCode + 1
        var prev: ByteArray? = null
        val out = mutableListOf<Byte>()
        while (true) {
            val code = read(codeSize) ?: break
            if (code == clear) {
                reset()
                codeSize = minCode + 1
                prev = null
                continue
            }
            if (code == eoi) break
            val entry: ByteArray = if (code < dict.size) dict[code]
            else prev!! + byteArrayOf(prev!![0])
            for (b in entry) out.add(b)
            if (prev != null) {
                dict.add(prev!! + byteArrayOf(entry[0]))
                if (dict.size == (1 shl codeSize) && codeSize < 12) codeSize++
            }
            prev = entry
        }
        return IntArray(expected) { out[it].toInt() and 0xFF }
    }

    @Test
    fun encodedGifDecodesToSameIndices() {
        val w = 48
        val h = 32
        val px1 = IntArray(w * h) { i ->
            val x = i % w
            val r = x * 255 / (w - 1)
            (r shl 16) or (255 - r)
        }
        val px2 = IntArray(w * h) { 0x00C000 }
        val f1 = GifEncoder.quantize(px1, w, h)
        val f2 = GifEncoder.quantize(px2, w, h)

        val bos = ByteArrayOutputStream()
        GifEncoder.write(bos, w, h, listOf(f1, f2), delayCs = 10)
        val bytes = bos.toByteArray()
        assertEquals('G', bytes[0].toInt().toChar())
        assertEquals('I', bytes[1].toInt().toChar())
        assertEquals('F', bytes[2].toInt().toChar())

        val decoded = decodeAllFrames(bytes, w, h)
        assertEquals(2, decoded.size)
        assertArrayEquals(f1, decoded[0])
        assertArrayEquals(f2, decoded[1])
    }

    /** Frame lebih besar memvalidasi pertumbuhan ukuran kode LZW (9->12 bit). */
    @Test
    fun largeFrameCrossesCodeSizeBoundaries() {
        val w = 201
        val h = 151
        val px = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val r = x * 255 / w
            val g = y * 255 / h
            val b = ((x + y) % 97 * 2).coerceAtMost(255)
            (r shl 16) or (g shl 8) or b
        }
        val frame = GifEncoder.quantize(px, w, h)
        val bos = ByteArrayOutputStream()
        GifEncoder.write(bos, w, h, listOf(frame), delayCs = 8)
        val decoded = decodeAllFrames(bos.toByteArray(), w, h)
        assertEquals(1, decoded.size)
        assertArrayEquals(frame, decoded[0])
    }
}
