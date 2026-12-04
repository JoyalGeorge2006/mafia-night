package live.discoveryloop.mafianight.host

import live.discoveryloop.mafianight.engine.GameEngine
import live.discoveryloop.mafianight.engine.MafiaKillRule
import live.discoveryloop.mafianight.engine.Settings
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** TCP line server that runs on the host phone. One line per message, see [Message]. */
class GameServer(
    val roomCode: String,
    port: Int = DEFAULT_PORT,
    settings: Settings = Settings(),
    private val scheduler: Scheduler = RealScheduler()
) {
    companion object {
        const val DEFAULT_PORT = 47321
        fun newRoomCode(random: Random = Random.Default): String {
            val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ" // no I, O
            return (1..4).map { letters[random.nextInt(letters.length)] }.joinToString("")
        }

        fun parseSettings(s: String, base: Settings): Settings {
            val m = s.split(';').mapNotNull { it.split('=').takeIf { p -> p.size == 2 } }.associate { it[0] to it[1] }
            fun i(k: String, d: Int, lo: Int, hi: Int) = (m[k]?.toIntOrNull() ?: d).coerceIn(lo, hi)
            return base.copy(
                doctor = m["doctor"]?.toBooleanStrictOrNull() ?: base.doctor,
                detective = m["detective"]?.toBooleanStrictOrNull() ?: base.detective,
                detectiveChecksNight1 = m["night1"]?.toBooleanStrictOrNull() ?: base.detectiveChecksNight1,
                mafiaKillRule = if (m["unanimous"]?.toBooleanStrictOrNull() == true) MafiaKillRule.UNANIMOUS else MafiaKillRule.MAJORITY,
                revealRoleOnDeath = m["reveal"]?.toBooleanStrictOrNull() ?: base.revealRoleOnDeath,
                nightSeconds = i("night", base.nightSeconds, 10, 90),
                discussionSeconds = i("talk", base.discussionSeconds, 30, 900),
                voteSeconds = i("vote", base.voteSeconds, 10, 120),
                minPlayers = i("min", base.minPlayers, GameEngine.ABS_MIN_PLAYERS, GameEngine.MAX_PLAYERS),
                mafiaCountOverride = (m["mafia"]?.toIntOrNull() ?: (base.mafiaCountOverride ?: 0)).let { if (it <= 0) null else it.coerceIn(1, 7) }
            )
        }
    }

    private class Conn(val socket: Socket) {
        val out = PrintWriter(socket.getOutputStream().bufferedWriter(Charsets.UTF_8), true)
        @Volatile var playerId: String? = null
    }

    private val conns = ConcurrentHashMap<String, Conn>() // player id to connection
    private val server = ServerSocket()
    @Volatile private var running = false
    val port: Int

    val controller = HostController(scheduler, Random.Default, roomCode, settings) { id, msg ->
        conns[id]?.let { c -> synchronized(c) { c.out.println(msg.encode()) } }
    }

    init {
        server.reuseAddress = true
        server.bind(InetSocketAddress(port))
        this.port = server.localPort
    }

    fun start() {
        running = true
        Thread({
            while (running) {
                val s = try { server.accept() } catch (_: Exception) { break }
                Thread({ handle(Conn(s)) }, "mafia-conn").also { it.isDaemon = true }.start()
            }
        }, "mafia-accept").also { it.isDaemon = true }.start()
    }

    fun stop() {
        running = false
        try { server.close() } catch (_: Exception) {}
        conns.values.forEach { try { it.socket.close() } catch (_: Exception) {} }
        (scheduler as? RealScheduler)?.shutdown()
    }

    private fun handle(c: Conn) {
        try {
            c.socket.tcpNoDelay = true
            c.socket.soTimeout = 15_000 // clients ping every 3s, silence for 15s means gone
            val reader = BufferedReader(InputStreamReader(c.socket.getInputStream(), Charsets.UTF_8))
            while (running) {
                val line = reader.readLine() ?: break
                if (line.length > 2000) continue
                val m = Message.decode(line) ?: continue
                dispatch(c, m)
            }
        } catch (_: Exception) {
        } finally {
            val id = c.playerId
            if (id != null && conns[id] === c) { conns.remove(id); controller.disconnect(id) }
            try { c.socket.close() } catch (_: Exception) {}
        }
    }

    private fun dispatch(c: Conn, m: Message) {
        val id = c.playerId
        if (m.type == C2H.JOIN) {
            if (id != null) return
            val (pid, err) = controller.join(m["name"] ?: "Player", m["id"])
            if (pid == null) {
                synchronized(c) { c.out.println(Message.of(H2C.ERROR, "reason" to err).encode()) }
                return
            }
            conns.put(pid, c)?.let { old -> if (old !== c) try { old.socket.close() } catch (_: Exception) {} }
            c.playerId = pid
            synchronized(c) {
                c.out.println(Message.of(H2C.WELCOME, "id" to pid, "room" to roomCode, "host" to (if (controller.isHost(pid)) "1" else "0")).encode())
            }
            controller.refresh()
            return
        }
        id ?: return
        when (m.type) {
            C2H.PING -> synchronized(c) { c.out.println(Message(H2C.PONG).encode()) }
            C2H.READY -> controller.ready(id)
            C2H.PICK -> m["target"]?.let { controller.pick(id, it) }
            C2H.VOTE -> controller.vote(id, m["target"]?.takeIf { it.isNotEmpty() })
            C2H.CHAT -> controller.chat(id, m["text"] ?: "")
            C2H.SKIP -> controller.skip(id)
            C2H.START -> controller.start(id)?.let { err ->
                synchronized(c) { c.out.println(Message.of(H2C.ERROR, "reason" to err).encode()) }
            }
            C2H.BOTS -> m["n"]?.toIntOrNull()?.let { controller.setBots(id, it) }
            C2H.KICK -> m["id"]?.let { controller.kick(id, it) }
            C2H.SETTINGS -> m["s"]?.let { controller.setSettings(id, parseSettings(it, controller.settings)) }
            C2H.LEAVE -> { controller.leave(id); conns.remove(id); try { c.socket.close() } catch (_: Exception) {} }
        }
    }
}

