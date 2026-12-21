package com.openremote.app.driver

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Tiny protobuf writer: just enough for the Android TV remote protocol. */
class Pb {
    private val out = ByteArrayOutputStream()

    private fun writeVar(v0: Long) {
        var v = v0
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    fun varint(field: Int, v: Long): Pb { writeVar((field shl 3).toLong()); writeVar(v); return this }
    fun bytes(field: Int, b: ByteArray): Pb {
        writeVar(((field shl 3) or 2).toLong()); writeVar(b.size.toLong()); out.write(b); return this
    }
    fun str(field: Int, s: String): Pb = bytes(field, s.toByteArray())
    fun msg(field: Int, m: Pb): Pb = bytes(field, m.build())
    fun build(): ByteArray = out.toByteArray()

    /** Length-prefixed frame, as the TV expects on the wire. */
    fun frame(): ByteArray {
        val body = build()
        val head = Pb()
        head.writeVar(body.size.toLong())
        return head.build() + body
    }
}

/** Tiny protobuf reader (top-level fields only). */
class PbMsg(data: ByteArray) {
    private val longs = HashMap<Int, Long>()
    private val blobs = HashMap<Int, ByteArray>()

    init {
        var pos = 0
        fun readVar(): Long {
            var shift = 0
            var result = 0L
            while (pos < data.size) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return result
        }
        try {
            while (pos < data.size) {
                val tag = readVar()
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> longs[field] = readVar()
                    1 -> pos += 8
                    2 -> {
                        val n = readVar().toInt()
                        blobs[field] = data.copyOfRange(pos, pos + n)
                        pos += n
                    }
                    5 -> pos += 4
                    else -> pos = data.size
                }
            }
        } catch (_: Exception) { }
    }

    fun has(field: Int) = longs.containsKey(field) || blobs.containsKey(field)
    fun long(field: Int): Long? = longs[field]
    fun sub(field: Int): PbMsg? = blobs[field]?.let { PbMsg(it) }

    companion object {
        /** Reads one length-prefixed message from a stream; null when the stream ended. */
        fun readFrame(input: InputStream): ByteArray? {
            var shift = 0
            var len = 0
            while (true) {
                val b = input.read()
                if (b < 0) return null
                len = len or ((b and 0x7F) shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            val buf = ByteArray(len)
            var off = 0
            while (off < len) {
                val n = input.read(buf, off, len - off)
                if (n < 0) return null
                off += n
            }
            return buf
        }
    }
}
