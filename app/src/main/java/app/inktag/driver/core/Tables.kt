package app.inktag.driver.core

import java.io.ByteArrayInputStream
import java.io.DataInputStream

/** Port of `com.tnepd.ImageProcess.DitherPalette` (mutable bit-remap flag kept, palettes are shared). */
class DitherPalette(
    val name: String,
    private val colors: List<Int>,
    private val colorWeight: List<Float>?,
    private val rawIndex: List<Int>,
    private val rawBitw: Int,
    private val txIndex: List<Int>?,
    private val txBitw: Int,
    val gamma: Float,
) {
    @Volatile
    private var useBitRemap = false

    fun enableBitRemap() { useBitRemap = true }
    fun disableBitRemap() { useBitRemap = false }

    fun getBitwidth(): Int = if (useBitRemap) txBitw else rawBitw
    fun getRawBitwidth(): Int = rawBitw
    fun getTxBitwidth(): Int = txBitw
    fun isSupportBitRemap(): Boolean = txBitw != 0

    /** Palette colour list without forced alpha (as stored). */
    fun rawColors(): List<Int> = colors

    fun getColorID(color: Int): Int {
        val idx = colors.indexOf(color)
        if (idx == -1) return -1
        return if (useBitRemap) txIndex!![idx] else rawIndex[idx]
    }

    fun getColorIDbyIndex(i: Int): Int = if (useBitRemap) txIndex!![i] else rawIndex[i]

    fun getColorValue(id: Int): Int {
        val idx = if (useBitRemap) txIndex!!.indexOf(id) else rawIndex.indexOf(id)
        if (idx == -1) return -1
        return colors[idx] or -0x1000000
    }

    fun getColorWeight(): FloatArray {
        val out = FloatArray(colors.size)
        if (colorWeight == null) {
            for (i in colors.indices) out[i] = 1.0f
        } else {
            for (i in colorWeight.indices) out[i] = colorWeight[i]
        }
        return out
    }

    /** Colours with alpha forced to 0xFF. */
    fun getPalette(): IntArray = IntArray(colors.size) { colors[it] or -0x1000000 }

    fun getRemappingData(): IntArray? {
        if (!isSupportBitRemap()) return null
        val n = Math.pow(2.0, txBitw.toDouble()).toInt()
        val out = IntArray(n)
        for (i in 0 until n) {
            if (i < rawIndex.size) {
                out[i] = (rawIndex[i] shl 8) or txIndex!![i]
            } else {
                out[i] = 0
            }
        }
        return out
    }
}

/** Port of `com.tnepd.driver.bean.PowerProfileData`. */
class PowerProfile(val name: String?, val sampleInterval: Double, private val data: DoubleArray) {
    fun getArray(): DoubleArray = data
    override fun toString() = "PowerProfileData(name=$name)"
}

