package dev.libremoy.companion.ble.protocol

/**
 * Implements the MoYoung / Da Fit (com.crrepa) FE EA packet framing and multi-packet reassembly.
 *
 * Frame layout (k98.java):
 *   Byte 0: 0xFE (-2)
 *   Byte 1: 0xEA (-22)
 *   Byte 2: Flags/Length-Hi (0x10 if MTU==20, 0x20 if len<=255, or (len>>8)+0x20 if len>255)
 *   Byte 3: Length-Lo (total length = payload.size + 5)
 *   Byte 4: Opcode (1 byte)
 *   Byte 5+: Payload
 */
object FeEaFramer {
    const val HEADER_0: Byte = 0xFE.toByte()
    const val HEADER_1: Byte = 0xEA.toByte()

    fun buildPacket(opcode: Int, payload: ByteArray? = null, negotiatedMtu: Int = 247): ByteArray {
        val payloadLen = payload?.size ?: 0
        val totalLen = payloadLen + 5
        val packet = ByteArray(totalLen)
        packet[0] = HEADER_0
        packet[1] = HEADER_1
        packet[2] = when {
            negotiatedMtu <= 23 -> 0x10
            totalLen > 255 -> ((totalLen shr 8) + 0x20).toByte()
            else -> 0x20
        }
        packet[3] = (totalLen and 0xFF).toByte()
        packet[4] = (opcode and 0xFF).toByte()
        if (payload != null && payloadLen > 0) {
            System.arraycopy(payload, 0, packet, 5, payloadLen)
        }
        return packet
    }

    fun splitForMtu(packet: ByteArray, chunkSize: Int): List<ByteArray> {
        if (packet.size <= chunkSize) return listOf(packet)
        val chunks = ArrayList<ByteArray>((packet.size + chunkSize - 1) / chunkSize)
        var offset = 0
        while (offset < packet.size) {
            val len = minOf(chunkSize, packet.size - offset)
            chunks.add(packet.copyOfRange(offset, offset + len))
            offset += len
        }
        return chunks
    }
}

class FeEaReassembler {
    private var buffer: ByteArray? = null
    private var expectedLen: Int = 0

    data class Frame(val opcode: Int, val payload: ByteArray, val raw: ByteArray)

    @Synchronized
    fun feed(chunk: ByteArray): Frame? {
        if (chunk.isEmpty()) return null

        // Check if this is the start of a new FE EA frame
        if (chunk.size >= 5 && chunk[0] == FeEaFramer.HEADER_0 && chunk[1] == FeEaFramer.HEADER_1) {
            val flagHi = (chunk[2].toInt() and 0xFF)
            val lenHi = if (flagHi >= 0x20) (flagHi - 0x20) shl 8 else 0
            val lenLo = chunk[3].toInt() and 0xFF
            expectedLen = lenHi or lenLo
            if (expectedLen < 5) {
                reset()
                return null
            }
            buffer = chunk.copyOf()
        } else {
            val current = buffer ?: return null
            val combined = ByteArray(current.size + chunk.size)
            System.arraycopy(current, 0, combined, 0, current.size)
            System.arraycopy(chunk, 0, combined, current.size, chunk.size)
            buffer = combined
        }

        val current = buffer ?: return null
        if (current.size >= expectedLen) {
            val raw = current.copyOfRange(0, expectedLen)
            val opcode = raw[4].toInt() and 0xFF
            val payload = if (expectedLen > 5) raw.copyOfRange(5, expectedLen) else ByteArray(0)
            reset()
            return Frame(opcode, payload, raw)
        }
        return null
    }

    @Synchronized
    fun reset() {
        buffer = null
        expectedLen = 0
    }
}
