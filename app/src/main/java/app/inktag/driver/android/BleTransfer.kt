package app.inktag.driver.android

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import app.inktag.driver.core.BleConnectCallback
import app.inktag.driver.core.BleTransportPort
import app.inktag.driver.core.CancelError
import app.inktag.driver.core.DriverConstant
import app.inktag.driver.core.DriverLog
import app.inktag.driver.core.Hex
import app.inktag.driver.core.Packet
import app.inktag.driver.core.PacketHeader
import app.inktag.driver.core.TransportIoException
import app.inktag.driver.core.sleepUninterruptibly
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Port of `h.b` (EPDBle): Nordic-UART style BLE transport used when the board firmware reports BLE
 * and the image is sent over BLE. Runtime permissions are the UI's job; a SecurityException while
 * scanning/connecting is reported as a connect failure (the original would have crashed).
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleTransfer private constructor(context: Context, private val adapter: BluetoothAdapter) : BleTransportPort {
    private var context: Context? = context
    private var scanning = false                        // f2823c
    private val handler = Handler(Looper.getMainLooper()) // vendor: new Handler() on the constructing (main) thread
    private var targetAddress: String? = null           // f2825e
    private var device: BluetoothDevice? = null         // f2826f
    private var tx: BluetoothGattCharacteristic? = null // f2827g
    private var rx: BluetoothGattCharacteristic? = null // f2828h
    private var gatt: BluetoothGatt? = null             // f2829i
    private val inbox = AtomicReference<ByteArray?>()   // f2830j
    private val working = AtomicBoolean(false)          // f2831k
    private var ready = false                           // f2832l
    private var writeType = 1                           // m
    private var callback: BleConnectCallback? = null    // n
    private val scanner: BluetoothLeScanner? = adapter.bluetoothLeScanner // o

    private val gattCallback = object : BluetoothGattCallback() {
        fun handshake() {
            DriverLog.d("handshake " + Thread.currentThread().name)
            try {
                val h = PacketHeader.initial()
                var resp: ByteArray? = null
                if (write(h.wrap("ping".toByteArray()))) {
                    resp = h.unwrap(waitMessage(1500L))
                    if (resp != null && resp[0].toInt() == 112) onReady()
                }
                DriverLog.d("EPDBle", "Ping-pong Success=" + (resp != null))
            } catch (_: Exception) {
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (!isWorking()) {
                DriverLog.d("EPDBle", "isWorking == false . Gatt.disconnect")
                g.disconnect()
                return
            }
            val value = c.value
            DriverLog.d("EPDBle", "onCharacteristicChanged." + value.contentToString())
            if (value.contentEquals(byteArrayOf(-1, -1))) {
                DriverLog.d("EPDBle", "Fatal error revived.")
            } else {
                inbox.getAndSet(value)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            DriverLog.d("EPDBle", "onCharacteristicWrite.")
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState != 2) {
                if (newState == 0) {
                    DriverLog.d("EPDBle", "DISCONNECTED to GATT server.")
                    gatt = g
                    close()
                    device = null
                }
                return
            }
            DriverLog.d("EPDBle", "Connected to GATT server.")
            if (!isWorking()) {
                DriverLog.d("EPDBle", "isWorking == false . Gatt.disconnect")
                g.disconnect()
                return
            }
            gatt = g
            DriverLog.d("EPDBle", "Attempting requestMtu:" + g.requestMtu(247))
            // Same values as the vendor's literals 2 / 1 / 0, named.
            val mask = if (adapter.isLe2MPhySupported) android.bluetooth.BluetoothDevice.PHY_LE_2M_MASK else android.bluetooth.BluetoothDevice.PHY_LE_1M_MASK
            val phy = if (mask == android.bluetooth.BluetoothDevice.PHY_LE_2M_MASK) 2 else 1
            handler.postDelayed({ g.setPreferredPhy(mask, mask, android.bluetooth.BluetoothDevice.PHY_OPTION_NO_PREFERRED) }, DriverConstant.BLE_DELAY_SET_PHY.toLong())
            DriverLog.d("EPDBle", "Set Phy to ${phy}M.")
        }

        override fun onPhyUpdate(g: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            DriverLog.d("EPDBle", "onPhyUpdate.$txPhy, $rxPhy")
            if (isWorking()) {
                g.readPhy()
                handler.postDelayed({ DriverLog.d("EPDBle", "Attempting to start service discovery:" + g.discoverServices()) }, DriverConstant.BLE_DELAY_DISCOVER_SERVER.toLong())
            } else {
                DriverLog.d("EPDBle", "isWorking == false . Gatt.disconnect")
                g.disconnect()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            DriverLog.d("EPDBle", "onServicesDiscovered.")
            if (!isWorking()) {
                DriverLog.d("EPDBle", "isWorking == false . Gatt.disconnect")
                g.disconnect()
                return
            }
            gatt = g
            val service = g.getService(SERVICE)
            tx = service.getCharacteristic(TX)
            rx = service.getCharacteristic(RX)
            // The vendor stores 1 or 2 here: BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE (1) or
            // WRITE_TYPE_DEFAULT (2). Kept as the raw value for fidelity; lint can't see the range.
            @android.annotation.SuppressLint("WrongConstant")
            tx!!.writeType = writeType
            DriverLog.d("EPDBle", "tx setCharacteristicNotification." + enableNotify(g, rx!!, true))
            handler.postDelayed({ handshake() }, 200L)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            if (isWorking()) {
                val name = try { d.name } catch (_: SecurityException) { null }
                val address = d.address
                if (name != null && name.startsWith("TN") && address == targetAddress) {
                    device = d
                    scan(false)
                    DriverLog.d("EPDBle", "find device: $name")
                    reconnect.attach(d.connectGatt(context, false, gattCallback))
                    handler.postDelayed(reconnect, 3000L)
                }
            }
        }
    }

    private val scanTimeout = Runnable {
        if (isWorking()) {
            DriverLog.d("EPDBle", "scanDevice timeout")
            scanning = false
            try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
            onFail()
            close()
        }
    }

    /** h.b$d: handshake timeout / reconnect (3 retries, 4 s, 5 s, 5 s). */
    private val reconnect = object : Runnable {
        var gattRef: BluetoothGatt? = null
        var retries = 0

        fun attach(g: BluetoothGatt?) {
            gattRef = g
            retries = 0
        }

        override fun run() {
            if (!isWorking()) return
            if (retries >= 3) {
                Log.e("EPDBle", "onBleHandshakeTimeout")
                retries = 0
                gattRef = null
                onFail()
                close()
                return
            }
            DriverLog.d("EPDBle", "reconnecting…")
            retries++
            try {
                gatt!!.disconnect()
                gatt!!.close()
            } catch (_: Exception) {
            }
            gattRef!!.device.connectGatt(context, false, gattCallback)
            var delay = (retries * 1000).toLong() + 3000
            if (delay > 5000L) delay = 5000
            handler.postDelayed(this, delay)
        }
    }

    private fun isWorking() = working.get()

    /** i(): cancel callback */
    private fun onCancel() {
        synchronized(BleTransfer::class.java) {
            callback?.onCancel()
            callback = null
        }
    }

    /** j(): failure callback */
    private fun onFail() {
        synchronized(BleTransfer::class.java) {
            callback?.onFail()
            callback = null
        }
    }

    /** k(): ready */
    private fun onReady() {
        Log.i("EPDBle", "onBleReady")
        synchronized(BleTransfer::class.java) {
            ready = true
            callback?.onReady()
            callback = null
            handler.removeCallbacks(reconnect)
        }
    }

    override fun resetCounter() {}

    override fun setWriteType(type: Int) { writeType = type }

    override fun connect(address: String, callback: BleConnectCallback) {
        if (working.compareAndSet(false, true)) {
            if (scanning) {
                callback.onFail()
                return
            }
            targetAddress = address
            this.callback = callback
            try {
                scan(true)
            } catch (e: SecurityException) {
                Log.w("EPDBle", "BLE permission missing", e)
                onFail()
            }
            return
        }
        callback.onFail()
    }

    private fun scan(enable: Boolean) {
        DriverLog.d("EPDBle", "scanDevice. enable=$enable")
        if (enable && isWorking()) {
            handler.postDelayed(scanTimeout, 15000L)
            scanning = true
            val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString(SERVICE.toString())).build())
            val settings = ScanSettings.Builder().setScanMode(2).build()
            scanner!!.startScan(filters, settings, scanCallback)
        } else {
            handler.removeCallbacks(scanTimeout)
            scanning = false
            try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
        }
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic, enable: Boolean): Boolean {
        val d = c.getDescriptor(CCCD) ?: return false
        g.setCharacteristicNotification(c, enable)
        d.value = if (enable) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else byteArrayOf(0, 0)
        return g.writeDescriptor(d)
    }

    /** b(byte[]): write with retries for up to 2 s. */
    private fun write(bytes: ByteArray): Boolean {
        val g0 = gatt
        val t = tx
        if (g0 == null || t == null) throw TransportIoException("Interface not ready")
        val start = System.currentTimeMillis()
        t.value = bytes
        var i = 0
        var ok: Boolean
        do {
            val g = gatt ?: throw TransportIoException("ble not read")
            ok = g.writeCharacteristic(t)
            i++
            if (!ok) sleepUninterruptibly(i.toLong() * 6)
            if (ok) break
        } while (System.currentTimeMillis() - start < 2000)
        if (!ok) DriverLog.d("EPDTransferInterfaceBle", "writeCharacteristic fail")
        return ok
    }

    /** a(long): wait for a notification. */
    private fun waitMessage(timeoutMs: Long): ByteArray? {
        val start = System.currentTimeMillis()
        var i = 0
        var msg: ByteArray? = null
        while (gatt != null) {
            i++
            sleepUninterruptibly(i.toLong() * 6)
            msg = inbox.getAndSet(null)
            if (msg != null || System.currentTimeMillis() - start >= timeoutMs) break
        }
        DriverLog.d("EPDBle", "waitMessage <- " + Hex.lower(msg))
        return msg
    }

    override fun send(packet: Packet): ByteArray? {
        if (!ready) throw IllegalStateException("Ble not ready")
        if (!isWorking()) throw CancelError()
        var resp: ByteArray? = null
        inbox.getAndSet(null)
        var i = 0
        do {
            if (packet.needsResponse) {
                DriverLog.d("EPDBle", "writeWithResponse -> " + Hex.lower(packet.framed))
                write(packet.framed.copyOf())
            } else {
                write(packet.framed)
            }
            if (packet.needsResponse) resp = waitMessage(500L)
            i++
            if (packet.needsResponse && resp == null) Log.w("EPDBle", "transfer retrying=$i")
            if (!packet.needsResponse || resp != null) break
        } while (i < 3)
        if (packet.needsResponse && resp == null) Log.w("EPDBle", "transfer failed")
        return resp
    }

    override fun transceive(raw: ByteArray): ByteArray? = ByteArray(0)

    /** a(): destroy. */
    override fun close() {
        if (scanning) scan(false)
        onCancel()
        working.set(false)
        synchronized(BleTransfer::class.java) {
            DriverLog.d("EPDBle", "ble destroy connection  ")
            ready = false
            val g = gatt
            if (g != null) {
                DriverLog.d("EPDBle", "gatt.disconnect")
                try { g.disconnect() } catch (_: Exception) {}
                try { g.close() } catch (_: Exception) {}
                gatt = null
            }
            rx = null
            tx = null
            instance = null
            context = null
        }
    }

    companion object {
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        private val TX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        private val RX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")

        @Volatile
        private var instance: BleTransfer? = null

        /**
         * b.a(Context), including the vendor quirk: the call that creates the singleton returns null,
         * the next call returns it (so every other session has no BLE transfer).
         */
        fun obtain(context: Context): BleTransfer? {
            if (instance == null) {
                synchronized(BleTransfer::class.java) {
                    if (instance == null) {
                        try {
                            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
                            val adapter = mgr?.adapter
                            if (adapter != null && adapter.isEnabled) {
                                instance = BleTransfer(context.applicationContext, adapter)
                            }
                        } catch (e: SecurityException) {
                            Log.w("EPDBle", "Bluetooth unavailable", e)
                        }
                        return null
                    }
                }
            }
            return instance
        }
    }
}
