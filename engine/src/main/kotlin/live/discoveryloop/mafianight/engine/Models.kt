package live.discoveryloop.mafianight.engine

enum class Role(val label: String, val isMafia: Boolean) {
    MAFIA("Mafia", true),
    DOCTOR("Doctor", false),
    DETECTIVE("Detective", false),
    TOWN("Townsperson", false)
}

enum class Phase { LOBBY, ROLE_REVEAL, NIGHT, MORNING, DAY, VOTE, VOTE_RESULT, ENDED }

enum class Winner { TOWN, MAFIA }

data class Player(
    val id: String,
    val name: String,
    val role: Role = Role.TOWN,
    val alive: Boolean = true
)

enum class MafiaKillRule { MAJORITY, UNANIMOUS }

data class Settings(
    val mafiaCountOverride: Int? = null,
    val doctor: Boolean = true,
    val detective: Boolean = true,
    val detectiveChecksNight1: Boolean = false,
    val mafiaKillRule: MafiaKillRule = MafiaKillRule.MAJORITY,
    val revealRoleOnDeath: Boolean = true,
    val nightSeconds: Int = 25,
    val discussionSeconds: Int = 180,
    val voteSeconds: Int = 30,
    /** Players needed to start. Host can lower it down to GameEngine.ABS_MIN_PLAYERS. */
    val minPlayers: Int = 6
)

data class NightResult(
    val night: Int,
    val killedId: String?,
    val savedId: String?,
    val detectiveTargetId: String?,
    val detectiveSawMafia: Boolean?
)

data class VoteResult(
    val eliminatedId: String?,
    val tally: Map<String, Int>,
    val abstain: Int,
    val tiedIds: List<String>,
    val wasRevote: Boolean
)

sealed class EngineResult {
    object Ok : EngineResult()
    data class Rejected(val reason: String) : EngineResult()
}
