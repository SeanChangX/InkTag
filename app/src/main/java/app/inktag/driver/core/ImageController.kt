package app.inktag.driver.core

import app.inktag.driver.image.EpdPixels
import app.inktag.driver.image.Pixels
import java.util.IdentityHashMap
import java.util.zip.CRC32

/**
 * Port of `d.d` (vendor name: send image), the EPD image controller: prepares the image planes, runs the driver
 * script (init / data / refresh blocks, or the EEPROM script) and reports progress.
 *
 * Progress values sent to the listener (vendor `f.a.a(int, int)`):
 *   0..99 percent, 99 = waiting for energy, 100 = refreshing, 101 = enough energy (phone may be
 *   removed), >= 200 = 200 + capacitor charge percent; text != null = status text.
 */
class ImageController(private val device: DeviceInfo) : Controller("send image") {
    private var bitmap: Pixels? = null
    private var listener: ProgressSink? = null
    private var data: IdentityHashMap<DriverScript.Cmd, ByteArray?> = IdentityHashMap()
    private var maxProgress = 0      // f2724k
    private var stepCount = 0        // f2725l
    private var progress = 0         // m
    private var reported = 0         // n
    private var useEeprom = false    // o
    private var redCompressed = false   // p
    private var bwCompressed = false    // q
    private val regBuffer = ArrayList<ByteArray>() // r

    private val epd get() = device.epdInfo
    private val fw get() = device.boardFirmwareInfo!!
    private val hw get() = device.boardHardwareInfo

    /** a(Bitmap) */
    fun setBitmap(p: Pixels?) { bitmap = p }

    /** a(f.a) */
    fun setListener(l: ProgressSink?) { listener = l }

    private inner class StepProgress : ProgressSink {
        private var last = 0
        private val base = progress
        private val span = (maxProgress - stepCount) / data.size
        override fun progress(value: Int, text: DriverText?) {
            if (last < value) {
                last = value
                advance((base.toDouble() + span.toDouble() * (value.toDouble() / 100.0)).toInt())
            }
        }
    }

    /** d.d$d: "busy or energy full" poll {CD 08}; reports capacitor charge and checks the profile. */
    private inner class BusyOrFull(expected: ByteArray, startMs: Long) :
        FallbackParsedCommand(byteArrayOf(-51, 8), expected, startMs) {
        override fun evaluate(body: ByteArray, startMs: Long): Boolean {
            var vcap = ((body[0].toInt() shl 8) and 65280) or (body[1].toInt() and 255)
            if (vcap.toDouble() / 1000.0 > hw.vmax) vcap = (hw.vmax * 1000.0).toInt()
            val v = vcap.toDouble() / 1000.0
            var pct = ((((v * v) - (hw.vmin * hw.vmin)) * 100.0) / ((hw.vmax * hw.vmax) - (hw.vmin * hw.vmin))).toInt()
            if (pct < 0) pct = 0
            log("Vcap:$vcap")
            report(pct + 200)
            val pp = epd.powerProfileData!!
            return if (hw.type == 0) {
                PowerMath.canFinishType0(pp.getArray(), v, hw.cap, hw.vmax, hw.vmin, hw.e, hw.f, pp.sampleInterval, System.currentTimeMillis() - startMs)
            } else {
                PowerMath.canFinishType1(pp.getArray(), v, hw.cap, hw.vmax, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval, System.currentTimeMillis() - startMs)
            }
        }
    }

    /** d.d$e: EPD register read into the register buffer. */
    private inner class RegRead(payload: ByteArray, private val cmd: DriverScript.Cmd) : ParsedCommand(payload, byteArrayOf(0, 0)) {
        override fun parse(body: ByteArray): Boolean {
            if (cmd.parameter!![1] >= regBuffer.size) regBuffer.add(body) else regBuffer[cmd.parameter[1].toInt()] = body
            return true
        }
    }

