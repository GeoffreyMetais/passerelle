package fr.passerelle.client.core.data.demo

/**
 * Generates valid, self-contained uncompressed RGB PNG byte arrays in pure Kotlin
 * so demo photo thumbnails and full-screen image previews render natively without
 * requiring network fetches or bundled binary blobs.
 */
internal object DemoImageGenerator {

    enum class Scene {
        ALPS,
        SERVER_RACK,
        ARCHITECTURE_BOARD,
    }

    fun generatePng(
        scene: Scene,
        width: Int = 160,
        height: Int = 104,
    ): ByteArray {
        val raw = ByteArray(height * (1 + width * 3))
        var offset = 0
        for (y in 0 until height) {
            raw[offset++] = 0 // Filter type 0 (None)
            val ny = y.toFloat() / (height - 1).coerceAtLeast(1)
            for (x in 0 until width) {
                val nx = x.toFloat() / (width - 1).coerceAtLeast(1)
                val rgb = pixelColor(scene, nx, ny)
                raw[offset++] = ((rgb shr 16) and 0xFF).toByte()
                raw[offset++] = ((rgb shr 8) and 0xFF).toByte()
                raw[offset++] = (rgb and 0xFF).toByte()
            }
        }
        return encodePngRgb(width, height, raw)
    }

    private fun pixelColor(scene: Scene, nx: Float, ny: Float): Int = when (scene) {
        Scene.ALPS -> {
            val ridge1 = 0.52f + 0.16f * kotlin.math.sin((nx * 6.5f).toDouble()).toFloat()
            val ridge2 = 0.66f + 0.11f * kotlin.math.cos((nx * 9.0f + 1.2f).toDouble()).toFloat()
            val sunDist = kotlin.math.hypot((nx - 0.78f).toDouble(), (ny - 0.24f).toDouble()).toFloat()
            when {
                sunDist < 0.085f -> rgb(255, 241, 186)
                ny < ridge1 -> lerpRgb(rgb(30, 86, 174), rgb(162, 206, 248), (ny / 0.65f).coerceIn(0f, 1f))
                ny < ridge2 -> {
                    val snow = (ny - ridge1) < 0.055f && nx in 0.12f..0.88f
                    if (snow) rgb(236, 244, 255) else lerpRgb(rgb(64, 96, 138), rgb(41, 66, 98), ny)
                }
                else -> lerpRgb(rgb(34, 88, 76), rgb(18, 49, 48), ((ny - ridge2) / 0.35f).coerceIn(0f, 1f))
            }
        }

        Scene.SERVER_RACK -> {
            val bg = lerpRgb(rgb(15, 23, 42), rgb(28, 39, 64), ny)
            val inCabinet = nx in 0.16f..0.84f && ny in 0.12f..0.88f
            if (!inCabinet) {
                bg
            } else {
                val slot = ((ny - 0.12f) / 0.15f).toInt()
                val slotLocalY = ((ny - 0.12f) % 0.15f) / 0.15f
                if (slotLocalY < 0.15f || slotLocalY > 0.85f) {
                    rgb(12, 18, 32)
                } else if (nx in 0.22f..0.25f && slotLocalY in 0.35f..0.65f) {
                    if (slot % 2 == 0) rgb(52, 211, 153) else rgb(56, 189, 248)
                } else if (nx in 0.28f..0.30f && slotLocalY in 0.35f..0.65f) {
                    rgb(96, 165, 250)
                } else {
                    rgb(43, 56, 82)
                }
            }
        }

        Scene.ARCHITECTURE_BOARD -> {
            val grid = ((nx * 20).toInt() % 2 == 0 && (nx * 20) - (nx * 20).toInt() < 0.06f) ||
                ((ny * 13).toInt() % 2 == 0 && (ny * 13) - (ny * 13).toInt() < 0.06f)
            val inLeftBox = nx in 0.10f..0.34f && ny in 0.28f..0.68f
            val inCenterBox = nx in 0.40f..0.62f && ny in 0.22f..0.74f
            val inRightBox = nx in 0.68f..0.90f && ny in 0.30f..0.66f
            val onConnector = ny in 0.47f..0.51f && (nx in 0.34f..0.40f || nx in 0.62f..0.68f)
            when {
                inLeftBox -> rgb(29, 78, 216)
                inCenterBox -> rgb(15, 118, 110)
                inRightBox -> rgb(124, 58, 237)
                onConnector -> rgb(100, 116, 139)
                grid -> rgb(226, 234, 248)
                else -> rgb(245, 248, 255)
            }
        }
    }

