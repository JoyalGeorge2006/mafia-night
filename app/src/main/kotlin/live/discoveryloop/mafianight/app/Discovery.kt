package live.discoveryloop.mafianight.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build

/** Finds rooms on the local network (WiFi or hotspot) with Android's built-in service discovery. No internet needed. */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null
    private val found = LinkedHashMap<String, RoomFound>()

    fun register(roomCode: String, port: Int) {
        unregister()
        val info = NsdServiceInfo().apply {
            serviceName = "MafiaNight-$roomCode"
            serviceType = "_mafianight._tcp."
            setPort(port)
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(s: NsdServiceInfo?, e: Int) {}
            override fun onUnregistrationFailed(s: NsdServiceInfo?, e: Int) {}
            override fun onServiceRegistered(s: NsdServiceInfo?) {}
            override fun onServiceUnregistered(s: NsdServiceInfo?) {}
        }
        regListener = l
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) {}
    }

    fun unregister() {
        regListener?.let { try { nsd.unregisterService(it) } catch (_: Exception) {} }
        regListener = null
    }

    fun startDiscovery(onChange: (List<RoomFound>) -> Unit) {
        stopDiscovery()
        found.clear()
        val l = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String?, e: Int) {}
            override fun onStopDiscoveryFailed(t: String?, e: Int) {}
            override fun onDiscoveryStarted(t: String?) {}
            override fun onDiscoveryStopped(t: String?) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                if (!s.serviceName.startsWith("MafiaNight-")) return
                resolve(s, onChange)
            }
            override fun onServiceLost(s: NsdServiceInfo) {
                synchronized(found) { found.remove(s.serviceName); onChange(found.values.toList()) }
            }
        }
        discListener = l
        try { nsd.discoverServices("_mafianight._tcp.", NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    private fun resolve(s: NsdServiceInfo, onChange: (List<RoomFound>) -> Unit) {
        try {
            nsd.resolveService(s, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo?, e: Int) {}
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val host = i.host?.hostAddress ?: return
                    synchronized(found) {
                        found[i.serviceName] = RoomFound(i.serviceName.removePrefix("MafiaNight-"), host, i.port)
                        onChange(found.values.toList())
                    }
                }
            })
        } catch (_: Exception) {}
    }

    fun stopDiscovery() {
        discListener?.let { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {} }
        discListener = null
    }
}
