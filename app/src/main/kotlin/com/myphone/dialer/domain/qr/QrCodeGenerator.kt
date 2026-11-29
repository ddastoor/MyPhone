package com.myphone.dialer.domain.qr

import kotlin.math.abs

data class QrMatrix(
    val size: Int,
    val modules: BooleanArray,
) {
    fun get(x: Int, y: Int): Boolean {
        if (x !in 0 until size || y !in 0 until size) return false
        return modules[y * size + x]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrMatrix) return false
        return size == other.size && modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int = 31 * size + modules.contentHashCode()
}

/**
 * Pure-Kotlin offline ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level M, Versions 1..15)
 * and vCard 3.0 payload formatter. Zero network or third-party dependencies.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val group1Blocks: Int,
        val group1DataCodewords: Int,
        val group2Blocks: Int,
        val group2DataCodewords: Int,
        val remainderBits: Int,
        val alignmentCenters: IntArray,
    ) {
        val totalDataCodewords: Int
            get() = group1Blocks * group1DataCodewords + group2Blocks * group2DataCodewords
    }

    // ISO/IEC 18004 Table 9 & Table E.1 for Versions 1..15, Error Correction Level M
    private val LEVEL_M_SPECS = listOf(
        VersionSpec(1, 26, 10, 1, 16, 0, 0, 0, intArrayOf()),
        VersionSpec(2, 44, 16, 1, 28, 0, 0, 7, intArrayOf(6, 18)),
        VersionSpec(3, 70, 26, 1, 44, 0, 0, 7, intArrayOf(6, 22)),
        VersionSpec(4, 100, 18, 2, 32, 0, 0, 7, intArrayOf(6, 26)),
        VersionSpec(5, 134, 24, 2, 43, 0, 0, 7, intArrayOf(6, 30)),
        VersionSpec(6, 172, 16, 4, 27, 0, 0, 7, intArrayOf(6, 34)),
        VersionSpec(7, 196, 18, 4, 31, 0, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 242, 22, 2, 38, 2, 39, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 292, 22, 3, 36, 2, 37, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 346, 26, 4, 43, 1, 44, 0, intArrayOf(6, 28, 50)),
        VersionSpec(11, 404, 30, 1, 50, 4, 51, 0, intArrayOf(6, 30, 54)),
        VersionSpec(12, 466, 22, 6, 36, 2, 37, 0, intArrayOf(6, 32, 58)),
        VersionSpec(13, 532, 22, 8, 37, 1, 38, 0, intArrayOf(6, 34, 62)),
        VersionSpec(14, 581, 24, 4, 40, 5, 41, 3, intArrayOf(6, 26, 46, 66)),
        VersionSpec(15, 655, 24, 5, 41, 5, 42, 3, intArrayOf(6, 26, 48, 70)),
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) {
                x = x xor 0x11D
            }
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    fun buildVCard30(
        displayName: String,
        phones: List<Pair<String, String>>,
        email: String = "",
        notes: String = "",
    ): String {
        val sb = StringBuilder()
        val cleanName = escapeVCardValue(displayName.trim().ifEmpty { "Contact" })
        sb.append("BEGIN:VCARD\n")
        sb.append("VERSION:3.0\n")
        sb.append("FN:").append(cleanName).append('\n')
        sb.append("N:").append(cleanName).append(";;;;\n")
        for ((number, label) in phones) {
            val cleanNumber = number.trim()
            if (cleanNumber.isEmpty()) continue
            val typeToken = label.trim().uppercase().replace(Regex("[^A-Z0-9]"), "").ifEmpty { "CELL" }
            sb.append("TEL;TYPE=").append(typeToken).append(':').append(cleanNumber).append('\n')
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isNotEmpty()) {
            sb.append("EMAIL:").append(escapeVCardValue(cleanEmail)).append('\n')
        }
        val cleanNotes = notes.trim()
        if (cleanNotes.isNotEmpty()) {
            sb.append("NOTE:").append(escapeVCardValue(cleanNotes)).append('\n')
        }
        sb.append("END:VCARD")
        return sb.toString()
    }

    private fun escapeVCardValue(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")

    fun encode(content: String): QrMatrix {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val spec = selectVersion(bytes.size)
        val dataCodewords = encodeDataCodewords(bytes, spec)
        val interleaved = buildInterleavedCodewords(dataCodewords, spec)
        val allBits = toBitStream(interleaved, spec.remainderBits)

        val size = 17 + 4 * spec.version
        val isFunction = BooleanArray(size * size)
        val baseModules = BooleanArray(size * size)

        placeFunctionPatterns(spec, size, baseModules, isFunction)
        placeDataBits(allBits, size, baseModules, isFunction)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = BooleanArray(size * size)

        for (mask in 0 until 8) {
            val candidate = baseModules.copyOf()
            applyMask(mask, size, candidate, isFunction)
            placeFormatInfo(mask, size, candidate)
            if (spec.version >= 7) {
                placeVersionInfo(spec.version, size, candidate)
            }
            val penalty = computePenalty(size, candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }
        @Suppress("UNUSED_VARIABLE")
        val chosenMask = bestMask
        return QrMatrix(size = size, modules = bestModules)
    }

    private fun selectVersion(byteCount: Int): VersionSpec {
        for (spec in LEVEL_M_SPECS) {
            val countIndicatorBits = if (spec.version <= 9) 8 else 16
            val totalDataBits = spec.totalDataCodewords * 8
            val requiredBits = 4 + countIndicatorBits + byteCount * 8
            if (requiredBits <= totalDataBits) return spec
        }
        throw IllegalArgumentException("Payload too large (${byteCount} bytes) for QR Version 15-M")
    }

    private fun encodeDataCodewords(bytes: ByteArray, spec: VersionSpec): IntArray {
        val totalBits = spec.totalDataCodewords * 8
        val bits = ArrayList<Int>(totalBits)

        fun appendBits(value: Int, length: Int) {
            for (i in (length - 1) downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }

        // Byte mode = 0100
        appendBits(0b0100, 4)
        val countBits = if (spec.version <= 9) 8 else 16
        appendBits(bytes.size, countBits)
        for (b in bytes) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        // Terminator up to 4 zero bits
        val remaining = totalBits - bits.size
        val terminator = remaining.coerceAtMost(4)
        repeat(terminator) { bits.add(0) }

        // Pad to byte boundary
        while (bits.size % 8 != 0) {
            bits.add(0)
        }

        // Pad codewords alternating 0xEC and 0x11
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (bits.size < totalBits) {
            appendBits(padBytes[padIdx % 2], 8)
            padIdx++
        }

        val out = IntArray(spec.totalDataCodewords)
        for (i in out.indices) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i * 8 + b]
            }
            out[i] = v
        }
        return out
    }

    private fun buildInterleavedCodewords(data: IntArray, spec: VersionSpec): IntArray {
        val totalBlocks = spec.group1Blocks + spec.group2Blocks
        val dataBlocks = ArrayList<IntArray>(totalBlocks)
        val ecBlocks = ArrayList<IntArray>(totalBlocks)
        val generator = rsGeneratorPoly(spec.ecCodewordsPerBlock)

        var offset = 0
        repeat(spec.group1Blocks) {
            val block = data.copyOfRange(offset, offset + spec.group1DataCodewords)
            offset += spec.group1DataCodewords
            dataBlocks.add(block)
            ecBlocks.add(rsComputeRemainder(block, generator, spec.ecCodewordsPerBlock))
        }
        repeat(spec.group2Blocks) {
            val block = data.copyOfRange(offset, offset + spec.group2DataCodewords)
            offset += spec.group2DataCodewords
            dataBlocks.add(block)
            ecBlocks.add(rsComputeRemainder(block, generator, spec.ecCodewordsPerBlock))
        }

        val result = IntArray(spec.totalCodewords)
        var outIdx = 0
        val maxDataLen = maxOf(spec.group1DataCodewords, spec.group2DataCodewords)
        for (i in 0 until maxDataLen) {
            for (b in 0 until totalBlocks) {
                if (i < dataBlocks[b].size) {
                    result[outIdx++] = dataBlocks[b][i]
                }
            }
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (b in 0 until totalBlocks) {
                result[outIdx++] = ecBlocks[b][i]
            }
        }
        return result
    }

    private fun rsMultiply(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor rsMultiply(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun rsComputeRemainder(data: IntArray, generator: IntArray, ecCount: Int): IntArray {
        val rem = IntArray(ecCount)
        for (d in data) {
            val factor = d xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor rsMultiply(generator[i + 1], factor)
            }
        }
        return rem
    }

    private fun toBitStream(codewords: IntArray, remainderBits: Int): BooleanArray {
        val out = BooleanArray(codewords.size * 8 + remainderBits)
        var idx = 0
        for (cw in codewords) {
            for (b in 7 downTo 0) {
                out[idx++] = ((cw ushr b) and 1) != 0
            }
        }
        return out
    }

    private fun setFunc(
        x: Int,
        y: Int,
        dark: Boolean,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray,
    ) {
        if (x !in 0 until size || y !in 0 until size) return
        val idx = y * size + x
        modules[idx] = dark
        isFunction[idx] = true
    }

    private fun placeFunctionPatterns(
        spec: VersionSpec,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray,
    ) {
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val x = cx + dx
                    val y = cy + dy
                    if (x !in 0 until size || y !in 0 until size) continue
                    val dist = maxOf(abs(dx), abs(dy))
                    val dark = dist != 2 && dist != 4
                    setFunc(x, y, dark, size, modules, isFunction)
                }
            }
        }

        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Timing patterns
        for (i in 8 until (size - 8)) {
            val dark = (i % 2) == 0
            setFunc(i, 6, dark, size, modules, isFunction)
            setFunc(6, i, dark, size, modules, isFunction)
        }

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (cy in centers) {
            for (cx in centers) {
                if (isFunction[cy * size + cx]) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(abs(dx), abs(dy))
                        setFunc(cx + dx, cy + dy, dist != 1, size, modules, isFunction)
                    }
                }
            }
        }

        // Dark module
        setFunc(8, 4 * spec.version + 9, true, size, modules, isFunction)

        // Reserve format info areas
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false, size, modules, isFunction)
                setFunc(i, 8, false, size, modules, isFunction)
            }
        }
        for (i in (size - 8) until size) {
            setFunc(8, i, false, size, modules, isFunction)
            setFunc(i, 8, false, size, modules, isFunction)
        }

        // Reserve version info areas for version >= 7
        if (spec.version >= 7) {
            for (a in 0 until 6) {
                for (b in 0 until 3) {
                    setFunc(size - 11 + b, a, false, size, modules, isFunction)
                    setFunc(a, size - 11 + b, false, size, modules, isFunction)
                }
            }
        }
    }

    private fun placeDataBits(
        bits: BooleanArray,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray,
    ) {
        var bitIdx = 0
        var upward = true
        var col = size - 1
        while (col > 0) {
            if (col == 6) col--
            for (step in 0 until size) {
                val y = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val x = col - dx
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        modules[idx] = if (bitIdx < bits.size) bits[bitIdx++] else false
                    }
                }
            }
            upward = !upward
            col -= 2
        }
    }

    private fun applyMask(
        mask: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray,
    ) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunction[idx]) continue
                val invert = when (mask) {
                    0 -> ((x + y) % 2) == 0
                    1 -> (y % 2) == 0
                    2 -> (x % 3) == 0
                    3 -> ((x + y) % 3) == 0
                    4 -> (((y / 2) + (x / 3)) % 2) == 0
                    5 -> (((x * y) % 2) + ((x * y) % 3)) == 0
                    6 -> ((((x * y) % 2) + ((x * y) % 3)) % 2) == 0
                    7 -> ((((x + y) % 2) + ((x * y) % 3)) % 2) == 0
                    else -> false
                }
                if (invert) {
                    modules[idx] = !modules[idx]
                }
            }
        }
    }

    private fun placeFormatInfo(mask: Int, size: Int, modules: BooleanArray) {
        // Level M = 00 in 2-bit EC level indicator (00_xxx)
        val data = mask and 0x07 // 00_xxx
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) {
            modules[i * size + 8] = ((bits ushr i) and 1) != 0
        }
        modules[7 * size + 8] = ((bits ushr 6) and 1) != 0
        modules[8 * size + 8] = ((bits ushr 7) and 1) != 0
        modules[8 * size + 7] = ((bits ushr 8) and 1) != 0
        for (i in 9..14) {
            modules[8 * size + (14 - i)] = ((bits ushr i) and 1) != 0
        }

        for (i in 0..7) {
            modules[8 * size + (size - 1 - i)] = ((bits ushr i) and 1) != 0
        }
        for (i in 8..14) {
            modules[(size - 15 + i) * size + 8] = ((bits ushr i) and 1) != 0
        }
        modules[(size - 8) * size + 8] = true
    }

    private fun placeVersionInfo(version: Int, size: Int, modules: BooleanArray) {
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor (((rem ushr 11) and 1) * 0x1F25)
        }
        val bits = (version shl 12) or rem
        for (i in 0 until 18) {
            val dark = ((bits ushr i) and 1) != 0
            val a = size - 11 + (i % 3)
            val b = i / 3
            modules[b * size + a] = dark
            modules[a * size + b] = dark
        }
    }

    private fun computePenalty(size: Int, modules: BooleanArray): Int {
        var penalty = 0

        // Rule 1: 5+ consecutive same-color modules in row or column
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // Rule 2: 2x2 blocks
        for (y in 0 until (size - 1)) {
            for (x in 0 until (size - 1)) {
                val c = modules[y * size + x]
                if (modules[y * size + x + 1] == c &&
                    modules[(y + 1) * size + x] == c &&
                    modules[(y + 1) * size + x + 1] == c
                ) {
                    penalty += 3
                }
            }
        }

        // Rule 3: 1:1:3:1:1 finder-like pattern with 4 light modules on either side
        fun countFinderRuns(line: BooleanArray): Int {
            var p = 0
            for (i in 0..(line.size - 11)) {
                val patternA = line[i] && !line[i + 1] && line[i + 2] && line[i + 3] && line[i + 4] &&
                    !line[i + 5] && line[i + 6] && !line[i + 7] && !line[i + 8] && !line[i + 9] && !line[i + 10]
                val patternB = !line[i] && !line[i + 1] && !line[i + 2] && !line[i + 3] && line[i + 4] &&
                    !line[i + 5] && line[i + 6] && line[i + 7] && line[i + 8] && !line[i + 9] && line[i + 10]
                if (patternA || patternB) p += 40
            }
            return p
        }
        val rowBuf = BooleanArray(size)
        val colBuf = BooleanArray(size)
        for (i in 0 until size) {
            for (j in 0 until size) {
                rowBuf[j] = modules[i * size + j]
                colBuf[j] = modules[j * size + i]
            }
            penalty += countFinderRuns(rowBuf) + countFinderRuns(colBuf)
        }

        // Rule 4: dark module ratio deviation from 50%
        var darkCount = 0
        for (m in modules) if (m) darkCount++
        val total = size * size
        val percent = (darkCount * 100) / total
        val prev5 = (percent / 5) * 5
        val next5 = prev5 + 5
        penalty += minOf(abs(prev5 - 50) / 5, abs(next5 - 50) / 5) * 10

        return penalty
    }
}