    /** d.d$f: power measurement before refresh (profile score must be positive). */
    private inner class PowerCheck(private val profile: DoubleArray, private val pp: PowerProfile) :
        ParsedCommand(byteArrayOf(-67, 87), byteArrayOf(1, 1)) {
        override fun parse(body: ByteArray): Boolean {
            val vmax = ((body[1].toInt() shl 8) and 65280) or (body[2].toInt() and 255)
            val vload = ((body[3].toInt() shl 8) and 65280) or (body[4].toInt() and 255)
            val rrx = ((body[7].toInt() shl 8) and 65280) or (body[8].toInt() and 255)
            val vcap = ((body[9].toInt() shl 8) and 65280) or (body[10].toInt() and 255)
            var score = if (hw.type == 0) {
                PowerMath.scoreType0(profile, vmax.toDouble() / 1000.0, hw.vmax, vcap.toDouble() / 1000.0, rrx, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
            } else {
                PowerMath.scoreType1(profile, vmax.toDouble() / 1000.0, hw.vmax, vcap.toDouble() / 1000.0, rrx, hw.cap, hw.vmin, hw.vLoad, hw.e, hw.f, pp.sampleInterval)
            }
            if (vcap.toDouble() / 1000.0 < hw.vmin + 1.0) score = -1
            log("power: Vmax=$vmax   VLoad=$vload   Rrx=$rrx   Vcap=$vcap   Score=$score")
            return score > 0
        }
    }

    /** d.d$g: voltage check before refresh (v1 >= v2 * 0.9). */
    private inner class VoltCheck : ParsedCommand(byteArrayOf(-67, 81), byteArrayOf(1, 1)) {
        override fun parse(body: ByteArray): Boolean {
            val b1 = Hex.readBe16(byteArrayOf(body[1], body[2]))
            val b2 = Hex.readBe16(byteArrayOf(body[3], body[4]))
            Hex.readBe16(byteArrayOf(body[5], body[6]))
            val f2 = b1 * 1.0f
            val f3 = b2 * 1.0f
            DriverLog.d("v1 = $f2    v2 = $f3     v2*${DriverConstant.EPD_MIN_VOLT_PERCENT_FOR_REFRESH}=${DriverConstant.EPD_MIN_VOLT_PERCENT_FOR_REFRESH * f3}")
            return f2 >= f3 * DriverConstant.EPD_MIN_VOLT_PERCENT_FOR_REFRESH
        }
    }

    private fun planeSize(): Int = ((epd.height * epd.width) / 8) * epd.palette[0].getBitwidth()

    /** h(): number of progress steps; returns 100. */
    private fun computeSteps(): Int {
        val blocks = epd.epdDriverScript!!.blocks
        var n = 0
        for (blk in blocks) {
            when (blk.type) {
                0 -> for (c in blk.commands) {
                    val f = c.function
                    if (f == 2 || f == 20 || f == 41 || f == 43 || f == 45 || f == 18 || f == 0 || f == 1 || f == 13 || f == 14 || f == 84 || f == 16) n++
                }
                2 -> {
                    var i = 0
                    while (i < blk.commands.size && blk.commands[i].function != 1) { n++; i++ }
                }
                3 -> for (c in blk.commands) if (c.function == 25 || c.function == 100) n++
            }
        }
        var steps = n + 1
        if (epd.isCheckElectricForRefresh && fw.canMeasure()) steps = n + 2
        stepCount = steps
        return 100
    }

    /** i(): EEPROM large enough for the image. */
    fun eepromFits(): Boolean {
        val bF = fw.eeprom().toInt()
        if ((bF and 240) == 0) return false
        val size = (1 shl (bF and 15)) shl 10
        return size >= (((((((epd.height * epd.width) / 8) * epd.palette[0].getBitwidth()) / 1024) + 1) * 1024) * (epd.dataTxType + 1)) + 1024
    }

    private fun powerCheck(): Boolean {
        val pp = epd.powerProfileData!!
        return sendFor(DriverConstant.EPD_MAX_TIME_CHECK_FOR_REFRESH, PowerCheck(pp.getArray(), pp))
    }

    /** k(): energy check before refresh. */
    private fun energyCheck(): Boolean {
        if (!fw.canMeasure()) return true
        val ok = if (fw.measurePower()) powerCheck() else voltCheck()
        progress++
        return ok
    }

    /** l(): wait for the board to accept INIT_1. */
    private fun waitReady(): Boolean {
        val ok = sendFor(DriverConstant.EPD_MAX_TIME_CHECK_FOR_START, FixedCommands.INIT_1)
        val p = progress + 1
        progress = p
        advance(p)
        return ok
    }

    /** m() */
    private fun voltCheck(): Boolean = sendFor(DriverConstant.EPD_MAX_TIME_CHECK_FOR_REFRESH, VoltCheck())

    /** n(): refresh progress divisor. */
    private fun refreshDivisor(): Float = if ("E0154A206" == epd.model) 15.0f else 40.0f

    /** o(): firmware >= x.6.1 and palette supports bit remap. */
    private fun canRemap(): Boolean {
        val api = fw.api()
        if (api[1] < 6) return false
        if (api[1].toInt() == 6 && api[2] < 1) return false
        return epd.palette[epd.getActivePalette()].isSupportBitRemap()
    }

    /** p() */
    private fun compressed(): Boolean = fw.compress()

    /** c(C0011c): EEPROM script block. */
    private fun runScriptBlock(block: DriverScript.Block): Boolean {
        val params = ByteArray(64)
        val uploads = arrayOfNulls<DataTransferCommand>(10)
        val base = progress
        val span = (maxProgress - stepCount) / data.size
        val script = ByteArray(256)
        var crcChain = 0L
        var pos = 0
        var nUploads = 0
        for (cmd in block.commands) {
            val p = cmd.parameter
            when (cmd.function) {
                0 -> {
                    System.arraycopy(byteArrayOf(-52, 3, p!![1], p[0]), 0, script, pos, 4); pos += 4
                }
                1 -> {
                    System.arraycopy(byteArrayOf(-51, 8), 0, script, pos, 2); pos += 2
                }
                2 -> {
                    System.arraycopy(byteArrayOf(-51, 1), 0, script, pos, 2)
                    System.arraycopy(byteArrayOf(-52, 3, p!![1], p[0]), 0, script, pos + 2, 4)
                    System.arraycopy(byteArrayOf(-51, 2), 0, script, pos + 6, 2)
                    pos += 8
                }
                13 -> {
                    System.arraycopy(byteArrayOf(-51, 3, p!!.size.toByte()), 0, script, pos, 3); pos += 3
                    System.arraycopy(p, 0, script, pos, p.size); pos += p.size
                }
                16 -> {
                    System.arraycopy(p!!, 0, script, pos, p.size); pos += p.size
                }
                31 -> params[48] = p!![0]
                25 -> {
                    log("img.key= " + System.identityHashCode(cmd))
                    val plane = data[cmd]
                    val crc = CRC32()
                    crc.update(plane!!)
                    crcChain = (crcChain shl 32) or crc.value.toInt().toLong()
                    val size = planeSize()
                    uploads[nUploads++] = if (compressed()) DataTransferCommand.compressed(plane, p!![0], size) else DataTransferCommand.forBuffer(plane, p!![0], size)
                }
                26 -> {
                    val size = planeSize()
                    var slots = ((((size + 1024) * (p!![0] - 1)) / 1024) + 1) * 1024
                    if (slots > 32767) slots = 32768 or (slots shr 6)
                    System.arraycopy(
                        byteArrayOf(
                            -51, 36, ((size shr 24) and 255).toByte(), ((size shr 16) and 255).toByte(), ((size shr 8) and 255).toByte(),
                            (size and 255).toByte(), ((slots shr 8) and 255).toByte(), (slots and 255).toByte(),
                        ),
                        0, script, pos, 8,
                    )
                    pos += 8
                }
                100 -> {
                    System.arraycopy(byteArrayOf(-51, -35), 0, script, pos, 2); pos += 2
                }
                101 -> {
                    System.arraycopy(byteArrayOf(-51, -48, 0, 0, 0, 0), 0, script, pos, 6); pos += 6
                }
                else -> throw RuntimeException("unsupported command in script mode.")
            }
        }
        val scriptBytes = script.copyOf(pos)
        val crc2 = CRC32()
        crc2.update(scriptBytes)
        val sCrc = crc2.value.toInt().toLong()
        val c = ByteArray(8) { ((crcChain shr (56 - 8 * it)) and 255).toByte() }
        val s = ByteArray(4) { ((sCrc shr (24 - 8 * it)) and 255).toByte() }
        val check = byteArrayOf(-52, 2, c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], 0, 0, 0, 0, s[0], s[1], s[2], s[3])
        if (send(1, 100L, AckCommand(check))) {
            if (!send(AckCommand(byteArrayOf(-52, 1)))) return false
            listener!!.progress(0, DriverText.EEPROM_IDENTICAL)
            send(DataTransferCommand.raw(ByteArray(0), 1, 0, epd.busyDurationRefresh + 15000))
            return true
        }
        sleepUninterruptibly(1000L)
        params[0] = epd.busy.toByte()
        for (i in 0 until 8) params[16 + i] = c[i]
        params[24] = 0; params[25] = 0; params[26] = 0; params[27] = 0
        for (i in 0 until 4) params[28 + i] = s[i]
        var i13 = 0
        while (i13 < nUploads) {
            uploads[i13]!!.setListener(StepProgress())
            val ok = send(uploads[i13]!!)
            i13++
            advance(base + (span * i13))
            if (!ok) return false
        }
        val ok2 = send(DataTransferCommand.raw(scriptBytes, 256, pos), DataTransferCommand.raw(params, 0, 64), DataTransferCommand.raw(ByteArray(0), 1, 0))
        if (!ok2) return false
        if (params[48].toInt() == 2 && !send(AckCommand(byteArrayOf(-52, 1)))) return false
        listener!!.progress(0, DriverText.EEPROM_TRANSFER_DONE)
        sleepUninterruptibly(1000L)
        return ok2
    }

