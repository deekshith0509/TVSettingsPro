package com.deekshith.tvsettingspro.service

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for DNS packet parsing and NXDOMAIN response building.
 *
 * Tests operate on raw byte arrays so they run as plain JVM tests (no Android SDK).
 * The parser logic is extracted here to avoid instantiating the VpnService.
 */
class DnsParserTest {

    // Build a minimal DNS query packet for a given domain
    private fun buildDnsQuery(domain: String, txId: Int = 0x1234): ByteArray {
        val labels = domain.split('.')
        val questionBytes = mutableListOf<Byte>()
        for (label in labels) {
            questionBytes.add(label.length.toByte())
            label.forEach { questionBytes.add(it.code.toByte()) }
        }
        questionBytes.add(0) // root label
        questionBytes.add(0); questionBytes.add(1) // QTYPE A
        questionBytes.add(0); questionBytes.add(1) // QCLASS IN

        val packet = ByteArray(12 + questionBytes.size)
        packet[0] = (txId shr 8).toByte()
        packet[1] = (txId and 0xFF).toByte()
        // Flags: standard query (0x0100)
        packet[2] = 0x01; packet[3] = 0x00
        // QDCOUNT = 1
        packet[4] = 0; packet[5] = 1
        // ANCOUNT, NSCOUNT, ARCOUNT = 0
        for (i in 6..11) packet[i] = 0
        questionBytes.forEachIndexed { i, b -> packet[12 + i] = b }
        return packet
    }

    private fun parseDnsQueryDomain(dns: ByteArray): String? {
        if (dns.size < 12) return null
        val sb = StringBuilder()
        var i = 12
        while (i < dns.size) {
            val labelLen = dns[i].toInt() and 0xFF
            if (labelLen == 0) break
            if (labelLen > 63 || i + labelLen >= dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, i + 1, labelLen, Charsets.US_ASCII))
            i += labelLen + 1
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    @Test
    fun `parseDnsQueryDomain extracts simple domain`() {
        val pkt = buildDnsQuery("example.com")
        assertEquals("example.com", parseDnsQueryDomain(pkt))
    }

    @Test
    fun `parseDnsQueryDomain extracts multi-label domain`() {
        val pkt = buildDnsQuery("ads.doubleclick.net")
        assertEquals("ads.doubleclick.net", parseDnsQueryDomain(pkt))
    }

    @Test
    fun `parseDnsQueryDomain returns null for too-short packet`() {
        assertNull(parseDnsQueryDomain(ByteArray(10)))
    }

    @Test
    fun `parseDnsQueryDomain returns null for empty label`() {
        // 12-byte header + single 0x00 (empty domain)
        val pkt = ByteArray(13)
        pkt[5] = 1 // QDCOUNT = 1
        assertNull(parseDnsQueryDomain(pkt))
    }

    @Test
    fun `isDomainBlocked matches exact domain`() {
        assertTrue(AdBlockVpnService.isDomainBlocked("doubleclick.net"))
    }

    @Test
    fun `isDomainBlocked matches subdomain`() {
        assertTrue(AdBlockVpnService.isDomainBlocked("ads.doubleclick.net"))
        assertTrue(AdBlockVpnService.isDomainBlocked("stats.g.doubleclick.net"))
    }

    @Test
    fun `isDomainBlocked is case-insensitive`() {
        assertTrue(AdBlockVpnService.isDomainBlocked("DoUbLeClIcK.NeT"))
    }

    @Test
    fun `isDomainBlocked trims trailing dot`() {
        assertTrue(AdBlockVpnService.isDomainBlocked("doubleclick.net."))
    }

    @Test
    fun `isDomainBlocked does not match unrelated domain`() {
        assertFalse(AdBlockVpnService.isDomainBlocked("example.com"))
        assertFalse(AdBlockVpnService.isDomainBlocked("youtube.com"))
    }

    @Test
    fun `isDomainBlockedWithRule distinguishes custom vs built-in`() {
        val before = AdBlockVpnService.customBlocked
        try {
            AdBlockVpnService.customBlocked = setOf("my-custom-tracker.com")
            val (blocked1, rule1) = AdBlockVpnService.isDomainBlockedWithRule("my-custom-tracker.com")!!
            assertTrue(blocked1)
            assertEquals("custom", rule1)

            val (blocked2, rule2) = AdBlockVpnService.isDomainBlockedWithRule("doubleclick.net")!!
            assertTrue(blocked2)
            assertEquals("built-in", rule2)
        } finally {
            AdBlockVpnService.customBlocked = before
        }
    }
}
