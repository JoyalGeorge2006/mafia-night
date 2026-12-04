package live.discoveryloop.mafianight.host

import live.discoveryloop.mafianight.engine.*
import kotlin.random.Random

/**
 * Runs one room on the host phone: owns the engine, drives the timers, and builds a private view for each player.
 * Pure Kotlin so it is unit tested on a laptop. [send] delivers a message to one player.
 */
class HostController(
    private val scheduler: Scheduler,
    private val random: Random = Random.Default,
    val roomCode: String = "ROOM",
    var settings: Settings = Settings(),
    private val send: (playerId: String, Message) -> Unit
) {
    companion object {
        const val MORNING_MS = 8_000L
        const val VOTE_RESULT_MS = 8_000L
        const val REVEAL_MS = 30_000L
        const val DETECTIVE_RESULT_MS = 5_000L
    }

    private val lock = Any()
    private var engine: GameEngine? = null
    private val lobby = LinkedHashMap<String, String>() // id to name
    private val online = HashSet<String>()
    private var hostId: String? = null
    private var phase: Phase = Phase.LOBBY
    private var deadline: Long = 0
    private var timer: Cancellable? = null
    private val ready = HashSet<String>()
    private val mafiaChat = mutableListOf<Pair<String, String>>()
    private var morningText = ""
    private var paused = false
    private var nextId = 1
    private val bots = LinkedHashSet<String>() // fake test players, host only
    private val botNames = listOf("Anu", "Ravi", "Mia", "Sam", "Neha", "Kiran", "Leo", "Zoe", "Dev", "Ira", "Max", "Tia", "Jay", "Eli")

    // ---- membership -----------------------------------------------------

    /** Returns the player id, or null with a reason via Message ERROR. */
    fun join(name: String, rejoinId: String?): Pair<String?, String> = synchronized(lock) {
        val clean = Names.clean(name)
        if (rejoinId != null) {
            val known = lobby[rejoinId]
            if (known != null) {
                online += rejoinId
                pushAll()
                return rejoinId to ""
            }
        }
        if (phase != Phase.LOBBY) return null to "Game already started"
        if (lobby.size >= GameEngine.MAX_PLAYERS && bots.isNotEmpty()) { val b = bots.last(); bots -= b; lobby.remove(b); online -= b }
        if (lobby.size >= GameEngine.MAX_PLAYERS) return null to "Room is full"
        var finalName = clean
        var n = 2
        while (lobby.values.any { it.equals(finalName, true) }) { finalName = clean.take(Names.MAX - 2) + n++ }
        val id = "p" + (nextId++)
        lobby[id] = finalName
        if (hostId == null) hostId = id
        online += id
        pushAll()
        id to ""
    }

    fun isHost(id: String) = id == hostId

    /** Test mode: set how many fake players are in the lobby. Host only, lobby only. Fake players act on their own. */
    fun setBots(byId: String, n: Int) = synchronized(lock) {
        if (byId != hostId || phase != Phase.LOBBY) return@synchronized
        val want = n.coerceIn(0, GameEngine.MAX_PLAYERS - 1)
        while (bots.size > want) { val b = bots.last(); bots -= b; lobby.remove(b); online -= b }
        while (bots.size < want && lobby.size < GameEngine.MAX_PLAYERS) {
            val base = botNames.firstOrNull { nm -> lobby.values.none { it.equals(nm, true) } } ?: "Bot${nextId}"
            val id = "b" + (nextId++)
            lobby[id] = base; bots += id; online += id
        }
        pushAll()
    }

    fun disconnect(id: String) = synchronized(lock) {
        online -= id
        if (phase == Phase.LOBBY) { /* keep slot so a flaky phone can return */ }
        pushAll()
    }

    fun leave(id: String) = synchronized(lock) {
        online -= id
        val e = engine
        if (phase == Phase.LOBBY) {
            lobby.remove(id)
            if (id == hostId) { hostId = lobby.keys.firstOrNull() }
        } else if (e != null) {
            e.removePlayer(id)
            if (id == hostId) { endGameHostLeft(); return@synchronized }
            afterEngineChange()
        }
        pushAll()
    }

    fun kick(byId: String, targetId: String) = synchronized(lock) {
        if (byId != hostId || targetId == hostId) return@synchronized
        if (!lobby.containsKey(targetId)) return@synchronized
        if (targetId in bots) { bots -= targetId; lobby.remove(targetId); online -= targetId; pushAll(); return@synchronized }
        send(targetId, Message(H2C.KICKED))
        online -= targetId
        val e = engine
        if (phase == Phase.LOBBY) lobby.remove(targetId) else { e?.removePlayer(targetId); afterEngineChange() }
        pushAll()
    }

    private fun endGameHostLeft() {
        timer?.cancel()
        engine?.forceEnd()
        phase = Phase.ENDED
        morningText = "The host left. Game over."
        pushAll()
    }

    // ---- lifecycle ------------------------------------------------------

    fun start(byId: String): String? = synchronized(lock) {
        if (byId != hostId) return "Only the host can start"
        val e = GameEngine(lobby.map { it.key to it.value }, settings, random)
        e.canStart()?.let { return it }
        e.start()
        engine = e
        ready.clear(); ready += bots
        enter(Phase.ROLE_REVEAL, REVEAL_MS)
        null
    }

    fun skip(byId: String) = synchronized(lock) {
        if (byId != hostId) return@synchronized
        val e = engine ?: return@synchronized
        if (phase == Phase.DAY) timeout()  // only day, role reveal and result screens; night always runs full length
        else if (phase == Phase.ROLE_REVEAL || phase == Phase.MORNING || phase == Phase.VOTE_RESULT) timeout()
    }

    fun setSettings(byId: String, s: Settings) = synchronized(lock) {
        if (byId == hostId && phase == Phase.LOBBY) { settings = s; pushAll() }
    }

    fun ready(id: String) = synchronized(lock) {
        val e = engine ?: return@synchronized
        if (phase != Phase.ROLE_REVEAL) return@synchronized
        ready += id
        if (ready.containsAll(e.players.map { it.id })) timeout()
        else pushAll()
    }

    fun pick(id: String, target: String) = synchronized(lock) {
        val e = engine ?: return@synchronized
        if (phase != Phase.NIGHT) return@synchronized
        val me = e.player(id) ?: return@synchronized
        val r = when (me.role) {
            Role.MAFIA -> e.submitMafiaVote(id, target)
            Role.DOCTOR -> e.submitDoctor(id, target)
            Role.DETECTIVE -> e.submitDetective(id, target)
            Role.TOWN -> EngineResult.Ok // fake grid, nothing happens
        }
        if (r is EngineResult.Rejected) send(id, Message.of(H2C.ERROR, "reason" to r.reason))
        else if (me.role == Role.MAFIA) pushMafia()
    }

    fun vote(id: String, target: String?) = synchronized(lock) {
        val e = engine ?: return@synchronized
        if (phase != Phase.VOTE) return@synchronized
        val r = e.castVote(id, target)
        if (r is EngineResult.Rejected) { send(id, Message.of(H2C.ERROR, "reason" to r.reason)); return@synchronized }
        if (e.votesCast() >= e.votesExpected()) timeout() else pushAll()
    }

    fun chat(id: String, text: String) = synchronized(lock) {
        val e = engine ?: return@synchronized
        val me = e.player(id) ?: return@synchronized
        if (phase != Phase.NIGHT || me.role != Role.MAFIA || !me.alive) return@synchronized
        val t = text.take(120)
        mafiaChat += me.name to t
        e.players.filter { it.role == Role.MAFIA }.forEach {
            send(it.id, Message.of(H2C.CHAT, "from" to me.name, "text" to t))
        }
    }

    // ---- phase machine --------------------------------------------------

    private fun enter(p: Phase, ms: Long) {
        timer?.cancel()
        phase = p
        deadline = scheduler.now() + ms
        timer = scheduler.schedule(ms) { synchronized(lock) { timeout() } }
        if (p == Phase.NIGHT) mafiaChat.clear()
        pushAll()
        if (bots.isNotEmpty()) botsAct(p)
    }

    /** Fake test players: pick night targets and vote at random so one phone can play a whole game. */
    private fun botsAct(p: Phase) {
        val e = engine ?: return
        val shuffled = { e.alive.map { it.id }.shuffled(random) }
        if (p == Phase.NIGHT) {
            e.players.filter { it.id in bots && it.alive }.forEach { b ->
                for (t in shuffled()) {
                    val r = when (b.role) {
                        Role.MAFIA -> e.submitMafiaVote(b.id, t)
                        Role.DOCTOR -> e.submitDoctor(b.id, t)
                        Role.DETECTIVE -> e.submitDetective(b.id, t)
                        Role.TOWN -> EngineResult.Ok
                    }
                    if (r is EngineResult.Ok) break
                }
            }
            pushAll()
        } else if (p == Phase.VOTE) {
            e.players.filter { it.id in bots && it.alive }.forEach { b ->
                for (t in shuffled().filter { it != b.id }) { if (e.castVote(b.id, t) is EngineResult.Ok) break }
            }
            if (e.votesCast() >= e.votesExpected()) timeout() else pushAll()
        }
    }

    private fun timeout() {
        val e = engine ?: return
        when (phase) {
            Phase.ROLE_REVEAL -> { e.beginFirstNight(); enter(Phase.NIGHT, settings.nightSeconds * 1000L) }
            Phase.NIGHT -> {
                val r = e.resolveNight()
                morningText = morningLine(r)
                enter(Phase.MORNING, MORNING_MS)
            }
            Phase.MORNING -> {
                if (e.winner != null) { phase = Phase.ENDED; timer?.cancel(); pushAll(); return }
                e.beginDay()
                enter(Phase.DAY, settings.discussionSeconds * 1000L)
            }
            Phase.DAY -> { e.beginVote(); enter(Phase.VOTE, settings.voteSeconds * 1000L) }
            Phase.VOTE -> {
                val r = e.resolveVote()
                if (e.phase == Phase.VOTE) { // tie, re-vote
                    morningText = "Tie between " + r.tiedIds.joinToString(" and ") { nameOf(it) } + ". Vote again."
                    enter(Phase.VOTE, settings.voteSeconds * 1000L)
                } else {
                    morningText = voteLine(r)
                    enter(Phase.VOTE_RESULT, VOTE_RESULT_MS)
                }
            }
            Phase.VOTE_RESULT -> {
                if (e.winner != null) { phase = Phase.ENDED; timer?.cancel(); pushAll(); return }
                e.beginNextNight(); enter(Phase.NIGHT, settings.nightSeconds * 1000L)
            }
            else -> {}
        }
    }

    private fun afterEngineChange() {
        val e = engine ?: return
        if (e.winner != null && phase != Phase.ENDED) { timer?.cancel(); phase = Phase.ENDED }
    }

    private fun nameOf(id: String) = lobby[id] ?: "?"

    private fun morningLine(r: NightResult): String = when {
        r.night == 1 -> "Everyone is safe tonight. The game begins."
        r.killedId != null -> {
            val p = engine!!.player(r.killedId)!!
            if (settings.revealRoleOnDeath) "${p.name} was killed in the night. They were ${p.role.label}."
            else "${p.name} was killed in the night."
        }
        else -> "Nobody died tonight."
    }

    private fun voteLine(r: VoteResult): String {
        val id = r.eliminatedId ?: return "Nobody was voted out."
        val p = engine!!.player(id)!!
        return if (settings.revealRoleOnDeath) "${p.name} was voted out. They were ${p.role.label}."
        else "${p.name} was voted out."
    }

    // ---- views ---------------------------------------------------------

    private fun narration(): String = when (phase) {
        Phase.LOBBY -> "Waiting for players"
        Phase.ROLE_REVEAL -> "Look at your role. Keep it secret."
        Phase.NIGHT -> if (engine!!.night == 1) "Night falls. Close your eyes." else "Night falls. Close your eyes. Mafia, choose your target."
        Phase.MORNING, Phase.VOTE_RESULT -> morningText
        Phase.DAY -> "Day ${engine!!.day}. Discuss, then vote."
        Phase.VOTE -> if (engine!!.isRevote()) morningText else "Vote for who to remove."
        Phase.ENDED -> morningText.ifEmpty { if (engine?.winner == Winner.TOWN) "The town wins." else "The mafia win." }
    }

    private fun playersField(forId: String): String {
        val e = engine
        val list = if (e == null) lobby.map { Triple(it.key, it.value, true) }
        else e.players.map { Triple(it.id, it.name, it.alive) }
        return list.joinToString("|") { (id, name, alive) ->
            listOf(id, name, if (alive) "1" else "0", if (id in online) "1" else "0").joinToString("~")
        }
    }

    fun viewFor(id: String): Message = synchronized(lock) {
        val e = engine
        val f = LinkedHashMap<String, String>()
        f["phase"] = phase.name
        f["room"] = roomCode
        f["you"] = id
        f["host"] = if (id == hostId) "1" else "0"
        f["players"] = playersField(id)
        f["narration"] = narration()
        f["secondsLeft"] = if (phase == Phase.LOBBY || phase == Phase.ENDED) "0" else ((deadline - scheduler.now()).coerceAtLeast(0) / 1000).toString()
        f["deadline"] = deadline.toString()
        f["minPlayers"] = GameEngine(lobby.toList(), settings).needed().toString()
        if (phase == Phase.LOBBY) f["bots"] = bots.size.toString()
        if (phase == Phase.LOBBY) {
            f["mafiaCount"] = GameEngine(lobby.toList(), settings).mafiaCount().toString()
            f["settings"] = settingsString(settings)
        }
        if (e != null) {
            val me = e.player(id)
            if (me != null) {
                f["role"] = me.role.name
                f["alive"] = if (me.alive) "1" else "0"
                if (me.role == Role.MAFIA) f["mates"] = e.players.filter { it.role == Role.MAFIA && it.id != id }.joinToString(",") { it.id }
                f["night"] = e.night.toString()
                // night action prompt. Same screen length for everyone; powerless roles get a fake grid.
                if (phase == Phase.NIGHT) {
                    f["action"] = when {
                        !me.alive -> "NONE"
                        me.role == Role.MAFIA && e.night > 1 -> "KILL"
                        me.role == Role.DOCTOR && e.night > 1 -> "PROTECT"
                        me.role == Role.DETECTIVE && (e.night > 1 || settings.detectiveChecksNight1) -> "CHECK"
                        e.night > 1 -> "FAKE"
                        else -> "NONE"
                    }
                    if (me.role == Role.MAFIA) f["picks"] = e.mafiaPicks().entries.joinToString(",") { it.key + ":" + it.value }
                    if (me.role == Role.DOCTOR && e.lastDoctorSaveId != null) f["noProtect"] = e.lastDoctorSaveId!!
                }
                if (phase == Phase.MORNING && me.role == Role.DETECTIVE) {
                    e.lastNight?.let { n ->
                        if (n.detectiveTargetId != null && me.alive)
                            f["detective"] = nameOf(n.detectiveTargetId) + ":" + (if (n.detectiveSawMafia == true) "MAFIA" else "NOT_MAFIA")
                    }
                }
                if (phase == Phase.VOTE) {
                    f["votesCast"] = e.votesCast().toString(); f["votesExpected"] = e.votesExpected().toString()
                    if (e.isRevote()) f["candidates"] = e.revoteCandidates().joinToString(",")
                }
                if (phase == Phase.ROLE_REVEAL) f["ready"] = if (id in ready) "1" else "0"
                if (phase == Phase.VOTE_RESULT) e.lastVote?.let { v ->
                    f["tally"] = v.tally.entries.joinToString(",") { it.key + ":" + it.value }
                }
            }
            val showAll = phase == Phase.ENDED
            if (showAll) {
                f["roles"] = e.players.joinToString(",") { it.id + ":" + it.role.name }
                f["winner"] = e.winner?.name ?: ""
                f["log"] = e.log.joinToString("|")
            }
        }
        Message(H2C.STATE, f)
    }

    fun settingsString(s: Settings) =
        "doctor=${s.doctor};detective=${s.detective};night1=${s.detectiveChecksNight1};unanimous=${s.mafiaKillRule == MafiaKillRule.UNANIMOUS};" +
            "reveal=${s.revealRoleOnDeath};night=${s.nightSeconds};talk=${s.discussionSeconds};vote=${s.voteSeconds};" +
            "min=${s.minPlayers};mafia=${s.mafiaCountOverride ?: 0}"

    private fun pushAll() {
        val ids = lobby.keys.toList()
        ids.forEach { if (it in online && it !in bots) send(it, viewFor(it)) }
    }

    private fun pushMafia() {
        val e = engine ?: return
        e.players.filter { it.role == Role.MAFIA }.forEach { if (it.id in online && it.id !in bots) send(it.id, viewFor(it.id)) }
    }

    /** Push a fresh view to everyone online (used after a connection is registered). */
    fun refresh() = synchronized(lock) { pushAll() }

    fun phaseNow(): Phase = synchronized(lock) { phase }
    fun engineSnapshot(): GameEngine? = engine
    fun playerCount(): Int = synchronized(lock) { lobby.size }
    fun playerIds(): List<String> = synchronized(lock) { lobby.keys.toList() }
}