    private fun convertPlane(name: String?, bmp: Pixels): ByteArray? {
        val pal = epd.palette[epd.getActivePalette()]
        return when (name) {
            "bitmapToBlackWhiteData" -> EpdPixels.sectionData(bmp, epd.width, epd.height, pal, 0)
            "bitmapToRedData" -> EpdPixels.sectionData(bmp, epd.width, epd.height, pal, 2)
            "bitmapToUnifiedData" -> EpdPixels.unifiedData(bmp, epd.width, epd.height, pal, pal.getBitwidth())
            else -> null
        }
    }

    /** e(): prepare planes. */
    override fun prepare() {
        reported = 0
        // vendor: deviceInfo.epdInfo.epdDriverScript = f2720g.epdInfo.epdDriverScript (same object, no-op)
        if ((fw.eeprom().toInt() and 240) > 0) {
            if (eepromFits()) {
                DriverLog.d("Use EEPROM procedure, size checked OK.")
                epd.epdDriverScript = toEepromScript(epd.epdDriverScript!!)
                if (listener != null && isRunning()) {
                    log("* epdProgress1 = $reported")
                    listener!!.progress(0, DriverText.USE_EEPROM)
                }
                useEeprom = true
            } else {
                DriverLog.d("EEPROM is too small, use regular procedure.")
                if (listener != null && isRunning()) {
                    log("* epdProgress2 = $reported")
                    listener!!.progress(0, DriverText.EEPROM_TOO_SMALL)
                }
                sleepUninterruptibly(1000L)
            }
        }
        if (canRemap()) epd.palette[epd.getActivePalette()].enableBitRemap()
        val script = epd.epdDriverScript!!
        data = IdentityHashMap()
        var bmp = bitmap!!
        for ((_, conv) in script.converters) {
            when (conv) {
                "bitmapTransformMirrorY" -> bmp = EpdPixels.mirrorY(bmp)
                "bitmapTransformMirrorX" -> bmp = EpdPixels.mirrorX(bmp)
                "bitmapTransformInterlaceHGD" -> bmp = EpdPixels.hgdInterlaceX(bmp)
            }
        }
        bwCompressed = true
        redCompressed = true
        val pal = epd.palette[epd.getActivePalette()]
        for (blk in script.blocks) {
            if (blk.type == 1) {
                for (cmd in blk.commands) {
                    val f = cmd.function
                    if (f == 14) {
                        var b = cmd.parameter
                        if (compressed()) b = EpdPixels.compress(cmd.parameter!!, fw.compressWindow())
                        data[cmd] = b
                    } else if (f == 15 || f == 25) {
                        val key = Hex.readLe16(cmd.parameter!!)
                        val name = script.converter(key)!!
                        var plane: ByteArray? = when (name) {
                            "bitmapToBlackWhiteData" -> convertPlane(name, bmp).also { DriverLog.d("img.bw : ${it!!.size}   $key") }
                            "bitmapToRedData" -> convertPlane(name, bmp).also { DriverLog.d("img.red : ${it!!.size}   $key") }
                            "bitmapToUnifiedData" -> convertPlane(name, bmp).also { DriverLog.d("img.unified : ${it!!.size}   $key") }
                            "bitmapToUnifiedInterlace2VPart0Data" -> EpdPixels.interlaceUnified2H(
                                EpdPixels.unifiedData(bmp, epd.width, epd.height, pal, pal.getBitwidth()), epd.width, epd.height, pal.getBitwidth(),
                                EpdPixels.INTERLACE_SECOND_HALF,
                            )
                            "bitmapToUnifiedInterlace2VPart1Data" -> EpdPixels.interlaceUnified2H(
                                EpdPixels.unifiedData(bmp, epd.width, epd.height, pal, pal.getBitwidth()), epd.width, epd.height, pal.getBitwidth(),
                                EpdPixels.INTERLACE_FIRST_HALF,
                            )
                            else -> null
                        }
                        if (compressed()) {
                            val origin = plane!!.size
                            val comp = EpdPixels.compress(plane, fw.compressWindow())
                            if (comp.size > origin) {
                                when (name) {
                                    "bitmapToBlackWhiteData" -> { log("prepare: black&white data is not compress"); bwCompressed = false }
                                    "bitmapToRedData" -> { log("prepare: red data is not compress"); redCompressed = false }
                                    else -> log("is bigger than origin, but not bw or red data")
                                }
                            } else if (name == "bitmapToBlackWhiteData") {
                                log("prepare: black&white data is compress √"); bwCompressed = true
                            } else if (name == "bitmapToRedData") {
                                log("prepare: red data is compress √"); redCompressed = true
                            }
                            // vendor quirk: the compressed bytes are stored even when "not compressed" was decided
                            plane = comp
                            DriverLog.d("compress data, origin size = $origin, compress size = ${plane.size}")
                        } else {
                            bwCompressed = false
                            redCompressed = false
                        }
                        data[cmd] = plane
                    }
                }
            } else if (blk.type == 3) {
                for (cmd in blk.commands) {
                    if (cmd.function != 25) continue
                    val key = Hex.readLe16(cmd.parameter!!)
                    val name = script.converter(key)!!
                    var plane: ByteArray? = when (name) {
                        "bitmapToBlackWhiteData", "bitmapToRedData", "bitmapToUnifiedData" -> convertPlane(name, bmp)
                        else -> null
                    }
                    if (compressed()) plane = EpdPixels.compress(plane!!, fw.compressWindow())
                    DriverLog.d("img.bitmapDataMap  key=" + cmd.id)
                    data[cmd] = plane
                }
            }
        }
        maxProgress = computeSteps()
    }

