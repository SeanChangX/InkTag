package app.inktag.driver

import android.nfc.Tag
import android.nfc.tech.NfcA
import android.os.Binder
import android.os.Bundle
import android.os.IInterface
import android.os.Parcel
import app.inktag.driver.testsim.SimTag
import java.lang.reflect.Proxy

/**
 * A real android.nfc.tech.NfcA whose (hidden) android.nfc.INfcTag service is a dynamic proxy
 * forwarding to [SimTag]. Hidden constructors are avoided: Tag and TransceiveResult are created
 * through their Parcelable CREATORs (Parcel performs the reflection, so no hidden-API exemption is
 * needed); direct reflection is only a fallback.
 */
object FakeNfc {
    private const val HANDLE = 7

    fun nfcA(sim: SimTag): NfcA = NfcA.get(tag(sim)) ?: throw IllegalStateException("NfcA.get returned null")

    /** An android.nfc.Tag (NfcA technology) served by [sim]. */
    fun tag(sim: SimTag): Tag {
        val itf = Class.forName("android.nfc.INfcTag")
        val binder = Binder()
        val svc = Proxy.newProxyInstance(FakeNfc::class.java.classLoader, arrayOf(itf)) { p, m, a ->
            when (m.name) {
                "connect" -> sim.connect(a[0] as Int, a[1] as Int)
                "reconnect" -> sim.reconnect(a[0] as Int)
                "setTimeout" -> sim.setTimeout(a[0] as Int, a[1] as Int)
                "resetTimeouts" -> { sim.resetTimeouts(); null }
                "isPresent" -> sim.isPresent(a[0] as Int)
                "isTagUpToDate" -> true
                "getMaxTransceiveLength" -> 253
                "transceive" -> transceiveResult(sim.transceive(a[1] as ByteArray))
                "asBinder" -> binder
                "hashCode" -> System.identityHashCode(p)
                "equals" -> p === a[0]
                "toString" -> "SimINfcTag"
                else -> {
                    sim.log().add("T unexpected " + m.name)
                    when (m.returnType) {
                        java.lang.Boolean.TYPE -> false
                        Integer.TYPE -> 0
                        else -> null
                    }
                }
            }
        } as IInterface
        binder.attachInterface(svc, "android.nfc.INfcTag")
        val extras = Bundle().apply {
            putShort("sak", 0)
            putByteArray("atqa", byteArrayOf(0x44, 0))
        }
        val id = byteArrayOf(0x04, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
        val tag = try {
            // Tag.writeToParcel layout: id (with null marker), tech count + int[], Bundle[], handle, cookie, isMock, binder
            val p = Parcel.obtain()
            p.writeInt(id.size); p.writeByteArray(id)
            p.writeInt(1); p.writeIntArray(intArrayOf(1))
            p.writeTypedArray(arrayOf(extras), 0)
            p.writeInt(HANDLE)
            p.writeLong(0L)
            p.writeInt(0)
            p.writeStrongBinder(binder)
            p.setDataPosition(0)
            Tag.CREATOR.createFromParcel(p).also { p.recycle() }
        } catch (e: Exception) {
            Tag::class.java.getConstructor(ByteArray::class.java, IntArray::class.java, Array<Bundle>::class.java, Integer.TYPE, java.lang.Long.TYPE, itf)
                .newInstance(id, intArrayOf(1), arrayOf(extras), HANDLE, 0L, svc)
        }
        return tag
    }

    /** android.nfc.TransceiveResult via Parcel: int result; if success: int len + byte[]. */
    private fun transceiveResult(r: SimTag.Result): Any {
        val p = Parcel.obtain()
        p.writeString("android.nfc.TransceiveResult")
        p.writeInt(r.status)
        if (r.status == SimTag.RESULT_SUCCESS) {
            p.writeInt(r.data.size)
            p.writeByteArray(r.data)
        }
        p.setDataPosition(0)
        @Suppress("DEPRECATION")
        val v = p.readParcelable<android.os.Parcelable>(FakeNfc::class.java.classLoader)!!
        p.recycle()
        return v
    }
}
