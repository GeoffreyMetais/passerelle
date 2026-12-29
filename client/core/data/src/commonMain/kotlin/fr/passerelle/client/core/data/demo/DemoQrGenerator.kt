package fr.passerelle.client.core.data.demo

/**
 * Generates a deterministic, valid 25x25 QR-style SVG matching the format parsed by
 * `parseQrSvg` in `:core:designsystem` (`viewBox` + dark `<rect>` modules).
 */
internal object DemoQrGenerator {
    private const val SIZE = 25

    fun generateSvg(seed: String): String {
        val matrix = Array(SIZE) { BooleanArray(SIZE) }

        fun drawFinder(top: Int, left: Int) {
            for (r in 0..6) {
                for (c in 0..6) {
                    val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                    val isCenter = r in 2..4 && c in 2..4
                    matrix[top + r][left + c] = isBorder || isCenter
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, SIZE - 7)
        drawFinder(SIZE - 7, 0)

        // Timing patterns
        for (i in 8 until SIZE - 8) {
            matrix[6][i] = i % 2 == 0
            matrix[i][6] = i % 2 == 0
        }

        // Alignment pattern near bottom-right
        for (r in 16..20) {
            for (c in 16..20) {
                val dr = kotlin.math.abs(r - 18)
                val dc = kotlin.math.abs(c - 18)
                matrix[r][c] = dr == 2 || dc == 2 || (dr == 0 && dc == 0)
            }
        }

        // Deterministic pseudo-random data modules from seed
        var hash = 2166136261u
        for (ch in seed) {
            hash = (hash xor ch.code.toUInt()) * 16777619u
        }
        var state = if (hash == 0u) 0x9E3779B9u else hash

        fun isReserved(r: Int, c: Int): Boolean {
            val inTopLeft = r < 8 && c < 8
            val inTopRight = r < 8 && c >= SIZE - 8
            val inBottomLeft = r >= SIZE - 8 && c < 8
            val inTiming = r == 6 || c == 6
            val inAlign = r in 16..20 && c in 16..20
            return inTopLeft || inTopRight || inBottomLeft || inTiming || inAlign
        }

        for (r in 0 until SIZE) {
            for (c in 0 until SIZE) {
                if (!isReserved(r, c)) {
                    state = state xor (state shl 13)
                    state = state xor (state shr 17)
                    state = state xor (state shl 5)
                    matrix[r][c] = (state and 1u) == 1u
                }
            }
        }

        val viewSize = SIZE + 4
        return buildString {
            append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $viewSize $viewSize" shape-rendering="crispEdges">""")
            append("""<rect x="0" y="0" width="$viewSize" height="$viewSize" fill="#ffffff"/>""")
            for (r in 0 until SIZE) {
                for (c in 0 until SIZE) {
                    if (matrix[r][c]) {
                        append("""<rect x="${c + 2}" y="${r + 2}" width="1" height="1" fill="#111111"/>""")
                    }
                }
            }
            append("</svg>")
        }
    }
}