    /** f(): run the script. */
    override fun work(): Boolean {
        val start = System.currentTimeMillis()
        progress = 0
        report(0)
        if (!waitReady()) throw CommonError("tag not ready for an image", DriverText.DEVICE_NOT_READY)
        var ok = true
        for (blk in epd.epdDriverScript!!.blocks) {
            when (blk.type) {
                0 -> { ok = runBlock(blk); regBuffer.clear() }
                1 -> { ok = runDataBlock(blk); if (ok) log("runtime.image_time = " + (System.currentTimeMillis() - start)) }
                2 -> {
                    if (epd.isCheckElectricForRefresh && !energyCheck() && !DriverConstant.EPD_FORCE_REFRESH_WHEN_LOSS_POWER) {
                        throw CommonError("not enough energy to refresh", "Lift the phone away and try again", DriverText.ERR_COMMON_SUGGEST)
                    }
                    ok = runBlock(blk)
                }
                3 -> { ok = runScriptBlock(blk); if (ok) log("runtime.script_time = " + (System.currentTimeMillis() - start)) }
            }
            if (!ok) break
        }
        log("* notify operation done")
        val m = epd.model
        if ("HINK-E0154A07-A1" != m && "HE0154203Y" != m && "E0154A66" != m && "EL040" != m && "E0154A206" != m && "T0154A01_A0" != m &&
            !send(AckCommand(byteArrayOf(-51, -35)))
        ) return false
        if (ok) log("runtime.total_time = " + (System.currentTimeMillis() - start))
        return ok
    }

