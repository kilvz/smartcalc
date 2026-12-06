package com.smarcalc.not.util

import java.io.BufferedOutputStream
import java.io.OutputStream

/**
 * Encoder GIF89a animasi murni (tanpa dependensi Android) supaya bisa diuji di JVM.
 * Palet tetap 3-3-2 (256 warna) + dithering Bayer 4x4 ringan, kompresi LZW standar
 * dengan sub-blok maks 255 byte dan ekstensi NETSCAPE2.0 (loop tak hingga).
 */
object GifEncoder {

    fun palette332(): IntArray = IntArray(256) { i ->
        val r = ((i shr 5) and 7) * 255 / 7
        val g = ((i shr 2) and 7) * 255 / 7
        val b = (i and 3) * 255 / 3
        (r shl 16) or (g shl 8) or b
    }

    private val BAYER4 = intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5
    )

    /** Kuantisasi piksel RGB (0xRRGGBB) ke indeks palet 3-3-2 dengan dither Bayer. */
    fun quantize(pixels: IntArray, width: Int, height: Int): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val px = pixels[y * width + x]
                val t = BAYER4[(y and 3) * 4 + (x and 3)] / 15f - 0.5f
                var r = ((px shr 16) and 0xFF) + (t * 36.4f).toInt()
                var g = ((px shr 8) and 0xFF) + (t * 36.4f).toInt()
                var b = (px and 0xFF) + (t * 85f).toInt()
                if (r < 0) r = 0 else if (r > 255) r = 255
                if (g < 0) g = 0 else if (g > 255) g = 255
                if (b < 0) b = 0 else if (b > 255) b = 255
                val ri = ((r * 7 + 128) / 255).coerceIn(0, 7)
                val gi = ((g * 7 + 128) / 255).coerceIn(0, 7)
                val bi = ((b * 3 + 128) / 255).coerceIn(0, 3)
                out[y * width + x] = (ri shl 5) or (gi shl 2) or bi
            }
        }
        return out
    }

    fun write(outStream: OutputStream, width: Int, height: Int, frames: List<IntArray>, delayCs: Int) {
        val o = BufferedOutputStream(outStream)
        o.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(o, width)
        writeShort(o, height)
        o.write(0x70) // resolusi warna 7, tanpa GCT
        o.write(0)
        o.write(0)
        // NETSCAPE2.0 looping tak hingga
        o.write(0x21)
        o.write(0xFF)
        o.write(11)
        o.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        o.write(3)
        o.write(1)
        writeShort(o, 0)
        o.write(0)

        val palette = palette332()
        val lct = ByteArray(256 * 3)
        for (i in 0 until 256) {
            lct[i * 3] = ((palette[i] shr 16) and 0xFF).toByte()
            lct[i * 3 + 1] = ((palette[i] shr 8) and 0xFF).toByte()
            lct[i * 3 + 2] = (palette[i] and 0xFF).toByte()
        }

        for (frame in frames) {
            // Graphic Control Extension: disposal=1 (do not dispose)
            o.write(0x21)
            o.write(0xF9)
            o.write(4)
            o.write(0x04)
            writeShort(o, delayCs)
            o.write(0)
            o.write(0)
            // Image descriptor + local color table 256
            o.write(0x2C)
            writeShort(o, 0)
            writeShort(o, 0)
            writeShort(o, width)
            writeShort(o, height)
            o.write(0x87)
            o.write(lct)
            o.write(8) // LZW minimum code size
            Lzw(o).compress(frame)
        }
        o.write(0x3B)
        o.flush()
    }

    private fun writeShort(o: OutputStream, v: Int) {
        o.write(v and 0xFF)
        o.write((v shr 8) and 0xFF)
    }

    /**
     * Kompresor LZW GIF. Ukuran kode mengikuti cermin dekoder (decNext): dekoder
     * menaikkan codeSize setelah menambah entri yang membuat next index mencapai
     * batas daya dua berikutnya. Dengan meniru persis perilaku itu, encoder dan
     * dekoder (Skia/ImageIO/browser) tetap sinkron.
     */
    private class Lzw(private val out: OutputStream) {
        private var bitBuf = 0L
        private var bitCnt = 0
        private val block = ByteArray(255)
        private var blockLen = 0

        private var codeSize = 9
        private var decNext = 258
        private var firstAfterClear = true
        private var nextCode = 258
        private val dict = HashMap<Int, Int>()

        private fun writeBits(code: Int, bits: Int) {
            bitBuf = bitBuf or (code.toLong() shl bitCnt)
            bitCnt += bits
            while (bitCnt >= 8) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                bitBuf = bitBuf ushr 8
                bitCnt -= 8
                if (blockLen == 255) flushBlock()
            }
        }

        private fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        private fun emit(code: Int) {
            writeBits(code, codeSize)
            when (code) {
                256 -> {
                    decNext = 258
                    codeSize = 9
                    firstAfterClear = true
                }
                257 -> Unit
                else -> {
                    if (firstAfterClear) {
                        firstAfterClear = false
                    } else {
                        decNext++
                        if (decNext >= (1 shl codeSize) && codeSize < 12) codeSize++
                    }
                }
            }
        }

        fun compress(indices: IntArray) {
            if (indices.isEmpty()) return
            dict.clear()
            nextCode = 258
            codeSize = 9
            decNext = 258
            firstAfterClear = true
            emit(256)
            var prefix = indices[0]
            for (idx in 1 until indices.size) {
                val k = indices[idx]
                val key = (prefix shl 8) or k
                val found = dict[key]
                if (found != null) {
                    prefix = found
                    continue
                }
                emit(prefix)
                if (nextCode < 4096) {
                    dict[key] = nextCode++
                } else {
                    emit(256)
                    dict.clear()
                    nextCode = 258
                }
                prefix = k
            }
            emit(prefix)
            emit(257)
            if (bitCnt > 0) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                bitBuf = 0L
                bitCnt = 0
            }
            flushBlock()
            out.write(0) // block terminator (wajib di akhir data gambar)
        }
    }
}
