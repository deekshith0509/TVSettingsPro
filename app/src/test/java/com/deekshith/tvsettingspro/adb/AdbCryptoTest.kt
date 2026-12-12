package com.deekshith.tvsettingspro.adb

import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature

class AdbCryptoTest{
    @Test fun tokenIsSignedAsPrecomputedSha1Digest(){
        val k=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
        val data="challenge".toByteArray()
        val signature=AdbCrypto.signToken(MessageDigest.getInstance("SHA-1").digest(data),k.private)
        assertTrue(Signature.getInstance("SHA1withRSA").run{initVerify(k.public);update(data);verify(signature)})
    }
}