    /** b(C0011c) */
    private fun runBlock(blk: DriverScript.Block): Boolean {
        for (c in blk.commands) if (!runCommand(blk.type, c)) return false
        return true
    }

    /** a(c.c): converts a regular script to the EEPROM script (type-3 block). */
    fun toEepromScript(src: DriverScript): DriverScript {
        var b = DriverScript.Builder()
        var i2 = 0
        while (i2 < src.converters.size) {
            i2++
            b = b.converter(i2.toByte(), src.converter(i2) ?: throw IllegalArgumentException("Unsupported bitmap converter"))
        }
        var blk = b.blockScript()
        val dataIds = ArrayList<Byte>()
        for (block in epd.epdDriverScript!!.blocks) {
            if (block.type == 3) return src
            if (block.type == 2) blk = blk.cmd101(null)
            for (cmd in block.commands) {
                val p = cmd.parameter
                when (cmd.function) {
                    0 -> blk = blk.delay(((p!![1].toInt() and 255) shl 8) or (p[0].toInt() and 255))
                    1 -> blk = blk.busy()
                    2 -> blk = blk.init(((p!![1].toInt() and 255) shl 8) or (p[0].toInt() and 255))
                    13 -> blk = blk.epdCmd(p)
                    15 -> {
                        if (canRemap()) {
                            val remap = epd.palette[0].getRemappingData()!!
                            val bytes = ByteArray(remap.size * 2 + 5)
                            bytes[0] = -51
                            bytes[1] = -122
                            bytes[2] = epd.palette[0].getRawBitwidth().toByte()
                            bytes[3] = epd.palette[0].getTxBitwidth().toByte()
                            bytes[4] = remap.size.toByte()
                            for (i in remap.indices) {
                                bytes[i * 2 + 5] = (remap[i] and 255).toByte()
                                bytes[i * 2 + 6] = ((remap[i] shr 8) and 255).toByte()
                            }
                            blk = blk.arbCmd(bytes)
                        }
                        blk = blk.alloc26(p!![0].toInt())
                        dataIds.add(p[0])
                    }
                }
            }
        }
        for (id in dataIds) blk = blk.dataRef25(id.toInt())
        return blk.opt31(1).done(null).end().build()
    }