/** Client side of the line protocol. Callbacks run on the reader thread. */
class GameClient(
    private val onMessage: (Message) -> Unit,
    private val onClosed: () -> Unit
) {
    private var socket: Socket? = null
    private var out: PrintWriter? = null
    @Volatile private var open = false
    @Volatile var playerId: String? = null
        private set

    fun connect(host: String, port: Int, name: String, rejoinId: String? = null, timeoutMs: Int = 4000) {
        val s = Socket()
        s.connect(InetSocketAddress(host, port), timeoutMs)
        s.tcpNoDelay = true
        socket = s
        out = PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true)
        open = true
        // Writes go through one background thread: Android throws NetworkOnMainThreadException (which used to be
        // swallowed) when a button press tried to write to the socket on the UI thread.
        Thread({
            while (open) {
                val line = try { queue.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { break } ?: continue
                try { out?.println(line) } catch (_: Exception) {}
            }
        }, "mafia-writer").also { it.isDaemon = true }.start()
        val fields = mutableMapOf("name" to name)
        if (rejoinId != null) fields["id"] = rejoinId
        send(Message(C2H.JOIN, fields))
        Thread({
            try {
                val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                while (open) {
                    val line = r.readLine() ?: break
                    val m = Message.decode(line) ?: continue
                    if (m.type == H2C.WELCOME) playerId = m["id"]
                    onMessage(m)
                }
            } catch (_: Exception) {
            } finally {
                val was = open
                open = false
                if (was) onClosed()
            }
        }, "mafia-client").also { it.isDaemon = true }.start()
        Thread({
            while (open) {
                try { Thread.sleep(3000) } catch (_: InterruptedException) { break }
                if (open) send(Message(C2H.PING))
            }
        }, "mafia-ping").also { it.isDaemon = true }.start()
    }

    private val queue = java.util.concurrent.LinkedBlockingQueue<String>()
    /** Safe to call from the UI thread: only queues the line. */
    fun send(m: Message) { if (open) queue.offer(m.encode()) }
    fun isOpen() = open
    fun close() {
        val pending = ArrayList<String>().also { queue.drainTo(it) } // e.g. the final "leave"
        open = false
        val s = socket; val o = out
        Thread({
            try { pending.forEach { o?.println(it) } } catch (_: Exception) {}
            try { s?.close() } catch (_: Exception) {}
        }, "mafia-close").also { it.isDaemon = true }.start()
    }
}