/** Port of `c.c` (EPD driver script). */
class DriverScript(
    /** Bitmap converter map in the iteration order the vendor HashMap produces. */
    val converters: List<Pair<Int, String>>,
    val blocks: List<Block>,
) {
    fun converter(key: Int): String? = converters.firstOrNull { it.first == key }?.second

    /** `c.c.C0011c`: block type 0 = init, 1 = image data, 2 = refresh, 3 = EEPROM script. */
    class Block(val id: Int, val type: Int, val commands: List<Cmd>) {
        init {
            if (type != 0 && type != 1 && type != 2 && type != 3) throw IllegalArgumentException("Unsupported block")
        }

        override fun toString() = "EPDDriverScriptBlock{id=$id, blockType=$type, commands=$commands}"
    }

    /**
     * `c.c.d`. Identity matters: the vendor code keys prepared image data by the command object's
     * (identity) hashCode, so commands are compared by reference.
     */
    class Cmd(val id: Int, val function: Int, val parameter: ByteArray?) {
        override fun toString() = "EPDDriverScriptCommand{id=$id, function=$function, parameter=${parameter?.contentToString()}}"
    }

    companion object {
        val CONVERTERS = listOf(
            "bitmapToBlackWhiteData", "bitmapToRedData", "bitmapToUnifiedData", "bitmapTransformMirrorY",
            "bitmapTransformMirrorX", "bitmapTransformInterlaceHGD", "bitmapToUnifiedInterlace2VPart0Data",
            "bitmapToUnifiedInterlace2VPart1Data",
        )
    }

    /** Port of the `c.c.b` / `c.c.C0011c.a` builders (only the parts used at runtime by `d.d.a(c)`). */
    class Builder {
        private var nextBlockId = 0
        private val blocks = ArrayList<Block>()
        private val conv = java.util.TreeMap<Int, String>() // HashMap of small Integer keys iterates ascending

        fun converter(key: Byte, name: String): Builder {
            if (name !in CONVERTERS) throw IllegalArgumentException("Unsupported bitmap converter")
            conv[key.toInt()] = name
            return this
        }

        fun blockData() = BlockBuilder(this, nextBlockId++, 1)
        fun blockInit() = BlockBuilder(this, nextBlockId++, 0)
        fun blockRefresh() = BlockBuilder(this, nextBlockId++, 2)
        fun blockScript() = BlockBuilder(this, nextBlockId++, 3)
        fun build() = DriverScript(conv.entries.map { it.key to it.value }, ArrayList(blocks))
        internal fun add(b: Block) { blocks.add(b) }
    }

    class BlockBuilder(private val parent: Builder, private val id: Int, private val type: Int) {
        private val cmds = ArrayList<Cmd>()
        private fun add(fn: Int, p: ByteArray?): BlockBuilder { cmds.add(Cmd(cmds.size, fn, p)); return this }

        /** a(int): delay */ fun delay(ms: Int) = add(0, Hex.le16(ms))
        /** b(): busy */ fun busy() = add(1, null)
        /** c(int): init; note the vendor encodes the high byte as i/255. */
        fun init(ms: Int): BlockBuilder {
            if (ms > 65535 || ms < 1) throw IllegalArgumentException("Duration must between 1~65535")
            return add(2, byteArrayOf((ms and 255).toByte(), (ms / 255).toByte()))
        }
        /** d(byte[]) */ fun epdCmd(b: ByteArray?) = add(13, b)
        /** c(byte[]) */ fun arbCmd(b: ByteArray?) = add(16, b)
        /** a(byte[]) */ fun done(b: ByteArray?) = add(100, b)
        /** b(byte[]) */ fun cmd101(b: ByteArray?) = add(101, b)
        /** g(int) */ fun dataRef25(i: Int) = add(25, Hex.le16(i))
        /** d(int) */ fun alloc26(i: Int) = add(26, Hex.le16(i))
        /** f(int) */ fun dataRef15(i: Int) = add(15, Hex.le16(i))
        /** b(int) */ fun opt31(i: Int) = add(31, byteArrayOf(i.toByte()))
        fun end(): Builder { parent.add(Block(id, type, cmds)); return parent }
    }
}

