package live.discoveryloop.mafianight.host

/** Picks the address other phones can reach: the Wi-Fi or hotspot address, never mobile data (CGNAT) or VPN. */
object Lan {
    private val CELL = listOf("rmnet", "ccmni", "v4-", "clat", "ppp", "tun", "tap", "dummy", "ipsec", "wg", "tailscale", "lo")
    private val WIFI = listOf("wlan", "ap", "swlan", "softap", "wifi", "eth", "rndis", "usb", "bt-pan")

    fun octets(a: String): List<Int>? = a.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size == 4 && it.all { o -> o in 0..255 } }

    /** 192.168.x.x, 172.16-31.x.x or 10.x.x.x. Not 100.64.0.0/10 (carrier-grade NAT used by mobile data). */
    fun isPrivateLan(a: String): Boolean {
        val o = octets(a) ?: return false
        return o[0] == 192 && o[1] == 168 || o[0] == 172 && o[1] in 16..31 || o[0] == 10
    }

    /** [candidates] are (interface name, IPv4 address). Returns the best address or null when there is no Wi-Fi/hotspot/LAN. */
    fun pick(candidates: List<Pair<String, String>>): String? {
        val ok = candidates.filter { (n, a) -> isPrivateLan(a) && CELL.none { n.lowercase().startsWith(it) } }
        return ok.sortedBy { (n, a) ->
            val wifi = WIFI.any { n.lowercase().startsWith(it) }
            (if (wifi) 0 else 10) + (if (a.startsWith("192.168.")) 0 else if (a.startsWith("172.")) 1 else 2)
        }.firstOrNull()?.second
    }
}