    /** b(int) */
    private fun advance(p: Int) {
        if (p > maxProgress) return
        progress = p
        report(p)
    }

    /** a(C0011c): image data block. */
    private fun runDataBlock(blk: DriverScript.Block): Boolean {
        val base = progress
        val span = (maxProgress - stepCount) / data.size
        val cmds = arrayOfNulls<Command>(blk.commands.size + 10)
        var n = 0
        for ((i6, cmd) in blk.commands.withIndex()) {
            DriverLog.d("loop $i6")
            val p = cmd.parameter
            when (cmd.function) {
                13 -> {
                    log("img.before= " + Hex.lower(p))
                    cmds[n++] = EpdCommand(p!!)
                }
                16 -> cmds[n++] = AckCommand(p!!)
                20 -> cmds[n++] = PrefixedCommand(byteArrayOf(-51, 9), p!!)
                41 -> cmds[n++] = PrefixedCommand(byteArrayOf(-51, 52), p!!)
                43 -> cmds[n++] = PrefixedCommand(byteArrayOf(-51, 57), p!!)
                15, 14 -> {
                    if (canRemap()) {
                        val remap = epd.palette[0].getRemappingData()!!
                        val bytes = ByteArray(remap.size * 2 + 4)
                        bytes[0] = -51
                        bytes[1] = -122
                        bytes[2] = epd.palette[0].getRawBitwidth().toByte()
                        bytes[3] = epd.palette[0].getTxBitwidth().toByte()
                        for (i in remap.indices) {
                            bytes[i * 2 + 4] = (remap[i] and 255).toByte()
                            bytes[i * 2 + 5] = ((remap[i] shr 8) and 255).toByte()
                        }
                        cmds[n++] = AckCommand(bytes)
                    }
                    log("img.key= " + System.identityHashCode(cmd))
                    log("===FUNCTION_WRITE_DATA_REFERENCE===")
                    val plane = data[cmd]
                    val script = epd.epdDriverScript!!
                    val name = script.converter(Hex.readLe16(p!!))
                    val stream: EpdDataCommand
                    if (compressed()) {
                        if (name!! == "bitmapToBlackWhiteData" && bwCompressed) {
                            log("send compress black&white data")
                            stream = CompressedEpdDataCommand(plane!!)
                            cmds[n] = stream; cmds[n + 1] = CompressedEpdDataCommand(ByteArray(0)); n += 2
                        } else if (name == "bitmapToRedData" && redCompressed) {
                            log("send compress red data")
                            stream = CompressedEpdDataCommand(plane!!)
                            cmds[n] = stream; cmds[n + 1] = CompressedEpdDataCommand(ByteArray(0)); n += 2
                        } else if (name == "bitmapToUnifiedData") {
                            log("send compress unified data")
                            stream = CompressedEpdDataCommand(plane!!)
                            cmds[n] = stream; cmds[n + 1] = CompressedEpdDataCommand(ByteArray(0)); n += 2
                        } else {
                            log("send origin data")
                            stream = EpdDataCommand(plane!!)
                            cmds[n] = stream; cmds[n + 1] = EpdDataCommand(ByteArray(0)); n += 2
                        }
                    } else {
                        stream = EpdDataCommand(plane!!)
                        cmds[n] = stream; cmds[n + 1] = EpdDataCommand(ByteArray(0)); n += 2
                    }
                    stream.setListener(StepProgress())
                }
                25 -> {
                    log("img.key= " + System.identityHashCode(cmd))
                    val plane = data[cmd]
                    val size = planeSize()
                    val up = if (compressed()) {
                        DataTransferCommand.compressed(plane!!, p!![0], size).also {
                            cmds[n] = it; cmds[n + 1] = DataTransferCommand.compressed(ByteArray(0), 1, size)
                        }
                    } else {
                        DataTransferCommand.forBuffer(plane!!, p!![0], size).also {
                            cmds[n] = it; cmds[n + 1] = DataTransferCommand.forBuffer(ByteArray(0), 1, size)
                        }
                    }
                    n += 2
                    up.setListener(StepProgress())
                }
                26 -> {
                    val size = planeSize()
                    cmds[n] = AllocCommand(((((size + 1024) * (p!![0] - 1)) / 1024) + 1) * 1024, size)
                    cmds[n + 1] = AllocCommand(0, 0)
                    n += 2
                }
            }
        }
        @Suppress("UNCHECKED_CAST")
        val ok = send(*(cmds.copyOf(n) as Array<Command>))
        advance((base + (span / 2.0f)).toInt())
        return ok
    }