    private fun rgb(r: Int, g: Int, b: Int): Int = ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun lerpRgb(a: Int, b: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val r = (((a shr 16) and 0xFF) + ((((b shr 16) and 0xFF) - ((a shr 16) and 0xFF)) * clamped)).toInt()
        val g = (((a shr 8) and 0xFF) + ((((b shr 8) and 0xFF) - ((a shr 8) and 0xFF)) * clamped)).toInt()
        val bl = ((a and 0xFF) + (((b and 0xFF) - (a and 0xFF)) * clamped)).toInt()
        return rgb(r, g, bl)
    }

    private fun encodePngRgb(width: Int, height: Int, rawScanlines: ByteArray): ByteArray {
        val signature = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        val ihdrData = ByteArray(13).apply {
            writeIntBE(this, 0, width)
            writeIntBE(this, 4, height)
            this[8] = 8 // bit depth
            this[9] = 2 // color type: Truecolor RGB
            this[10] = 0 // compression
            this[11] = 0 // filter
            this[12] = 0 // interlace
        }
        val zlibData = wrapZlibStored(rawScanlines)
        val ihdr = makeChunk("IHDR", ihdrData)
        val idat = makeChunk("IDAT", zlibData)
        val iend = makeChunk("IEND", ByteArray(0))

        return ByteArray(signature.size + ihdr.size + idat.size + iend.size).also { out ->
            var pos = 0
            signature.copyInto(out, pos); pos += signature.size
            ihdr.copyInto(out, pos); pos += ihdr.size
            idat.copyInto(out, pos); pos += idat.size
            iend.copyInto(out, pos)
        }
    }

    private fun wrapZlibStored(data: ByteArray): ByteArray {
        val maxBlock = 65535
        val blockCount = ((data.size + maxBlock - 1) / maxBlock).coerceAtLeast(1)
        val out = ByteArray(2 + data.size + blockCount * 5 + 4)
        var pos = 0
        // Zlib header: CMF=0x78 (deflate, 32K window), FLG=0x01 (check bits)
        out[pos++] = 0x78
        out[pos++] = 0x01

        var offset = 0
        for (i in 0 until blockCount) {
            val len = minOf(maxBlock, data.size - offset)
            val isFinal = (i == blockCount - 1)
            out[pos++] = if (isFinal) 1 else 0
            out[pos++] = (len and 0xFF).toByte()
            out[pos++] = ((len ushr 8) and 0xFF).toByte()
            val nlen = len.inv() and 0xFFFF
            out[pos++] = (nlen and 0xFF).toByte()
            out[pos++] = ((nlen ushr 8) and 0xFF).toByte()
            if (len > 0) {
                data.copyInto(out, pos, offset, offset + len)
                pos += len
                offset += len
            }
        }

        val adler = adler32(data)
        writeIntBE(out, pos, adler)
        return out
    }

    private fun makeChunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.encodeToByteArray()
        val chunk = ByteArray(4 + 4 + data.size + 4)
        writeIntBE(chunk, 0, data.size)
        typeBytes.copyInto(chunk, 4)
        data.copyInto(chunk, 8)
        val crc = crc32(chunk, 4, 4 + data.size)
        writeIntBE(chunk, 8 + data.size, crc)
        return chunk
    }

    private fun writeIntBE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }

    private fun adler32(data: ByteArray): Int {
        var a = 1
        var b = 0
        for (byte in data) {
            a = (a + (byte.toInt() and 0xFF)) % 65521
            b = (b + a) % 65521
        }
        return (b shl 16) or a
    }

    private val crcTable: IntArray = IntArray(256) { n ->
        var c = n
        repeat(8) {
            c = if ((c and 1) != 0) {
                (0xEDB88320.toInt()) xor (c ushr 1)
            } else {
                c ushr 1
            }
        }
        c
    }

    private fun crc32(buf: ByteArray, offset: Int, length: Int): Int {
        var c = -1
        for (i in offset until offset + length) {
            c = crcTable[(c xor (buf[i].toInt() and 0xFF)) and 0xFF] xor (c ushr 8)
        }
        return c xor -1
    }
}
