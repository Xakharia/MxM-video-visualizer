package com.example.remote

import kotlin.math.abs

/**
 * Pure Kotlin ISO/IEC 18004 QR Code Generator (Byte mode, EC Level L, Versions 1-10)
 * ported directly from src/utils/qrCode.ts. Works completely offline.
 */
object QrCodeGenerator {
    private data class VersionSpec(
        val version: Int,
        val dataCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val blocks: Int,
        val alignmentCenters: IntArray,
    )

    private val VERSION_SPECS = listOf(
        VersionSpec(1, 19, 7, 1, intArrayOf()),
        VersionSpec(2, 34, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 55, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 80, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 108, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 136, 18, 2, intArrayOf(6, 34)),
        VersionSpec(7, 156, 20, 2, intArrayOf(6, 22, 38)),
        VersionSpec(8, 194, 24, 2, intArrayOf(6, 24, 42)),
        VersionSpec(9, 232, 30, 2, intArrayOf(6, 26, 46)),
        VersionSpec(10, 274, 18, 4, intArrayOf(6, 28, 50)),
    )

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) {
            gfExp[i] = gfExp[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    private fun polyMul(p: IntArray, q: IntArray): IntArray {
        val res = IntArray(p.size + q.size - 1)
        for (i in p.indices) {
            for (j in q.indices) {
                res[i + j] = res[i + j] xor gfMul(p[i], q[j])
            }
        }
        return res
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var g = intArrayOf(1)
        for (i in 0 until degree) {
            g = polyMul(g, intArrayOf(1, gfExp[i]))
        }
        return g
    }

    private fun rsComputeEc(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGeneratorPoly(ecCount)
        val rem = IntArray(data.size + ecCount)
        data.copyInto(rem)
        for (i in data.indices) {
            val coef = rem[i]
            if (coef != 0) {
                for (j in gen.indices) {
                    rem[i + j] = rem[i + j] xor gfMul(gen[j], coef)
                }
            }
        }
        return rem.copyOfRange(data.size, rem.size)
    }

    private fun selectSpec(byteLen: Int): VersionSpec {
        for (spec in VERSION_SPECS) {
            val lenBits = if (spec.version <= 9) 8 else 16
            if (4 + lenBits + byteLen * 8 <= spec.dataCodewords * 8) return spec
        }
        return VERSION_SPECS.last()
    }

    private fun encodeDataBytes(text: String, spec: VersionSpec): IntArray {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val lenBits = if (spec.version <= 9) 8 else 16
        val maxBytes = (spec.dataCodewords * 8 - 4 - lenBits) / 8
        val payloadLen = minOf(utf8.size, maxBytes)

        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        pushBits(0b0100, 4)
        pushBits(payloadLen, lenBits)
        for (i in 0 until payloadLen) pushBits(utf8[i].toInt() and 0xFF, 8)

        val capBits = spec.dataCodewords * 8
        var term = 0
        while (term < 4 && bits.size < capBits) {
            bits.add(0); term++
        }
        while (bits.size % 8 != 0) bits.add(0)

        val codewords = ArrayList<Int>(spec.dataCodewords)
        var i = 0
        while (i < bits.size) {
            var b = 0
            for (j in 0 until 8) b = (b shl 1) or bits[i + j]
            codewords.add(b)
            i += 8
        }
        var toggle = true
        while (codewords.size < spec.dataCodewords) {
            codewords.add(if (toggle) 0xEC else 0x11)
            toggle = !toggle
        }
        return codewords.toIntArray()
    }

    private fun buildFinalCodewords(data: IntArray, spec: VersionSpec): IntArray {
        val blockCount = spec.blocks
        val shortLen = spec.dataCodewords / blockCount
        val longBlocks = spec.dataCodewords % blockCount

        val dataBlocks = ArrayList<IntArray>(blockCount)
        val ecBlocks = ArrayList<IntArray>(blockCount)
        var offset = 0
        for (b in 0 until blockCount) {
            val len = shortLen + if (b >= blockCount - longBlocks) 1 else 0
            val block = data.copyOfRange(offset, offset + len)
            offset += len
            dataBlocks.add(block)
            ecBlocks.add(rsComputeEc(block, spec.ecCodewordsPerBlock))
        }

        val out = ArrayList<Int>()
        val maxDataLen = shortLen + if (longBlocks > 0) 1 else 0
        for (i in 0 until maxDataLen) {
            for (block in dataBlocks) if (i < block.size) out.add(block[i])
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (ec in ecBlocks) if (i < ec.size) out.add(ec[i])
        }
        return out.toIntArray()
    }

    private fun bchFormatInfo(ecLevelBits: Int, mask: Int): Int {
        val data = (ecLevelBits shl 3) or mask
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if (((rem ushr i) and 1) != 0) rem = rem xor (0x537 shl (i - 10))
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun bchVersionInfo(version: Int): Int {
        var rem = version shl 12
        for (i in 17 downTo 12) {
            if (((rem ushr i) and 1) != 0) rem = rem xor (0x1f25 shl (i - 12))
        }
        return (version shl 12) or rem
    }

    private fun maskPredicate(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        7 -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> false
    }

    private fun computePenalty(m: Array<BooleanArray>): Int {
        val n = m.size
        var penalty = 0
        for (r in 0 until n) {
            var run = 1
            for (c in 1 until n) {
                if (m[r][c] == m[r][c - 1]) run++ else {
                    if (run >= 5) penalty += 3 + (run - 5); run = 1
                }
            }
            if (run >= 5) penalty += 3 + (run - 5)
        }
        for (c in 0 until n) {
            var run = 1
            for (r in 1 until n) {
                if (m[r][c] == m[r - 1][c]) run++ else {
                    if (run >= 5) penalty += 3 + (run - 5); run = 1
                }
            }
            if (run >= 5) penalty += 3 + (run - 5)
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = m[r][c]
                if (v == m[r][c + 1] && v == m[r + 1][c] && v == m[r + 1][c + 1]) penalty += 3
            }
        }
        var dark = 0
        for (r in 0 until n) for (c in 0 until n) if (m[r][c]) dark++
        val pct = (dark * 100.0) / (n * n)
        penalty += (abs(pct - 50.0) / 5.0).toInt() * 10
        return penalty
    }

    fun generateMatrix(text: String): Array<BooleanArray> {
        val byteLen = text.toByteArray(Charsets.UTF_8).size
        val spec = selectSpec(byteLen)
        val size = 17 + spec.version * 4
        val allBytes = buildFinalCodewords(encodeDataBytes(text, spec), spec)

        val bits = BooleanArray(allBytes.size * 8)
        for (idx in allBytes.indices) {
            for (i in 0..7) {
                bits[idx * 8 + i] = ((allBytes[idx] ushr (7 - i)) and 1) == 1
            }
        }

        val base = Array(size) { BooleanArray(size) }
        val reserved = Array(size) { BooleanArray(size) }
        fun setMod(r: Int, c: Int, v: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                base[r][c] = v
                reserved[r][c] = true
            }
        }

        fun drawFinder(topR: Int, leftC: Int) {
            for (r in -1..7) for (c in -1..7) {
                val nr = topR + r
                val nc = leftC + c
                if (nr !in 0 until size || nc !in 0 until size) continue
                val inOuter = r in 0..6 && c in 0..6
                val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                val isCore = r in 2..4 && c in 2..4
                setMod(nr, nc, inOuter && (isBorder || isCore))
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        for (r0 in spec.alignmentCenters) {
            for (c0 in spec.alignmentCenters) {
                if (reserved[r0][c0]) continue
                for (r in -2..2) for (c in -2..2) {
                    setMod(r0 + r, c0 + c, maxOf(abs(r), abs(c)) != 1)
                }
            }
        }

        for (i in 8 until size - 8) {
            val dark = i % 2 == 0
            if (!reserved[6][i]) setMod(6, i, dark)
            if (!reserved[i][6]) setMod(i, 6, dark)
        }
        setMod(size - 8, 8, true)

        for (i in 0 until 9) if (i != 6) {
            reserved[8][i] = true
            reserved[i][8] = true
        }
        for (i in 0 until 8) {
            reserved[8][size - 1 - i] = true
            if (i < 7) reserved[size - 1 - i][8] = true
        }
        if (spec.version >= 7) {
            val vBits = bchVersionInfo(spec.version)
            for (i in 0 until 18) {
                val bit = ((vBits ushr i) and 1) == 1
                val a = i / 3
                val b = i % 3
                setMod(a, size - 11 + b, bit)
                setMod(size - 11 + b, a, bit)
            }
        }

        var bitIdx = 0
        var goingUp = true
        var col = size - 1
        while (col >= 1) {
            if (col == 6) col--
            for (i in 0 until size) {
                val r = if (goingUp) size - 1 - i else i
                for (dc in 0..1) {
                    val c = col - dc
                    if (!reserved[r][c]) {
                        base[r][c] = if (bitIdx < bits.size) bits[bitIdx++] else false
                    }
                }
            }
            goingUp = !goingUp
            col -= 2
        }

        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = base
        for (mask in 0..7) {
            val cand = Array(size) { r -> base[r].copyOf() }
            for (r in 0 until size) for (c in 0 until size) {
                if (!reserved[r][c] && maskPredicate(mask, r, c)) cand[r][c] = !cand[r][c]
            }
            val fmt = bchFormatInfo(0b01, mask)
            for (i in 0 until 15) {
                val bit = ((fmt ushr i) and 1) == 1
                if (i < 6) cand[i][8] = bit
                else if (i < 8) cand[i + 1][8] = bit
                else cand[size - 15 + i][8] = bit

                if (i < 8) cand[8][size - i - 1] = bit
                else if (i < 9) cand[8][15 - i] = bit
                else cand[8][15 - i - 1] = bit
            }
            val pen = computePenalty(cand)
            if (pen < bestPenalty) {
                bestPenalty = pen
                bestMatrix = cand
            }
        }
        return bestMatrix
    }
}