    /** a(int, c.c.d): one command of an init/refresh block. */
    private fun runCommand(blockType: Int, cmd: DriverScript.Cmd): Boolean {
        val p = cmd.parameter
        when (cmd.function) {
            2 -> {
                log("* execute init")
                if (!send(FixedCommands.INIT_1)) return false
                sleepUninterruptibly(Hex.readLe16(p!!).toLong())
                if (!send(FixedCommands.INIT_2)) return false
            }
            0 -> {
                val ms = Hex.readLe16(p!!)
                log("* execute delay = $ms")
                sleepUninterruptibly(ms.toLong())
            }
            1 -> {
                log("* execute busy")
                val q = if (p != null) {
                    if (p[0].toInt() != 0) FixedCommands.BUSY_H else FixedCommands.BUSY_L
                } else {
                    if (epd.busy == 0) FixedCommands.BUSY_H else FixedCommands.BUSY_L
                }
                if (blockType == 0 && epd.busyDurationNormal > 0) {
                    sendFor(epd.busyDurationNormal, q) // result ignored (vendor)
                } else if (blockType == 2) {
                    advance(progress)
                    if (epd.busyDurationRefresh > 0) waitRefresh(epd.busyDurationRefresh, q)
                }
            }
            5 -> {
                log("* execute busy or efull")
                val expected = if (epd.busy == 0) byteArrayOf(17, 17) else byteArrayOf(34, 34)
                val c = BusyOrFull(expected, System.currentTimeMillis())
                advance(maxProgress)
                if (epd.busyDurationRefresh > 0) sendFor(epd.busyDurationRefresh, c) // result ignored (vendor)
                report(101)
            }
            13 -> {
                log("* execute epdCmd")
                if (!send(EpdCommand(p!!))) return false
            }
            18 -> {
                log("* execute epdRegRead")
                if (!send(RegRead(byteArrayOf(-51, 7, p!![0]), cmd))) return false
            }
            85 -> {
                log("* execute epdRawDataFromBuffer")
                val out = ByteArray(p!![2].toInt())
                System.arraycopy(regBuffer[p[0].toInt()], p[1].toInt(), out, 0, p[2].toInt())
                if (!send(RawEpdDataCommand(out))) return false
            }
            84 -> {
                log("* execute epdRawData")
                if (!send(RawEpdDataCommand(p!!))) return false
            }
            14 -> {
                log("* execute epdData")
                if (!send(EpdDataCommand(p!!))) return false
            }
            16 -> {
                log("* execute ArbCmd")
                if (!send(AckCommand(p!!))) return false
            }
            20 -> {
                log("* execute EPDSelCmd")
                if (!send(PrefixedCommand(byteArrayOf(-51, 9), p!!))) return false
            }
            41 -> {
                log("* execute EPDSetIOModeCmd")
                if (!send(PrefixedCommand(byteArrayOf(-51, 52), p!!))) return false
            }
            43 -> {
                log("* execute EPDSetIOLevelCmd")
                if (!send(PrefixedCommand(byteArrayOf(-51, 57), p!!))) return false
            }
            100 -> {
                log("* notify operation done")
                if (!send(AckCommand(byteArrayOf(-51, -35)))) return false
            }
        }
        return true
    }

