package live.discoveryloop.mafianight.engine

import kotlin.random.Random

/**
 * Pure rules engine for Mafia. No Android code. The host phone owns one instance.
 * Phases move only through the explicit calls below, so timers live outside the engine.
 */
class GameEngine(
    playersIn: List<Pair<String, String>>, // id to name
    val settings: Settings = Settings(),
    private val random: Random = Random.Default
) {
    companion object {
        const val MIN_PLAYERS = 6
        const val ABS_MIN_PLAYERS = 4
        const val MAX_PLAYERS = 15

        fun defaultMafiaCount(players: Int): Int = when {
            players <= 7 -> 1
            players <= 11 -> 2
            else -> 3
        }
    }

    private val playerMap = LinkedHashMap<String, Player>()
    var phase: Phase = Phase.LOBBY
        private set
    var night: Int = 0
        private set
    var day: Int = 0
        private set
    var winner: Winner? = null
        private set
    var lastNight: NightResult? = null
        private set
    var lastVote: VoteResult? = null
        private set
    var lastDoctorSaveId: String? = null
        private set

    private val mafiaVotes = HashMap<String, String>()
    private var doctorPick: String? = null
    private var detectivePick: String? = null
    private val votes = HashMap<String, String?>() // voter -> target (null = abstain)
    private var voteCandidates: Set<String>? = null // restricted candidates in re-vote
    private var revoteDone = false

    val log = mutableListOf<String>()

    init {
        require(playersIn.map { it.first }.toSet().size == playersIn.size) { "Duplicate player ids" }
        playersIn.forEach { (id, name) -> playerMap[id] = Player(id, name) }
    }

    val players: List<Player> get() = playerMap.values.toList()
    val alive: List<Player> get() = players.filter { it.alive }
    fun player(id: String): Player? = playerMap[id]

    fun mafiaCount(): Int {
        val n = playerMap.size
        val raw = settings.mafiaCountOverride ?: defaultMafiaCount(n)
        // never let mafia start at or above half the players
        return raw.coerceIn(1, maxOf(1, (n - 1) / 2))
    }

    /** Players needed to start, from the host's setting, never below the hard minimum. */
    fun needed(): Int = settings.minPlayers.coerceIn(ABS_MIN_PLAYERS, MAX_PLAYERS)

    fun canStart(): String? = when {
        phase != Phase.LOBBY -> "Game already started"
        playerMap.size < needed() -> "Need ${needed() - playerMap.size} more player${if (needed() - playerMap.size == 1) "" else "s"}"
        playerMap.size > MAX_PLAYERS -> "Too many players (max $MAX_PLAYERS)"
        else -> null
    }

    fun start(): EngineResult {
        canStart()?.let { return EngineResult.Rejected(it) }
        val ids = playerMap.keys.toMutableList().also { it.shuffle(random) }
        val roles = ArrayList<Role>()
        repeat(mafiaCount()) { roles += Role.MAFIA }
        if (settings.doctor) roles += Role.DOCTOR
        if (settings.detective) roles += Role.DETECTIVE
        while (roles.size < ids.size) roles += Role.TOWN
        // for tiny games with too many specials, drop specials rather than crash
        val trimmed = roles.take(ids.size)
        ids.forEachIndexed { i, id -> playerMap[id] = playerMap.getValue(id).copy(role = trimmed[i]) }
        phase = Phase.ROLE_REVEAL
        log += "Game started with ${ids.size} players"
        return EngineResult.Ok
    }

    /** Move on from role reveal into the first night. */
    fun beginFirstNight(): EngineResult {
        if (phase != Phase.ROLE_REVEAL) return EngineResult.Rejected("Not in role reveal")
        startNight()
        return EngineResult.Ok
    }

    private fun startNight() {
        night += 1
        phase = Phase.NIGHT
        mafiaVotes.clear(); doctorPick = null; detectivePick = null
        log += "Night $night begins"
    }

    // ---- night actions -------------------------------------------------

    private fun aliveWithRole(id: String, role: Role): Boolean {
        val p = playerMap[id] ?: return false
        return p.alive && p.role == role
    }

    fun submitMafiaVote(mafiaId: String, targetId: String): EngineResult {
        if (phase != Phase.NIGHT) return EngineResult.Rejected("Not night")
        if (night == 1) return EngineResult.Rejected("Nobody is killed on night 1")
        if (!aliveWithRole(mafiaId, Role.MAFIA)) return EngineResult.Rejected("Not an alive mafia")
        val t = playerMap[targetId] ?: return EngineResult.Rejected("Unknown target")
        if (!t.alive) return EngineResult.Rejected("Target is dead")
        if (t.role == Role.MAFIA) return EngineResult.Rejected("Mafia cannot kill their own")
        mafiaVotes[mafiaId] = targetId
        return EngineResult.Ok
    }

    fun submitDoctor(doctorId: String, targetId: String): EngineResult {
        if (phase != Phase.NIGHT) return EngineResult.Rejected("Not night")
        if (night == 1) return EngineResult.Rejected("No protection on night 1")
        if (!aliveWithRole(doctorId, Role.DOCTOR)) return EngineResult.Rejected("Not an alive doctor")
        val t = playerMap[targetId] ?: return EngineResult.Rejected("Unknown target")
        if (!t.alive) return EngineResult.Rejected("Target is dead")
        if (lastDoctorSaveId == targetId) return EngineResult.Rejected("Cannot protect the same person two nights in a row")
        doctorPick = targetId
        return EngineResult.Ok
    }

    fun submitDetective(detectiveId: String, targetId: String): EngineResult {
        if (phase != Phase.NIGHT) return EngineResult.Rejected("Not night")
        if (night == 1 && !settings.detectiveChecksNight1) return EngineResult.Rejected("No check on night 1")
        if (!aliveWithRole(detectiveId, Role.DETECTIVE)) return EngineResult.Rejected("Not an alive detective")
        val t = playerMap[targetId] ?: return EngineResult.Rejected("Unknown target")
        if (!t.alive) return EngineResult.Rejected("Target is dead")
        if (targetId == detectiveId) return EngineResult.Rejected("Cannot check yourself")
        detectivePick = targetId
        return EngineResult.Ok
    }

    /** Current live mafia tally, so mafia teammates can see each other's picks. */
    fun mafiaPicks(): Map<String, String> = mafiaVotes.toMap()

    /** Decide the mafia target from the votes. Returns null if no valid target. */
    private fun mafiaTarget(): String? {
        if (mafiaVotes.isEmpty()) return null
        val counts = mafiaVotes.values.groupingBy { it }.eachCount()
        if (settings.mafiaKillRule == MafiaKillRule.UNANIMOUS) {
            val aliveMafia = alive.count { it.role == Role.MAFIA }
            val (target, c) = counts.maxByOrNull { it.value } ?: return null
            return if (c == aliveMafia) target else null
        }
        val top = counts.values.max()
        val tied = counts.filterValues { it == top }.keys.sorted()
        return if (tied.size == 1) tied.first() else tied[random.nextInt(tied.size)]
    }

    fun resolveNight(): NightResult {
        check(phase == Phase.NIGHT) { "Not night" }
        val target = if (night == 1) null else mafiaTarget()
        val saved = doctorPick
        var killed: String? = null
        var savedFlag: String? = null
        if (target != null) {
            if (saved == target) savedFlag = target else killed = target
        }
        if (killed != null) {
            playerMap[killed] = playerMap.getValue(killed).copy(alive = false)
        }
        lastDoctorSaveId = if (night == 1) null else doctorPick
        var sawMafia: Boolean? = null
        val dt = detectivePick
        if (dt != null) sawMafia = playerMap.getValue(dt).role.isMafia
        val res = NightResult(night, killed, savedFlag, dt, sawMafia)
        lastNight = res
        phase = Phase.MORNING
        log += when {
            killed != null -> "Morning $night: ${playerMap.getValue(killed).name} was killed"
            savedFlag != null -> "Morning $night: nobody died (saved)"
            else -> "Morning $night: nobody died"
        }
        checkWinner()
        return res
    }

    fun beginDay(): EngineResult {
        if (phase != Phase.MORNING) return EngineResult.Rejected("Not morning")
        if (winner != null) return EngineResult.Rejected("Game over")
        day += 1
        phase = Phase.DAY
        return EngineResult.Ok
    }

    // ---- voting --------------------------------------------------------

    fun beginVote(): EngineResult {
        if (phase != Phase.DAY) return EngineResult.Rejected("Not day")
        votes.clear(); voteCandidates = null; revoteDone = false
        phase = Phase.VOTE
        return EngineResult.Ok
    }

    /** targetId null means abstain. */
    fun castVote(voterId: String, targetId: String?): EngineResult {
        if (phase != Phase.VOTE) return EngineResult.Rejected("Not voting")
        val v = playerMap[voterId] ?: return EngineResult.Rejected("Unknown voter")
        if (!v.alive) return EngineResult.Rejected("Dead players cannot vote")
        if (targetId != null) {
            val t = playerMap[targetId] ?: return EngineResult.Rejected("Unknown target")
            if (!t.alive) return EngineResult.Rejected("Target is dead")
            voteCandidates?.let { if (targetId !in it) return EngineResult.Rejected("Not a re-vote candidate") }
        }
        votes[voterId] = targetId
        return EngineResult.Ok
    }

    fun votesCast(): Int = votes.size
    fun votesExpected(): Int = alive.size

    /** Players who did not vote count as abstaining. */
    fun resolveVote(): VoteResult {
        check(phase == Phase.VOTE) { "Not voting" }
        val tally = HashMap<String, Int>()
        var abstain = 0
        alive.forEach { p ->
            val t = if (votes.containsKey(p.id)) votes[p.id] else null
            if (t == null) abstain++ else tally[t] = (tally[t] ?: 0) + 1
        }
        val top = tally.values.maxOrNull() ?: 0
        val leaders = tally.filterValues { it == top && top > 0 }.keys.sorted()
        val abstainWins = abstain >= top && abstain > 0 && top > 0 && abstain > top
        val wasRevote = revoteDone

        // plain majority of cast ballots against a single leader; abstain only wins if strictly higher
        if (leaders.size == 1 && !abstainWins) {
            val out = leaders.first()
            playerMap[out] = playerMap.getValue(out).copy(alive = false)
            val r = VoteResult(out, tally, abstain, emptyList(), wasRevote)
            lastVote = r
            log += "Day $day: ${playerMap.getValue(out).name} was voted out"
            phase = Phase.VOTE_RESULT
            checkWinner()
            return r
        }
        if (leaders.size > 1 && !revoteDone) {
            // one re-vote among the tied
            revoteDone = true
            voteCandidates = leaders.toSet()
            votes.clear()
            val r = VoteResult(null, tally, abstain, leaders, wasRevote)
            lastVote = r
            log += "Day $day: tie, re-vote"
            return r // phase stays VOTE
        }
        val r = VoteResult(null, tally, abstain, leaders, wasRevote)
        lastVote = r
        log += "Day $day: nobody voted out"
        phase = Phase.VOTE_RESULT
        return r
    }

    fun isRevote(): Boolean = revoteDone && phase == Phase.VOTE
    fun revoteCandidates(): Set<String> = voteCandidates ?: emptySet()

    /** After the vote result is shown, go to the next night (unless the game ended). */
    fun beginNextNight(): EngineResult {
        if (phase != Phase.VOTE_RESULT) return EngineResult.Rejected("Not at vote result")
        if (winner != null) return EngineResult.Rejected("Game over")
        startNight()
        return EngineResult.Ok
    }

    // ---- win check -----------------------------------------------------

    fun checkWinner(): Winner? {
        if (winner != null) return winner
        val mafia = alive.count { it.role.isMafia }
        val rest = alive.size - mafia
        winner = when {
            mafia == 0 -> Winner.TOWN
            mafia >= rest -> Winner.MAFIA
            else -> null
        }
        if (winner != null) {
            phase = Phase.ENDED
            log += "Game over: ${winner} wins"
        }
        return winner
    }

    /** A player left for good (kicked or gone too long): treat as dead without a reveal. */
    fun removePlayer(id: String): EngineResult {
        val p = playerMap[id] ?: return EngineResult.Rejected("Unknown player")
        if (phase == Phase.LOBBY) { playerMap.remove(id); return EngineResult.Ok }
        if (!p.alive) return EngineResult.Ok
        playerMap[id] = p.copy(alive = false)
        mafiaVotes.remove(id); votes.remove(id)
        log += "${p.name} left the game"
        checkWinner()
        return EngineResult.Ok
    }

    fun addLobbyPlayer(id: String, name: String): EngineResult {
        if (phase != Phase.LOBBY) return EngineResult.Rejected("Game already started")
        if (playerMap.size >= MAX_PLAYERS) return EngineResult.Rejected("Room full")
        if (playerMap.containsKey(id)) return EngineResult.Rejected("Already joined")
        playerMap[id] = Player(id, name)
        return EngineResult.Ok
    }

    fun forceEnd() { if (winner == null) { phase = Phase.ENDED; log += "Host ended the game" } }
}
