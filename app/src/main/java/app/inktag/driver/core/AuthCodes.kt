package app.inktag.driver.core

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Platform-neutral part of the authorisation table (vendor `AuthUtil`, `utils.a`, `utils.f.a(String, f)`):
 * AES-256-CBC/PKCS7 decryption of the base64 table, JSON parsing and SN-head lookup.
 */
object AuthCodes {
    private val list: MutableList<Map<String, Any?>> = ArrayList()
    private val lock = Any()

    /** utils.a.a(String): Base64 (android NO_WRAP decoder, skipping non-alphabet chars) + AES/CBC/PKCS7. */
    fun decrypt(encrypted: String): String {
        if (encrypted.isBlank()) throw Exception("ciphertext is empty")
        val data = base64Decode(encrypted)
        val iv = IvParameterSpec(Hex.decode("FFDF8EFE286B453A45654C84AB37EC54"))
        val key = SecretKeySpec(Hex.decode("FFDF8EFE286B453A45654C84AB37EC5460C75D4C5BCFBD34002919E37933FEA5"), "AES")
        // PKCS7 and PKCS5 padding are identical for AES' 16-byte blocks.
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key, iv)
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    /**
     * f.a(String, onFail): decrypt + parse + install. Returns false after invoking [onFail] with
     * "parse error, try again" on any problem (including an empty list, which fails on `list.get(0)`).
     */
    fun install(encrypted: String, onFail: (String) -> Unit): Boolean {
        return try {
            val plain = decrypt(encrypted)
            @Suppress("UNCHECKED_CAST")
            val parsed = Json.parse(plain) as List<Map<String, Any?>>
            parsed[0] // the vendor read the first entry here, so an empty list fails as it did
            // Only the size: the list holds every unlock code, and the log is meant to be shared.
            DriverLog.d("unlock list loaded: ${parsed.size} entries")
            synchronized(lock) {
                list.clear()
                list.addAll(parsed)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            onFail("parse error, try again")
            false
        }
    }

    /** AuthUtil.recognizeProduct(snHead): the auth code (tag password) for a 5-character SN head. */
    /** Returned (as the vendor did) when the unlock list is not loaded; never a real code. */
    const val NOT_LOADED = "unlock list not loaded"

    fun recognizeProduct(snHead: String): String {
        val snapshot = synchronized(lock) { ArrayList(list) }
        if (snapshot.isEmpty()) {
            DriverLog.d("unlock list not loaded")
            return NOT_LOADED
        }
        for (map in snapshot) {
            if (snHead == map["SNCodeHead"]) {
                DriverLog.d("unlock code found") // the code itself is a secret
                return map["authCode"] as String
            }
        }
        DriverLog.d("no unlock code for this SN head")
        return ""
    }

    fun isLoaded(): Boolean = synchronized(lock) { list.isNotEmpty() }

    private fun base64Decode(s: String): ByteArray {
        val out = java.io.ByteArrayOutputStream(s.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (ch in s) {
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+' -> 62
                '/' -> 63
                '=' -> break
                else -> continue
            }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    /** Minimal lenient JSON reader (objects, arrays, strings, numbers as Double, booleans, null). */
    internal object Json {
        fun parse(s: String): Any? {
            val p = P(s)
            val v = p.value()
            p.ws()
            return v
        }

        private class P(val s: String) {
            var i = 0
            fun ws() {
                while (i < s.length && s[i].isWhitespace()) i++
            }

            fun value(): Any? {
                ws()
                if (i >= s.length) throw IllegalArgumentException("eof")
                return when (val c = s[i]) {
                    '{' -> obj()
                    '[' -> arr()
                    '"' -> str()
                    't' -> { expect("true"); true }
                    'f' -> { expect("false"); false }
                    'n' -> { expect("null"); null }
                    else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("bad json at $i")
                }
            }

            fun expect(w: String) {
                if (!s.startsWith(w, i)) throw IllegalArgumentException("bad json at $i")
                i += w.length
            }

            fun obj(): Map<String, Any?> {
                val m = LinkedHashMap<String, Any?>()
                i++
                ws()
                if (s[i] == '}') { i++; return m }
                while (true) {
                    ws()
                    val k = str()
                    ws()
                    if (s[i] != ':') throw IllegalArgumentException("bad json at $i")
                    i++
                    m[k] = value()
                    ws()
                    when (s[i++]) {
                        ',' -> continue
                        '}' -> return m
                        else -> throw IllegalArgumentException("bad json at $i")
                    }
                }
            }

            fun arr(): List<Any?> {
                val l = ArrayList<Any?>()
                i++
                ws()
                if (s[i] == ']') { i++; return l }
                while (true) {
                    l.add(value())
                    ws()
                    when (s[i++]) {
                        ',' -> continue
                        ']' -> return l
                        else -> throw IllegalArgumentException("bad json at $i")
                    }
                }
            }

            fun str(): String {
                if (s[i] != '"') throw IllegalArgumentException("bad json at $i")
                i++
                val sb = StringBuilder()
                while (true) {
                    val c = s[i++]
                    when (c) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            when (val e = s[i++]) {
                                'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                                'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                                'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                                else -> sb.append(e)
                            }
                        }
                        else -> sb.append(c)
                    }
                }
            }

            fun num(): Double {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
                return s.substring(st, i).toDouble()
            }
        }
    }
}