    /** a(long, q): poll busy during refresh with synthetic progress; throws when [timeoutMs] elapses. */
    private fun waitRefresh(catalogMs: Long, q: Command) {
        val timeoutMs = catalogMs + DriverConstant.EPD_REFRESH_EXTRA_WAIT_MS
        val start = System.currentTimeMillis()
        val interval = (100 - progress) / refreshDivisor()
        DriverLog.d("refresh started, step $interval%")
        var logged = -1
        var i2 = 1
        while (System.currentTimeMillis() - start < timeoutMs) {
            var p = (progress + (i2 * interval)).toInt()
            if (p >= 100) p = 99
            report(p)
            // The loop steps every ~0.26 s; log every 20 % and the first 99 % (the long wait).
            if (p / 20 > logged / 20 || (p == 99 && logged < 99)) {
                DriverLog.d(if (p == 99) "refresh 99%: waiting for the display to finish" else "refresh $p%")
                logged = p
            }
            if (sendFor(1L, q)) {
                if (i2 < 5) return
                DriverLog.d("refresh complete")
                report(100)
                return
            }
            i2++
            sleepUninterruptibly(50L)
        }
        throw CommonError("the display did not finish refreshing in time", "Refresh failed", DriverText.SEND_IMAGE_FAILED)
    }

    /** a(int): report progress (monotonic except >= 100). */
    private fun report(p: Int) {
        if (isRunning()) {
            if (p >= 100 || p >= reported) {
                reported = p
                if (listener == null || !isRunning()) return
                listener!!.progress(reported, null)
            }
        }
    }

    /** b(): release prepared data. */
    override fun onFinish() {
        data.clear()
    }
}
