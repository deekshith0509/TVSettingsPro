package com.deekshith.tvsettingspro.service

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DNS-based ad blocker VPN service.
 *
 * Strategy: Creates a TUN interface, routes DNS (port 53) queries through it,
 * rewrites DNS responses to NXDOMAIN for blocked domains. All other traffic
 * passes through normally via the real network. Uses a local DNS proxy loop
 * on 10.0.0.2 which intercepts port-53 UDP traffic and queries upstream DNS
 * only for non-blocked domains.
 *
 * This is how Blokada/DNS66 work on non-rooted Android 5+.
 */
class AdBlockVpnService : VpnService() {

    companion object {
        const val TAG = "AdBlockVpn"
        const val ACTION_START = "com.deekshith.tvsettingspro.VPN_START"
        const val ACTION_STOP = "com.deekshith.tvsettingspro.VPN_STOP"
        const val PREF_DNS = "vpn_dns"
        const val PREF_ENABLED = "vpn_enabled"

        // Upstream DNS to use for allowed queries
        var upstreamDns = "94.140.14.14" // AdGuard by default

        // Ad/tracking domains to block (returns NXDOMAIN)
        val BLOCKED_DOMAINS = setOf(
            // YouTube ads
            "googlesyndication.com",
            "doubleclick.net",
            "googleadservices.com",
            "ads.youtube.com",
            "ad.youtube.com",
            "advertising.youtube.com",
            "ads.google.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "www.googleadservices.com",
            // Generic ad networks
            "ads.twitter.com",
            "analytics.twitter.com",
            "connect.facebook.net",
            "graph.facebook.com",
            "an.facebook.com",
            "analytics.facebook.com",
            "ads.facebook.com",
            "amazon-adsystem.com",
            "aax.amazon-adsystem.com",
            "mopub.com",
            "admob.googleapis.com",
            "pubads.g.doubleclick.net",
            "googletagmanager.com",
            "googletagservices.com",
            "google-analytics.com",
            "analytics.google.com",
            "stats.g.doubleclick.net",
            "cm.g.doubleclick.net",
            // Additional big ad/tracking networks (mobile + smart-TV)
            "adcolony.com",
            "applovin.com",
            "app-measurement.com",
            "unityads.unity3d.com",
            "unity3dusercontent.com",
            "adsafeprotected.com",
            "moatads.com",
            "scorecardresearch.com",
            "chartbeat.com",
            "criteo.com",
            "criteo.net",
            "taboola.com",
            "outbrain.com",
            "adnxs.com",
            "rubiconproject.com",
            "pubmatic.com",
            "openx.net",
            "casalemedia.com",
            "smartadserver.com",
            "inmobi.com",
            "startappservice.com",
            "flurry.com",
            "vungle.com",
            "chartboost.com",
            "supersonicads.com",
            "ironsrc.com",
            "mixpanel.com",
            "branch.io",
            "adjust.com",
            "appsflyer.com",
            "kochava.com",
            "bugsnag.com",
            "sentry.io",
            "amplitude.com",
            "segment.io",
            "segment.com",
            "yandex.ru",
            "mc.yandex.ru",
            "hotjar.com",
            "quantserve.com",
            "quantcount.com",
            "zedo.com",
            "adform.net",
            "teads.tv",
            "sharethrough.com",
            "smaato.net",
            "mgid.com",
            "propellerads.com",
            "onesignal.com",
            "doubleverify.com",
            // Smart-TV ACR / telemetry
            "samba.tv",
            "sambatv.com",
            "tvinteractive.tv",
            // Trackers
            "crashlytics.com",
            "firebase.google.com",
            // Proxyware (this TV's malware)
            "proxypeer.com",
            "n2.systems"
        )

        // User-added domains (persisted); merged with BLOCKED_DOMAINS at match time.
        @Volatile
        var customBlocked: Set<String> = emptySet()

        data class BlockedEntry(val domain: String, val rule: String, val tsMs: Long = System.currentTimeMillis())

        val blockedQueries = mutableListOf<BlockedEntry>()
        var isRunning = AtomicBoolean(false)
        val totalBlocked = java.util.concurrent.atomic.AtomicInteger(0)

        fun isDomainBlocked(domain: String): Boolean = isDomainBlockedWithRule(domain) != null

        /** Returns (true, ruleCategory) if blocked, null if allowed. */
        fun isDomainBlockedWithRule(domain: String): Pair<Boolean, String>? {
            val d = domain.lowercase().trimEnd('.')
            val hit = { blocked: String -> d == blocked || d.endsWith(".$blocked") }
            return when {
                customBlocked.any(hit)    -> true to "custom"
                BLOCKED_DOMAINS.any(hit)  -> true to "built-in"
                else -> null
            }
        }

        /** Total number of block rules currently active. */
        fun ruleCount(): Int = BLOCKED_DOMAINS.size + customBlocked.size

        const val PREF_CUSTOM = "vpn_custom_domains"

        /** Load user custom domains from prefs into [customBlocked]. */
        fun loadCustom(ctx: android.content.Context) {
            val raw = ctx.getSharedPreferences("tvsettings", MODE_PRIVATE)
                .getString(PREF_CUSTOM, "") ?: ""
            customBlocked = raw.split(',')
                .map { it.trim().lowercase().trimEnd('.') }
                .filter { it.isNotEmpty() }
                .toSet()
        }

        /** Add a custom domain and persist it. */
        fun addCustom(ctx: android.content.Context, domain: String) {
            val d = domain.trim().lowercase().trimEnd('.')
            if (d.isEmpty()) return
            val updated = customBlocked + d
            customBlocked = updated
            ctx.getSharedPreferences("tvsettings", MODE_PRIVATE).edit()
                .putString(PREF_CUSTOM, updated.joinToString(",")).apply()
        }

        /** Remove a custom domain and persist. */
        fun removeCustom(ctx: android.content.Context, domain: String) {
            val d = domain.trim().lowercase().trimEnd('.')
            val updated = customBlocked - d
            customBlocked = updated
            ctx.getSharedPreferences("tvsettings", MODE_PRIVATE).edit()
                .putString(PREF_CUSTOM, updated.joinToString(",")).apply()
        }
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var running = false
    private var dnsThread: Thread? = null
    private var dnsQueryExecutor: java.util.concurrent.ExecutorService = newBoundedExecutor()

    private fun newBoundedExecutor(): java.util.concurrent.ExecutorService =
        java.util.concurrent.ThreadPoolExecutor(
            4, 8, 60L, java.util.concurrent.TimeUnit.SECONDS,
            java.util.concurrent.LinkedBlockingQueue(256),
            java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy()
        )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences("tvsettings", MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, false).apply()
            stopVpn()
            return START_NOT_STICKY
        }
        upstreamDns = getSharedPreferences("tvsettings", MODE_PRIVATE)
            .getString(PREF_DNS, "94.140.14.14") ?: "94.140.14.14"
        loadCustom(this)
        startVpn()
        return START_STICKY
    }

    private fun goForeground() {
        val b = if (android.os.Build.VERSION.SDK_INT >= 26) {
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
                android.app.NotificationChannel(TAG, "Privacy Guard", android.app.NotificationManager.IMPORTANCE_LOW))
            android.app.Notification.Builder(this, TAG)
        } else @Suppress("DEPRECATION") android.app.Notification.Builder(this)
        startForeground(1, b.setContentTitle("Privacy Guard active").setSmallIcon(android.R.drawable.ic_lock_lock).build())
    }

    private fun startVpn() {
        if (running) {
            Log.i(TAG, "startVpn: already running, ignoring duplicate start")
            return
        }
        try {
            val builder = Builder()
            builder.setSession("TV Ad Blocker")
            // VPN interface address
            builder.addAddress("10.0.0.1", 32)
            // Route ONLY the virtual DNS server IP — not the entire 10.0.0.0/8 subnet.
            // A /8 route captured all private-LAN traffic (NAS, routers, Chromecast on 10.x)
            // and silently dropped it since only UDP port 53 is handled.
            // A /32 route captures only the synthetic DNS server address set above.
            builder.addRoute("10.0.0.2", 32)
            // Virtual DNS server - all apps send DNS queries here
            builder.addDnsServer("10.0.0.2")
            // Exclude our own app so upstream DNS queries bypass tun0 (no loop)
            builder.addDisallowedApplication(packageName)
            // Set MTU
            builder.setMtu(1500)
            builder.setBlocking(true)

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                Log.e(TAG, "VPN establish() returned null - permission denied?")
                stopSelf()
                return
            }

            if (dnsQueryExecutor.isShutdown) dnsQueryExecutor = newBoundedExecutor()
            running = true
            isRunning.set(true)
            Log.i(TAG, "VPN started, DNS interceptor on 10.0.0.2:53")

            // Start DNS proxy thread
            dnsThread = Thread({ runDnsProxy() }, "dns-proxy")
            dnsThread!!.isDaemon = true
            dnsThread!!.start()

            getSharedPreferences("tvsettings", MODE_PRIVATE).edit()
                .putBoolean(PREF_ENABLED, true).apply()

        } catch (e: Exception) {
            Log.e(TAG, "startVpn failed: ${e.message}", e)
        }
    }

    /**
     * Reads DNS UDP packets from the TUN, filters blocked domains (returns NXDOMAIN),
     * and forwards allowed queries to the real upstream DNS on a per-query thread so
     * the read loop is never blocked waiting for a network response.
     *
     * Packet format: IPv4 UDP DNS. TUN gives us raw IP packets.
     */
    private fun runDnsProxy() {
        val fd = vpnInterface?.fileDescriptor ?: return
        val inStream = FileInputStream(fd)
        val outStream = FileOutputStream(fd)
        val pkt = ByteArray(32767)

        while (running && vpnInterface?.fileDescriptor === fd) {
            try {
                val len = inStream.read(pkt)
                if (len <= 0) { Thread.sleep(10); continue }

                // IPv4 minimum: 20-byte header + 8-byte UDP header + 12-byte DNS header
                if (len < 40) continue
                val ipVer = (pkt[0].toInt() and 0xF0) shr 4
                if (ipVer != 4) continue
                val protocol = pkt[9].toInt() and 0xFF
                if (protocol != 17) continue // not UDP

                val ipHeaderLen = (pkt[0].toInt() and 0x0F) * 4
                if (ipHeaderLen < 20 || len < ipHeaderLen + 8) continue

                // Validate total IP length from header
                val ipTotalLen = ((pkt[2].toInt() and 0xFF) shl 8) or (pkt[3].toInt() and 0xFF)
                if (ipTotalLen > len) continue

                // UDP header
                val dstPort = ((pkt[ipHeaderLen + 2].toInt() and 0xFF) shl 8) or
                              (pkt[ipHeaderLen + 3].toInt() and 0xFF)
                if (dstPort != 53) continue // not DNS

                // Validate UDP length from its header field (includes 8-byte header)
                val udpTotalLen = ((pkt[ipHeaderLen + 4].toInt() and 0xFF) shl 8) or
                                  (pkt[ipHeaderLen + 5].toInt() and 0xFF)
                if (udpTotalLen < 20) continue // 8-byte UDP header + 12-byte DNS min
                val udpPayloadOffset = ipHeaderLen + 8
                val udpPayloadLen = udpTotalLen - 8
                if (udpPayloadOffset + udpPayloadLen > len) continue
                if (udpPayloadLen < 12) continue

                val dnsPayload = pkt.copyOfRange(udpPayloadOffset, udpPayloadOffset + udpPayloadLen)
                val srcPort = extractSrcPort(pkt, ipHeaderLen) // capture before pkt is reused

                val domain = parseDnsQueryDomain(dnsPayload)
                Log.d(TAG, "DNS query: $domain")

                val blockResult = if (domain != null) isDomainBlockedWithRule(domain) else null
                if (blockResult != null) {
                    val (_, rule) = blockResult
                    Log.i(TAG, "BLOCKED [$rule]: $domain")
                    totalBlocked.incrementAndGet()
                    synchronized(blockedQueries) {
                        blockedQueries.add(0, BlockedEntry(domain!!, rule))
                        if (blockedQueries.size > 50) blockedQueries.removeAt(50)
                    }
                    val nxResp = buildNxDomainResponse(dnsPayload)
                    val respPacket = buildIpUdpPacket(
                        srcIp = byteArrayOf(10, 0, 0, 2),
                        dstIp = byteArrayOf(10, 0, 0, 1),
                        srcPort = 53,
                        dstPort = srcPort,
                        payload = nxResp
                    )
                    synchronized(outStream) { outStream.write(respPacket) }
                } else {
                    // Forward to real upstream DNS on a background thread to avoid blocking the read loop.
                    val querySnapshot = dnsPayload
                    val capturedDns = upstreamDns
                    dnsQueryExecutor.submit {
                        try {
                            val response = queryUpstreamDns(querySnapshot, capturedDns)
                            if (response != null) {
                                val respPacket = buildIpUdpPacket(
                                    srcIp = byteArrayOf(10, 0, 0, 2),
                                    dstIp = byteArrayOf(10, 0, 0, 1),
                                    srcPort = 53,
                                    dstPort = srcPort,
                                    payload = response
                                )
                                synchronized(outStream) { outStream.write(respPacket) }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Upstream DNS error for $domain: ${e.message}")
                        }
                    }
                }
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                if (running) Log.w(TAG, "DNS proxy error: ${e.message}")
            }
        }
        Log.i(TAG, "DNS proxy thread exited")
    }

    private fun extractSrcPort(pkt: ByteArray, ipHeaderLen: Int): Int {
        return ((pkt[ipHeaderLen].toInt() and 0xFF) shl 8) or
               (pkt[ipHeaderLen + 1].toInt() and 0xFF)
    }

    private fun queryUpstreamDns(query: ByteArray, dnsServer: String): ByteArray? {
        val socket = DatagramSocket()
        socket.soTimeout = 3000
        try {
            val addr = InetAddress.getByName(dnsServer)
            val sendPkt = DatagramPacket(query, query.size, addr, 53)
            socket.send(sendPkt)
            val recvBuf = ByteArray(4096)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(recvPkt)
            return recvBuf.copyOf(recvPkt.length)
        } finally {
            socket.close()
        }
    }

    /**
     * Parse the first question domain from a DNS message.
     * DNS message layout: 12-byte header, then question section.
     * Each label: 1 byte length + label bytes. 0x00 = end.
     */
    private fun parseDnsQueryDomain(dns: ByteArray): String? {
        if (dns.size < 12) return null
        val sb = StringBuilder()
        var i = 12 // skip header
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

    /**
     * Build a DNS NXDOMAIN response for the given query.
     * Copies the query ID, sets QR=1 RCODE=3 (NXDOMAIN), AA=1.
     */
    private fun buildNxDomainResponse(query: ByteArray): ByteArray {
        if (query.size < 12) return query
        val resp = query.copyOf()
        // Byte 2-3: Flags. Set QR=1 (response), AA=1, RCODE=3 (NXDOMAIN)
        resp[2] = 0x85.toByte() // QR=1, Opcode=0, AA=1, TC=0, RD=1
        resp[3] = 0x83.toByte() // RA=1, Z=0, RCODE=3
        // Zero out answer/authority/additional counts
        resp[6] = 0; resp[7] = 0 // ANCOUNT = 0
        resp[8] = 0; resp[9] = 0 // NSCOUNT = 0
        resp[10] = 0; resp[11] = 0 // ARCOUNT = 0
        return resp
    }

    /**
     * Wrap a UDP payload in a minimal IPv4+UDP packet for writing to TUN.
     */
    private fun buildIpUdpPacket(
        srcIp: ByteArray, dstIp: ByteArray,
        srcPort: Int, dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val ipLen = 20 + udpLen
        val pkt = ByteArray(ipLen)

        // IPv4 header
        pkt[0] = 0x45.toByte()  // Version=4, IHL=5
        pkt[1] = 0              // DSCP/ECN
        pkt[2] = (ipLen shr 8).toByte()
        pkt[3] = (ipLen and 0xFF).toByte()
        pkt[4] = 0; pkt[5] = 1  // ID
        pkt[6] = 0; pkt[7] = 0  // Flags/Fragment
        pkt[8] = 64             // TTL
        pkt[9] = 17             // Protocol UDP
        pkt[10] = 0; pkt[11] = 0 // Checksum (fill later)
        System.arraycopy(srcIp, 0, pkt, 12, 4)
        System.arraycopy(dstIp, 0, pkt, 16, 4)
        pkt[12] = srcIp[0]; pkt[13] = srcIp[1]; pkt[14] = srcIp[2]; pkt[15] = srcIp[3]
        pkt[16] = dstIp[0]; pkt[17] = dstIp[1]; pkt[18] = dstIp[2]; pkt[19] = dstIp[3]

        // IPv4 checksum
        val ipCsum = ipChecksum(pkt, 0, 20)
        pkt[10] = (ipCsum shr 8).toByte()
        pkt[11] = (ipCsum and 0xFF).toByte()

        // UDP header
        pkt[20] = (srcPort shr 8).toByte()
        pkt[21] = (srcPort and 0xFF).toByte()
        pkt[22] = (dstPort shr 8).toByte()
        pkt[23] = (dstPort and 0xFF).toByte()
        pkt[24] = (udpLen shr 8).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        pkt[26] = 0; pkt[27] = 0 // UDP checksum (optional for IPv4)

        // Payload
        System.arraycopy(payload, 0, pkt, 28, payload.size)
        return pkt
    }

    private fun ipChecksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0
        var i = offset
        while (i < offset + len - 1) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if ((len and 1) != 0) sum += (buf[offset + len - 1].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    private fun stopVpn() {
        running = false
        isRunning.set(false)
        dnsThread?.interrupt()
        dnsThread = null
        dnsQueryExecutor.shutdownNow()
        @Suppress("DEPRECATION") stopForeground(true)
        try { vpnInterface?.close() } catch (e: Exception) { }
        vpnInterface = null
        stopSelf()
        Log.i(TAG, "VPN stopped")
    }

    override fun onRevoke() {
        stopVpn()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
