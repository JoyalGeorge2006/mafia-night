package live.discoveryloop.mafianight.app

import live.discoveryloop.mafianight.host.Message

data class PlayerRow(val id: String, val name: String, val alive: Boolean, val online: Boolean)

data class RoomFound(val name: String, val host: String, val port: Int)

/** Everything one phone is allowed to know, parsed from the host's state message. */
data class Ui(
    val phase: String = "NONE",
    val room: String = "",
    val you: String = "",
    val isHost: Boolean = false,
    val players: List<PlayerRow> = emptyList(),
    val narration: String = "",
    val deadline: Long = 0L,
    val minPlayers: Int = 6,
    val mafiaCount: Int = 0,
    val settings: Map<String, String> = emptyMap(),
    val role: String? = null,
    val alive: Boolean = true,
    val mates: List<String> = emptyList(),
    val night: Int = 0,
    val action: String = "NONE",
    val picks: Map<String, String> = emptyMap(),
    val noProtect: String? = null,
    val detective: Pair<String, Boolean>? = null, // name to isMafia
    val votesCast: Int = 0,
    val votesExpected: Int = 0,
    val candidates: List<String> = emptyList(),
    val ready: Boolean = false,
    val tally: Map<String, Int> = emptyMap(),
    val roles: Map<String, String> = emptyMap(),
    val winner: String = "",
    val log: List<String> = emptyList(),
    val bots: Int = 0
) {
    fun name(id: String) = players.firstOrNull { it.id == id }?.name ?: "?"
    val alivePlayers get() = players.filter { it.alive }

    companion object {
        fun parse(m: Message): Ui {
            val f = m.fields
            fun kv(s: String?, sep: Char = ',') = (s ?: "").split(sep).filter { it.contains(':') }.associate { it.substringBefore(':') to it.substringAfter(':') }
            val players = (f["players"] ?: "").split("|").filter { it.isNotEmpty() }.mapNotNull {
                val p = it.split("~"); if (p.size < 4) null else PlayerRow(p[0], p[1], p[2] == "1", p[3] == "1")
            }
            val det = f["detective"]?.let { it.substringBeforeLast(':') to (it.substringAfterLast(':') == "MAFIA") }
            return Ui(
                phase = f["phase"] ?: "NONE", room = f["room"] ?: "", you = f["you"] ?: "", isHost = f["host"] == "1",
                players = players, narration = f["narration"] ?: "", deadline = f["deadline"]?.toLongOrNull() ?: 0L,
                minPlayers = f["minPlayers"]?.toIntOrNull() ?: 6, mafiaCount = f["mafiaCount"]?.toIntOrNull() ?: 0,
                settings = (f["settings"] ?: "").split(';').filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') },
                role = f["role"], alive = f["alive"] != "0",
                mates = (f["mates"] ?: "").split(',').filter { it.isNotEmpty() },
                night = f["night"]?.toIntOrNull() ?: 0, action = f["action"] ?: "NONE",
                picks = kv(f["picks"]), noProtect = f["noProtect"], detective = det,
                votesCast = f["votesCast"]?.toIntOrNull() ?: 0, votesExpected = f["votesExpected"]?.toIntOrNull() ?: 0,
                candidates = (f["candidates"] ?: "").split(',').filter { it.isNotEmpty() },
                ready = f["ready"] == "1", tally = kv(f["tally"]).mapValues { it.value.toIntOrNull() ?: 0 },
                roles = kv(f["roles"]), winner = f["winner"] ?: "",
                log = (f["log"] ?: "").split('|').filter { it.isNotEmpty() },
                bots = f["bots"]?.toIntOrNull() ?: 0
            )
        }
    }
}

fun roleLabel(r: String?) = when (r) {
    "MAFIA" -> "Mafia"; "DOCTOR" -> "Doctor"; "DETECTIVE" -> "Detective"; "TOWN" -> "Townsperson"; else -> "?"
}

fun roleBlurb(r: String?) = when (r) {
    "MAFIA" -> "You know the other mafia. Each night you choose one person to kill. By day, blend in."
    "DOCTOR" -> "Each night, protect one person. You can protect yourself, but not the same person two nights in a row."
    "DETECTIVE" -> "Each night, check one person. You learn if they are mafia or not."
    "TOWN" -> "You have no night power. Talk, watch, and vote out the mafia."
    else -> ""
}
