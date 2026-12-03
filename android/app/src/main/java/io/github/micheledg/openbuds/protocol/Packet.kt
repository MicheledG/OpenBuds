// SPDX-License-Identifier: GPL-3.0-or-later
// Packet framing of soundcore earbuds. The layout and checksum follow
// OpenSCQ30 (https://github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later,
// Copyright Oppzippy and contributors). See adr/0002-native-protocol-per-platform.md.
package io.github.micheledg.openbuds.protocol

enum class Direction(val prefix: ByteArray) {
    Outbound(byteArrayOf(0x08, 0xEE.toByte(), 0x00, 0x00, 0x00)),
    Inbound(byteArrayOf(0x09, 0xFF.toByte(), 0x00, 0x00, 0x01)),
}

data class Command(val group: Int, val id: Int) {
    /** Set commands have the high bit of the id set. */
    val isWrite: Boolean get() = id and 0x80 != 0

    override fun toString(): String = "%02x %02x".format(group, id)

    companion object {
        val RequestState = Command(0x01, 0x01)

        /** Pushed by the earbuds: [left, right, case] battery levels. */
        val BatteryUpdate = Command(0x01, 0x03)

        /** Pushed when an earbud goes into or comes out of the case. Layout unknown. */
        val TwsUpdate = Command(0x01, 0x02)

        /** Pushed on charging changes by older models; not seen from the D1206 yet. */
        val ChargingUpdate = Command(0x01, 0x04)

        /** Pushed when an earbud is taken out of or put back in the ear. Body not decoded. */
        val WearUpdate = Command(0x01, 0xBC)

        /** Pushed by the earbuds when the listening mode changes. */
        val SoundModesUpdate = Command(0x06, 0x01)
        val SetSoundModes = Command(0x06, 0x81)

        /**
         * Wearing detection ("Pause when removed") on/off, one byte. From OpenSCQ30 (SET_WEARING_DETECTION_COMMAND,
         * also its auto play/pause); confirmed on the D1206, which reports the setting in state entry 27.
         */
        val SetWearingDetection = Command(0x01, 0x81)

        /**
         * Read request with a one-byte setting id; 41 08 08 asks for wearing detection and the earbuds
         * answer 41 08 [08, 00 or 01]. From OpenSCQ30 pull request 414 (Liberty 5 Pro), confirmed on the D1206.
         */
        val WearingDetectionQuery = Command(0x41, 0x08)
    }
}

class Packet(val direction: Direction, val command: Command, val body: ByteArray = ByteArray(0)) {
    fun bytes(): ByteArray {
        val length = OVERHEAD + body.size
        val out = ByteArray(length)
        direction.prefix.copyInto(out)
        out[5] = command.group.toByte()
        out[6] = command.id.toByte()
        out[7] = (length and 0xFF).toByte()
        out[8] = (length shr 8).toByte()
        body.copyInto(out, 9)
        out[length - 1] = checksum(out, length - 1)
        return out
    }

    override fun toString(): String = "Packet($command, ${body.size} bytes)"

    companion object {
        /** Five direction bytes, two command bytes, two length bytes, one checksum byte. */
        const val OVERHEAD = 10

        fun checksum(bytes: ByteArray, count: Int = bytes.size): Byte {
            var sum = 0
            for (i in 0 until count) sum += bytes[i].toInt() and 0xFF
            return (sum and 0xFF).toByte()
        }
    }
}

/**
 * Reassembles inbound packets from an RFCOMM byte stream. Bytes before a
 * valid header and packets with a bad checksum are dropped.
 */
class PacketDecoder {
    private var buffer = ByteArray(0)

    fun feed(bytes: ByteArray, count: Int = bytes.size): List<Packet> {
        buffer += bytes.copyOf(count)
        val packets = mutableListOf<Packet>()
        val prefix = Direction.Inbound.prefix
        while (true) {
            val start = indexOf(prefix, buffer)
            if (start < 0) {
                val keep = minOf(buffer.size, prefix.size - 1)
                buffer = buffer.copyOfRange(buffer.size - keep, buffer.size)
                return packets
            }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 9) return packets
            val length = (buffer[7].toInt() and 0xFF) or ((buffer[8].toInt() and 0xFF) shl 8)
            if (length < Packet.OVERHEAD) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            if (buffer.size < length) return packets
            if (Packet.checksum(buffer, length - 1) == buffer[length - 1]) {
                packets += Packet(
                    Direction.Inbound,
                    Command(buffer[5].toInt() and 0xFF, buffer[6].toInt() and 0xFF),
                    buffer.copyOfRange(9, length - 1),
                )
                buffer = buffer.copyOfRange(length, buffer.size)
            } else {
                buffer = buffer.copyOfRange(1, buffer.size)
            }
        }
    }

    private fun indexOf(needle: ByteArray, haystack: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}

object Hex {
    fun decode(hex: String): ByteArray {
        val clean = hex.filterNot { it.isWhitespace() }
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun encode(bytes: ByteArray, separator: String = ""): String =
        bytes.joinToString(separator) { "%02x".format(it.toInt() and 0xFF) }
}
