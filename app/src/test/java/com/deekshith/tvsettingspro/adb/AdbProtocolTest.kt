package com.deekshith.tvsettingspro.adb

import org.junit.Assert.*
import org.junit.Test

class AdbProtocolTest {

    @Test
    fun `protocol constants match AOSP little-endian wire format`() {
        // "AUTH" in little-endian = 0x48545541 (H=0x48, T=0x54, U=0x55, A=0x41)
        assertEquals(0x48545541, AdbProtocol.CMD_AUTH)
        // "OPEN"
        assertEquals(0x4e45504f, AdbProtocol.CMD_OPEN)
        // "WRTE"
        assertEquals(0x45545257, AdbProtocol.CMD_WRTE)
        // "OKAY"
        assertEquals(0x59414b4f, AdbProtocol.CMD_OKAY)
        // "CLSE"
        assertEquals(0x45534c43, AdbProtocol.CMD_CLSE)
        // "CNXN"
        assertEquals(0x4e584e43, AdbProtocol.CMD_CNXN)
    }

    @Test
    fun `magic is bitwise inverse of command`() {
        listOf(
            AdbProtocol.CMD_AUTH, AdbProtocol.CMD_OPEN, AdbProtocol.CMD_WRTE,
            AdbProtocol.CMD_OKAY, AdbProtocol.CMD_CLSE, AdbProtocol.CMD_CNXN
        ).forEach { cmd ->
            assertEquals("magic mismatch for cmd 0x${cmd.toString(16)}", cmd.inv(), AdbProtocol.magic(cmd))
        }
    }

    @Test
    fun `additive checksum is sum of unsigned bytes`() {
        val data = byteArrayOf(1, 2, 3, 0xFF.toByte())
        // sum = 1 + 2 + 3 + 255 = 261 -> 0x105
        assertEquals(261, AdbProtocol.checksum(data))
    }

    @Test
    fun `additive checksum of empty data is zero`() {
        assertEquals(0, AdbProtocol.checksum(ByteArray(0)))
    }
}
