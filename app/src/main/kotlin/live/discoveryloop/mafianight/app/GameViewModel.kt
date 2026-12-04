package live.discoveryloop.mafianight.app

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import live.discoveryloop.mafianight.host.*
import java.net.Inet4Address
import java.net.NetworkInterface

enum class Screen { HOME, CREATE, JOIN, GAME }

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("mn", Context.MODE_PRIVATE)
    private val discovery = Discovery(app)
    val narrator = Narrator(app)

    private val _screen = MutableStateFlow(Screen.HOME)
    val screen: StateFlow<Screen> = _screen.asStateFlow()
    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()
    private val _rooms = MutableStateFlow<List<RoomFound>>(emptyList())
    val rooms: StateFlow<List<RoomFound>> = _rooms.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _chat = MutableStateFlow<List<String>>(emptyList())
    val chat: StateFlow<List<String>> = _chat.asStateFlow()
    private val _hostInfo = MutableStateFlow("")
    val hostInfo: StateFlow<String> = _hostInfo.asStateFlow()
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    var name: String
        get() = prefs.getString("name", "") ?: ""
        set(v) { prefs.edit().putString("name", v).apply() }

    private var server: GameServer? = null
    private var client: GameClient? = null
    private var lastNarration = ""
    private var lastPhase = ""
    private var amHost = false

    fun go(s: Screen) {
        _error.value = null
        _screen.value = s
        if (s == Screen.JOIN) discovery.startDiscovery { _rooms.value = it } else discovery.stopDiscovery()
    }

    /** Used only by the screenshot test: shows a fixed screen with fake state. No network. */
    fun showDemo(screen: Screen, ui: Ui, chat: List<String> = emptyList(), hostInfo: String = "", netOk: Boolean = true) {
        _netOk.value = netOk; _ui.value = ui; _chat.value = chat; _hostInfo.value = hostInfo; _connected.value = true; _error.value = null; _screen.value = screen
    }

    fun clearError() { _error.value = null }

    // ---- host -----------------------------------------------------------

    fun createRoom(playerName: String) {
        name = playerName
        Thread {
            try {
                val code = GameServer.newRoomCode()
                val s = GameServer(code, GameServer.DEFAULT_PORT)
                s.start()
                server = s
                amHost = true
                val ctx = getApplication<Application>()
                ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java))
                val ip = localIp()
                _netOk.value = ip != null
                _hostInfo.value = if (ip != null) "$ip:${s.port}" else ""
                if (ip != null) discovery.register(code, s.port)
                connectTo("127.0.0.1", s.port, playerName, null)
            } catch (e: Exception) {
                _error.value = "Could not open a room: ${e.message ?: "unknown error"}. Is another room already open?"
            }
        }.start()
    }

    /** Wi-Fi / hotspot address that other phones can reach, or null (for example on mobile data only). */
    fun localIp(): String? = try {
        Lan.pick(NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { ni.name to (it.hostAddress ?: "") } })
    } catch (_: Exception) { null }

    private val _netOk = MutableStateFlow(true)
    /** False when the host phone has no Wi-Fi or hotspot address, so nobody can join. */
    val netOk: StateFlow<Boolean> = _netOk.asStateFlow()

    /** Re-reads the Wi-Fi/hotspot address, updates the shown address and QR, and re-announces the room if it changed. */
    fun refreshNetwork() {
        Thread {
            val ip = localIp()
            val srv = server ?: return@Thread
            val info = if (ip != null) "$ip:${srv.port}" else ""
            _netOk.value = ip != null
            if (info != _hostInfo.value) {
                _hostInfo.value = info
                if (ip != null) { discovery.unregister(); discovery.register(srv.roomCode, srv.port) }
            }
        }.start()
    }

    fun setBots(n: Int) = client?.send(Message.of(C2H.BOTS, "n" to n.toString()))

    // ---- join -----------------------------------------------------------

    fun join(playerName: String, host: String, port: Int) {
        name = playerName
        Thread {
            val rejoin = if (prefs.getString("lastHost", "") == host) prefs.getString("lastId", null) else null
            connectTo(host, port, playerName, rejoin)
        }.start()
    }

    private fun connectTo(host: String, port: Int, playerName: String, rejoinId: String?) {
        client?.close()
        val c = GameClient(
            onMessage = { m -> onMsg(m, host) },
            onClosed = { _connected.value = false; if (_screen.value == Screen.GAME && _ui.value.phase != "ENDED") _error.value = "Lost connection to the host. Reconnecting may help: tap Rejoin." }
        )
        client = c
        try {
            c.connect(host, port, playerName, rejoinId)
            _connected.value = true
            lastHost = host; lastPort = port
        } catch (e: Exception) {
            _error.value = "Could not reach the host at $host. Check you are on the same WiFi or hotspot."
            _connected.value = false
        }
    }

    private var lastHost = ""
    private var lastPort = 0

    fun rejoin() {
        if (lastHost.isEmpty()) return
        val id = _ui.value.you.ifEmpty { prefs.getString("lastId", null) ?: "" }.ifEmpty { null }
        Thread { _error.value = null; connectTo(lastHost, lastPort, name.ifEmpty { "Player" }, id) }.start()
    }

    private fun onMsg(m: Message, host: String) {
        when (m.type) {
            H2C.WELCOME -> {
                prefs.edit().putString("lastHost", host).putString("lastId", m["id"]).apply()
                _screen.value = Screen.GAME
            }
            H2C.STATE -> {
                val u = Ui.parse(m)
                _ui.value = u
                if (amHost && narrator.enabled && (u.narration != lastNarration || u.phase != lastPhase) &&
                    u.phase !in listOf("LOBBY", "ROLE_REVEAL")) narrator.speak(u.narration)
                if (u.phase == "ROLE_REVEAL" && lastPhase != "ROLE_REVEAL" && amHost) narrator.speak("Look at your role on your own phone. Keep it secret.")
                if (u.phase == "NIGHT" && lastPhase != "NIGHT") _chat.value = emptyList()
                lastNarration = u.narration; lastPhase = u.phase
            }
            H2C.CHAT -> _chat.value = (_chat.value + ((m["from"] ?: "?") + ": " + (m["text"] ?: ""))).takeLast(30)
            H2C.ERROR -> _error.value = m["reason"]
            H2C.KICKED -> { leaveLocal(); _error.value = "You were removed from the room." }
        }
    }

    // ---- actions --------------------------------------------------------

    fun start() = client?.send(Message(C2H.START))
    fun ready() = client?.send(Message(C2H.READY))
    fun pick(target: String) = client?.send(Message.of(C2H.PICK, "target" to target))
    fun vote(target: String?) = client?.send(Message.of(C2H.VOTE, "target" to (target ?: "")))
    fun skip() = client?.send(Message(C2H.SKIP))
    fun kick(id: String) = client?.send(Message.of(C2H.KICK, "id" to id))
    fun sendChat(text: String) = client?.send(Message.of(C2H.CHAT, "text" to text))
    fun sendSettings(s: String) = client?.send(Message.of(C2H.SETTINGS, "s" to s))

    fun leave() {
        client?.send(Message(C2H.LEAVE))
        leaveLocal()
    }

    private fun leaveLocal() {
        client?.close(); client = null
        server?.stop(); server = null
        discovery.unregister(); discovery.stopDiscovery()
        val ctx = getApplication<Application>()
        ctx.stopService(Intent(ctx, KeepAliveService::class.java))
        amHost = false
        _ui.value = Ui(); _connected.value = false; _chat.value = emptyList()
        _screen.value = Screen.HOME
    }

    override fun onCleared() {
        narrator.shutdown()
        leaveLocal()
        super.onCleared()
    }
}