/** Raw catalog rows parsed from assets/driver/epd_catalog.tsv. */
class CatalogData(
    val palettes: List<DitherPalette>,
    val scripts: List<DriverScript>,
    val epds: List<EpdRow>,
    val map: Map<String, Int>,
) {
    class EpdRow(
        val model: String, val type: Int, val palettes: List<Int>, val dataTxType: Int, val width: Int, val height: Int,
        val checkElectric: Boolean, val busy: Int, val busyNormal: Long, val busyRefresh: Long, val profile: Int?, val script: Int?,
    )

    companion object {
        private fun unesc(s: String): String {
            if (!s.contains('\\')) return s
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) { 't' -> sb.append('\t'); 'n' -> sb.append('\n'); else -> sb.append(s[i + 1]) }
                    i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }

        private fun ints(s: String): List<Int>? = if (s == "-") null else if (s.isEmpty()) emptyList() else s.split(',').map { it.toInt() }

        private fun hexOrNull(s: String): ByteArray? {
            if (s == "-") return null
            val out = ByteArray(s.length / 2)
            for (i in out.indices) out[i] = ((Character.digit(s[2 * i], 16) shl 4) or Character.digit(s[2 * i + 1], 16)).toByte()
            return out
        }

        fun parse(text: String): CatalogData {
            val palettes = ArrayList<DitherPalette>()
            val scripts = ArrayList<DriverScript>()
            val epds = ArrayList<EpdRow>()
            val map = LinkedHashMap<String, Int>()
            var conv: List<Pair<Int, String>>? = null
            var blocks: ArrayList<DriverScript.Block>? = null
            var cmds: ArrayList<DriverScript.Cmd>? = null
            var blockHdr: IntArray? = null
            fun flushBlock() {
                if (blockHdr != null) {
                    blocks!!.add(DriverScript.Block(blockHdr!![0], blockHdr!![1], cmds!!))
                    blockHdr = null
                }
            }
            fun flushScript() {
                flushBlock()
                if (conv != null) {
                    scripts.add(DriverScript(conv!!, blocks!!))
                    conv = null
                }
            }
            for (line in text.split('\n')) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val f = line.split('\t')
                when (f[0]) {
                    "P" -> palettes.add(
                        DitherPalette(
                            unesc(f[1]), ints(f[2])!!, ints(f[3])?.map { java.lang.Float.intBitsToFloat(it) }, ints(f[4])!!,
                            f[5].toInt(), ints(f[6]), f[7].toInt(), java.lang.Float.intBitsToFloat(f[8].toInt()),
                        ),
                    )
                    "S" -> {
                        flushScript()
                        conv = if (f.size < 4 || f[3].isEmpty()) emptyList() else f[3].split(';').map {
                            val k = it.indexOf(':'); it.substring(0, k).toInt() to it.substring(k + 1)
                        }
                        blocks = ArrayList()
                    }
                    "B" -> {
                        flushBlock()
                        blockHdr = intArrayOf(f[1].toInt(), f[2].toInt())
                        cmds = ArrayList()
                    }
                    "C" -> cmds!!.add(DriverScript.Cmd(f[1].toInt(), f[2].toInt(), hexOrNull(f[3])))
                    "E" -> {
                        flushScript()
                        epds.add(
                            EpdRow(
                                f[1], f[2].toInt(), ints(f[3])!!, f[4].toInt(), f[5].toInt(), f[6].toInt(), f[7] == "1", f[8].toInt(),
                                f[9].toLong(), f[10].toLong(), if (f[11] == "-") null else f[11].toInt(), if (f[12] == "-") null else f[12].toInt(),
                            ),
                        )
                    }
                    "M" -> map[f[1]] = f[2].toInt()
                }
            }
            flushScript()
            return CatalogData(palettes, scripts, epds, map)
        }

        /** Parses assets/driver/power_profiles.bin (big-endian; values stored as float32, exact). */
        fun parseProfiles(bytes: ByteArray): List<PowerProfile> {
            val inp = DataInputStream(ByteArrayInputStream(bytes))
            val magic = ByteArray(4).also { inp.readFully(it) }
            require(String(magic, Charsets.US_ASCII) == "PWR1") { "bad power profile asset" }
            val n = inp.readInt()
            return List(n) {
                val nl = inp.readInt()
                val nb = ByteArray(nl).also { inp.readFully(it) }
                val interval = java.lang.Double.longBitsToDouble(inp.readLong())
                val cnt = inp.readInt()
                val data = DoubleArray(cnt) { inp.readFloat().toDouble() }
                PowerProfile(String(nb, Charsets.UTF_8), interval, data)
            }
        }
    }
}
