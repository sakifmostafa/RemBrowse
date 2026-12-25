package com.rembrowser.rembrowse.util

/**
 * Whether a host name belongs to the user's own network, where servers often have no certificate:
 * names that only a local network answers to, and the address ranges set aside for private use.
 * Judged by the text alone; nothing is looked up.
 */
object PrivateAddress {
    /** Endings no public site can have. A name with no dot at all (`router`) is local too. */
    private val LOCAL_ENDINGS = listOf(".localhost", ".local", ".lan", ".home", ".home.arpa", ".internal")

    private val IPV4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")

    /** [host] as an address has it, with or without the brackets of an IPv6 address. */
    fun isPrivate(host: String): Boolean {
        val name = host.trim().lowercase().removePrefix("[").removeSuffix("]").removeSuffix(".")
        if (name.isEmpty()) return false
        if (':' in name) return isPrivateIpv6(name)
        IPV4.matchEntire(name)?.let { match ->
            val parts = match.groupValues.drop(1).map { it.toInt() }
            return parts.all { it <= 255 } && isPrivateIpv4(parts[0], parts[1])
        }
        // Digits alone can be a public IPv4 address written as one number
        if (name.all { it.isDigit() } || name.startsWith("0x")) return false
        return '.' !in name || LOCAL_ENDINGS.any { name.endsWith(it) }
    }

    private fun isPrivateIpv4(first: Int, second: Int): Boolean =
        first == 10 || first == 127 ||
            (first == 192 && second == 168) ||
            (first == 172 && second in 16..31) ||
            (first == 169 && second == 254) ||
            // Shared space, which private networks such as Tailscale use
            (first == 100 && second in 64..127)

    /** Loopback, unique local (fc00::/7) and link-local (fe80::/10). */
    private fun isPrivateIpv6(address: String): Boolean {
        if (address == "::1") return true
        val first = address.substringBefore(':').toIntOrNull(16) ?: return false
        return first and 0xfe00 == 0xfc00 || first and 0xffc0 == 0xfe80
    }
}
