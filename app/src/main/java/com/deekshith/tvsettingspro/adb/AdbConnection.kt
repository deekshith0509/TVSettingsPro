package com.deekshith.tvsettingspro.adb

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin ADB-over-TCP client. Connects to adbd at localhost:5555 from within
 * the app itself — no PC required. Protocol based on AOSP adb spec + cgutman/AdbLib.
 *
 * AUTH flow:
 *   1. Client → CNXN
 *   2. Server → AUTH(TOKEN, 20-byte challenge)
 *   3. Client → AUTH(SIGNATURE, RSA-signed token)
 *   4a. Key trusted → Server → CNXN   (connected, no dialog)
 *   4b. Key unknown → Server → AUTH(TOKEN) again
 *   5. Client → AUTH(RSA_PUBLIC, pubkey_blob) — triggers "Allow debugging?" dialog on TV
 *   6. User approves with remote → Server → CNXN   (connected)
 */
class AdbConnection(
    private val host: String = "127.0.0.1",
    private val port: Int = 5555
) : Closeable {

    private inner class Stream(val localId: Int) {
        @Volatile var remoteId: Int = 0
        val output       = LinkedBlockingQueue<ByteArray>()
        val closedLatch  = CountDownLatch(1)
        @Volatile var closed = false
    }

    private lateinit var socket: Socket
    private lateinit var inp: DataInputStream
    private lateinit var out: OutputStream
    private val nextId  = AtomicInteger(1)
    private val streams = ConcurrentHashMap<Int, Stream>()
    @Volatile private var readLoopActive = false

    /**
     * Connect and authenticate. Blocks on this thread.
     * @param approvalTimeoutMs seconds the user has to approve the "Allow debugging?" dialog.
     * @return true on success, false on auth failure.
     */
    fun connect(filesDir: File, approvalTimeoutMs: Long = 60_000): Boolean {
        val keys = AdbCrypto.loadOrGenerate(filesDir)
        socket   = Socket(host, port)
        socket.soTimeout = 15_000   // Bug 9: 10s was too short on slow/busy TVs
        inp = DataInputStream(socket.getInputStream())
        out = socket.getOutputStream()

        AdbProtocol.writeMessage(out, AdbProtocol.makeCnxn())

        var sigSent    = false
        var pubKeySent = false

        while (true) {
            val msg = AdbProtocol.readMessage(inp)
            when (msg.command) {
                AdbProtocol.CMD_AUTH -> when (msg.arg0) {
                    AdbProtocol.AUTH_TOKEN -> when {
                        !sigSent -> {
                            // Try the RSA signature; adbd accepts if our key is already trusted.
                            val sig = AdbCrypto.signToken(msg.data, keys.privateKey)
                            AdbProtocol.writeMessage(out, AdbProtocol.makeAuthSig(sig))
                            sigSent = true
                        }
                        !pubKeySent -> {
                            // Signature rejected (key not in adb_keys yet). Send public key —
                            // this triggers the "Allow ADB debugging?" dialog on the TV screen.
                            val pub = AdbCrypto.encodePublicKey(keys.publicKey)
                            AdbProtocol.writeMessage(out, AdbProtocol.makeAuthPub(pub))
                            pubKeySent = true
                            socket.soTimeout = approvalTimeoutMs.toInt().coerceIn(30_000, 120_000)
                        }
                        else -> return false   // dialog rejected or timed out
                    }
                }
                AdbProtocol.CMD_CNXN -> {
                    // Handshake complete
                    socket.soTimeout = 0
                    startReadLoop()
                    return true
                }
            }
        }
    }

    /** Structured result from execResult(); use exec() for simple string results. */
    data class CommandResult(
        val output: String,
        val timedOut: Boolean,
        val durationMs: Long
    )

    /**
     * Open a shell stream, run [cmd], collect output until CLSE, return trimmed result.
     * Runs on the calling thread — do NOT call on the main thread.
     */
    fun exec(cmd: String, timeoutMs: Long = 15_000): String = execResult(cmd, timeoutMs).output

    fun execResult(cmd: String, timeoutMs: Long = 15_000): CommandResult {
        val start = System.currentTimeMillis()
        val raw = execRaw(cmd, timeoutMs)
        return CommandResult(raw.first, raw.second, System.currentTimeMillis() - start)
    }

    private fun execRaw(cmd: String, timeoutMs: Long): Pair<String, Boolean> {
        val lid    = nextId.getAndIncrement()
        val stream = Stream(lid)
        streams[lid] = stream

        synchronized(out) {
            AdbProtocol.writeMessage(out, AdbProtocol.makeOpen(lid, "shell:$cmd"))
        }

        val completed = stream.closedLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
        streams.remove(lid)

        if (!completed && stream.remoteId != 0) {
            runCatching {
                synchronized(out) {
                    AdbProtocol.writeMessage(out, AdbProtocol.makeClose(lid, stream.remoteId))
                }
            }
        }

        val sb = StringBuilder()
        while (true) sb.append(String(stream.output.poll() ?: break, Charsets.UTF_8))
        return sb.toString().trimEnd() to !completed
    }

    private fun startReadLoop() {
        readLoopActive = true
        Thread({
            try {
                while (readLoopActive) dispatch(AdbProtocol.readMessage(inp))
            } catch (_: Exception) {
                readLoopActive = false
                streams.values.forEach { it.closedLatch.countDown() }
            }
        }, "adb-read").also { it.isDaemon = true; it.start() }
    }

    private fun dispatch(msg: AdbProtocol.Message) {
        when (msg.command) {
            AdbProtocol.CMD_OKAY -> {
                // arg0 = remoteId, arg1 = localId
                streams[msg.arg1]?.remoteId = msg.arg0
            }
            AdbProtocol.CMD_WRTE -> {
                // arg0 = remoteId, arg1 = localId
                streams[msg.arg1]?.let { s ->
                    s.output.offer(msg.data)
                    synchronized(out) {
                        AdbProtocol.writeMessage(out, AdbProtocol.makeOkay(msg.arg1, msg.arg0))
                    }
                }
            }
            AdbProtocol.CMD_CLSE -> {
                // arg0 = remoteId, arg1 = localId
                streams[msg.arg1]?.let { s ->
                    s.closed = true
                    s.closedLatch.countDown()
                    synchronized(out) {
                        AdbProtocol.writeMessage(out, AdbProtocol.makeClose(msg.arg1, msg.arg0))
                    }
                }
            }
        }
    }

    override fun close() {
        readLoopActive = false
        runCatching { socket.close() }
        streams.values.forEach { it.closedLatch.countDown() }
        streams.clear()
    }

    val isConnected: Boolean get() = readLoopActive && ::socket.isInitialized && !socket.isClosed
}
