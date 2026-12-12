package com.deekshith.tvsettingspro.adb

import android.util.Log
import android.util.Base64
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

object AdbCrypto {
    private const val KEY_BITS  = 2048
    private const val KEY_WORDS = KEY_BITS / 32   // 64
    private const val TAG = "AdbCrypto"

    data class KeyPair(val privateKey: PrivateKey, val publicKey: RSAPublicKey)

    fun loadOrGenerate(filesDir: File): KeyPair {
        Log.d(TAG,"loadOrGenerate() filesDir=$filesDir")
        val privFile = File(filesDir, "adbkey")
        val pubFile  = File(filesDir, "adbkey.pub")
        // Validate both files present and form a consistent pair before trusting them
        if (privFile.exists() && pubFile.exists()) {
            Log.d(TAG,"loadOrGenerate() existing key files found")
            runCatching {
                val kf   = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub  = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes())) as RSAPublicKey
                // Quick consistency check: sign a known token and verify — catches mismatched pairs
                if((priv as java.security.interfaces.RSAKey).modulus==pub.modulus){
                    Log.d(TAG,"loadOrGenerate() existing key pair valid")
                    return KeyPair(priv,pub)
                }
                Log.d(TAG,"loadOrGenerate() existing key pair inconsistent")
            }
            // Inconsistent pair — delete and regenerate
            privFile.delete(); pubFile.delete()
        }
        Log.d(TAG,"loadOrGenerate() generating new RSA key pair")
        val kg = KeyPairGenerator.getInstance("RSA").apply { initialize(KEY_BITS) }
        val kp = kg.generateKeyPair()
        // Write to temp files first, then rename atomically to avoid partial-write mismatch
        val privTmp = File(filesDir, "adbkey.tmp")
        val pubTmp  = File(filesDir, "adbkey.pub.tmp")
        privTmp.writeBytes(kp.private.encoded)
        pubTmp.writeBytes(kp.public.encoded)
        privTmp.renameTo(privFile)
        pubTmp.renameTo(pubFile)
        Log.d(TAG,"loadOrGenerate() new key pair written")
        return KeyPair(kp.private, kp.public as RSAPublicKey)
    }

    private val SHA1_PREFIX=byteArrayOf(0x30,0x21,0x30,0x09,0x06,0x05,0x2b,0x0e,0x03,0x02,0x1a,0x05,0x00,0x04,0x14)

    fun signToken(token:ByteArray,privateKey:PrivateKey):ByteArray=java.security.Signature.getInstance("NONEwithRSA").run{initSign(privateKey);update(SHA1_PREFIX+token);sign()}

    /**
     * Encode the public key in ADB's custom Montgomery-params binary format.
     *
     * adbd expects: RSAPublicKey { len(4LE), n0inv(4LE), n[64](LE words),
     *   rr[64](LE words), exponent(4LE) }, base64-encoded, then " host\n".
     *
     * This format matches what `adb_keys` stores and what adbd verifies during
     * the AUTH_RSA_PUBLIC step (which triggers the on-screen approval dialog).
     */
    fun encodePublicKey(pub: RSAPublicKey): ByteArray {
        val n   = pub.modulus
        val exp = pub.publicExponent.toInt()

        // n0inv = -(n^-1 mod 2^32) mod 2^32
        val r32   = BigInteger.ONE.shiftLeft(32)
        val n0inv = r32.subtract(n.mod(r32).modInverse(r32)).toInt()

        // rr = R^2 mod n  where R = 2^(32*KEY_WORDS)
        // BigInteger.TWO requires API 33; use valueOf(2) for minSdk 22 compatibility
        val R  = BigInteger.ONE.shiftLeft(32 * KEY_WORDS)
        val rr = R.modPow(BigInteger.valueOf(2), n)

        val buf = ByteBuffer.allocate(4 + 4 + KEY_WORDS * 4 + KEY_WORDS * 4 + 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(KEY_WORDS)
        buf.putInt(n0inv)
        toLEWords(n,  KEY_WORDS).forEach { buf.putInt(it) }
        toLEWords(rr, KEY_WORDS).forEach { buf.putInt(it) }
        buf.putInt(exp)

        val encoded = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        // Wire format: NUL-terminated C string — adbd reads it as a C string, not a file line
        return "$encoded TVSettingsPro@FireTV\u0000".toByteArray(Charsets.UTF_8)
    }

    private fun toLEWords(n: BigInteger, wordCount: Int): IntArray {
        val result = IntArray(wordCount)
        val mask   = BigInteger.valueOf(0xFFFFFFFFL)
        var rem    = n
        for (i in 0 until wordCount) {
            result[i] = rem.and(mask).toLong().toInt()
            rem = rem.shiftRight(32)
        }
        return result
    }
}
