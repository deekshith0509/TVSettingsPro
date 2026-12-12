package com.deekshith.tvsettingspro.util

import java.net.IDN
import java.util.Locale

object DomainRules {
    /**
     * Normalize and validate a domain suffix rule.
     * Returns null if the input is not a valid registrable hostname
     * (rejects URLs, wildcards, IPs, single-label names, and malformed labels).
     */
    fun normalize(input: String): String? {
        val raw = input.trim().trimEnd('.')

        if (raw.isEmpty()) return null

        if (raw.any { it.isWhitespace() } || raw.any { it in "/\\:@?#*" }) return null

        val ascii = try {
            IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
        } catch (_: IllegalArgumentException) {
            return null
        }

        if (ascii.length !in 1..253) return null

        val labels = ascii.split('.')

        if (labels.size < 2) return null

        if (labels.any { label ->
                label.isEmpty() ||
                    label.length > 63 ||
                    label.startsWith('-') ||
                    label.endsWith('-') ||
                    label.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }
            }
        ) return null

        // IP literals are not domain-suffix rules.
        if (ascii.all { it.isDigit() || it == '.' }) return null

        return ascii
    }
}
