package com.deekshith.tvsettingspro.adb

import java.io.DataInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * ADB wire protocol framing.
 *
 * Each message: { cmd(4LE) arg0(4LE) arg1(4LE) dataLen(4LE) crc32(4LE) magic(4LE) data[] }
 * magic = cmd XOR 0xFFFFFFFF
 *
 * Classic TCP flow (pre-API 30, all Fire TV / Fire OS 6-7):
 *   Client: CNXN → Server: AUTH(TOKEN) → Client: AUTH(SIG) →
 *   [trusted]  Server: CNXN  ← connected
 *   [unknown]  Server: AUTH(TOKEN) again → Client: AUTH(RSA_PUBLIC) →
 *              adbd shows dialog → user approves → Server: CNXN ← connected
 */
object AdbProtocol {
    const val CMD_CNXN = 0x4e584e43
    const val CMD_AUTH = 0x41555448
    const val CMD_OPEN = 0x4f50454e
    const val CMD_OKAY = 0x59414b4f
    const val CMD_CLSE = 0x45534c43
    const val CMD_WRTE = 0x57525445

    const val AUTH_TOKEN      = 1
    const val AUTH_SIGNATURE  = 2
    const val AUTH_RSAPUBKEY  = 3

    const val ADB_VERSION = 0x01000000
    const val MAX_DATA    = 65536

    data class Message(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val data: ByteArray = ByteArray(0)
    )

    fun writeMessage(out: OutputStream, msg: Message) {
        val crc = if (msg.data.isEmpty()) 0 else { val c = CRC32(); c.update(msg.data); c.value.toInt() }
        val buf = ByteBuffer.allocate(24 + msg.data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(msg.command)
        buf.putInt(msg.arg0)
        buf.putInt(msg.arg1)
        buf.putInt(msg.data.size)
        buf.putInt(crc)
        buf.putInt(msg.command.inv())   // magic = cmd ^ 0xFFFFFFFF
        buf.put(msg.data)
        out.write(buf.array())
        out.flush()
    }

    fun readMessage(inp: DataInputStream): Message {
        val hdr = ByteArray(24).also { inp.readFully(it) }
        val buf = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val cmd     = buf.int
        val arg0    = buf.int
        val arg1    = buf.int
        val dataLen = buf.int
        buf.int                      // skip crc32
        val magic   = buf.int
        // Validate ADB framing: magic must be bitwise-NOT of command.
        // If this fails, another service (DroidServe, ADB proxy) is on port 5555.
        if (magic != cmd.inv()) {
            throw java.io.IOException(
                "ADB protocol magic mismatch (expected 0x${"%08X".format(cmd.inv())}, " +
                "got 0x${"%08X".format(magic)}). Port 5555 is in use by a non-ADB service."
            )
        }
        if (dataLen < 0 || dataLen > MAX_DATA) {
            throw java.io.IOException("ADB protocol: invalid dataLen=$dataLen — not an ADB service on port 5555.")
        }
        val data = if (dataLen > 0) ByteArray(dataLen).also { inp.readFully(it) } else ByteArray(0)
        return Message(cmd, arg0, arg1, data)
    }

    fun makeCnxn(id: String = "host::TVSettingsPro"): Message =
        Message(CMD_CNXN, ADB_VERSION, MAX_DATA, "$id\u0000".toByteArray())

    fun makeAuthSig(sig: ByteArray)     = Message(CMD_AUTH, AUTH_SIGNATURE, 0, sig)
    fun makeAuthPub(pub: ByteArray)     = Message(CMD_AUTH, AUTH_RSAPUBKEY, 0, pub)

    fun makeOpen(lid: Int, svc: String) =
        Message(CMD_OPEN, lid, 0, "$svc\u0000".toByteArray())

    fun makeOkay(lid: Int, rid: Int)    = Message(CMD_OKAY, lid, rid)
    fun makeClose(lid: Int, rid: Int)   = Message(CMD_CLSE, lid, rid)
    fun makeWrite(lid: Int, rid: Int, data: ByteArray) = Message(CMD_WRTE, lid, rid, data)
}
