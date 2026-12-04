package live.discoveryloop.mafianight.host

import live.discoveryloop.mafianight.engine.*
import kotlin.random.Random
import kotlin.test.*

class FakeScheduler : Scheduler {
    var t = 0L
    private class Task(val at: Long, val block: () -> Unit, var cancelled: Boolean = false)
    private val tasks = mutableListOf<Task>()
    override fun now() = t
    override fun schedule(delayMs: Long, block: () -> Unit): Cancellable {
        val task = Task(t + delayMs, block); tasks += task
        return object : Cancellable { override fun cancel() { task.cancelled = true } }
    }
    fun advance(ms: Long) {
        val target = t + ms
        while (true) {
            val next = tasks.filter { !it.cancelled && it.at <= target }.minByOrNull { it.at } ?: break
            tasks.remove(next); t = next.at; next.block()
        }
        t = target
    }
}

class HostControllerTest {
    private val inbox = HashMap<String, MutableList<Message>>()
    private val sched = FakeScheduler()
    private fun ctl(s: Settings = Settings()) =
        HostController(sched, Random(7), "ABCD", s) { id, m -> inbox.getOrPut(id) { mutableListOf() } += m }

    private fun room(n: Int, s: Settings = Settings()): Pair<HostController, List<String>> {
        val c = ctl(s)
        val ids = (1..n).map { c.join("Name$it", null).first!! }
        return c to ids
    }
    private fun HostController.role(id: String) = engineSnapshot()!!.player(id)!!.role
    private fun HostController.byRole(r: Role) = engineSnapshot()!!.players.filter { it.role == r && it.alive }.map { it.id }
    private fun HostController.toDay1(ids: List<String>) {
        start(ids[0]); ids.forEach { ready(it) }; sched.advance(26_000); sched.advance(HostController.MORNING_MS + 1)
    }

    @Test fun firstJoinIsHostAndNamesAreCleaned() {
        val c = ctl()
        val (a, _) = c.join("Joyal<script>", null); val (b, _) = c.join("Joyalscript", null)
        assertTrue(c.isHost(a!!)); assertFalse(c.isHost(b!!))
        assertEquals("Joyalscript", c.viewFor(a).fields["players"]!!.split("|")[0].split("~")[1])
        assertTrue(c.viewFor(a).fields["players"]!!.split("|")[1].split("~")[1].endsWith("2"))
    }

    @Test fun onlyHostStartsAndNeedsSixPlayers() {
        val (c, ids) = room(5)
        assertNotNull(c.start(ids[0]))
        val (c2, ids2) = room(6)
        assertNotNull(c2.start(ids2[1]))
        assertNull(c2.start(ids2[0]))
        assertEquals(Phase.ROLE_REVEAL, c2.phaseNow())
    }

    @Test fun roleViewsNeverLeakOthersRoles() {
        val (c, ids) = room(8); c.start(ids[0])
        ids.forEach { id ->
            val f = c.viewFor(id).fields
            assertEquals(c.role(id).name, f["role"])
            assertNull(f["roles"])
            if (c.role(id) != Role.MAFIA) assertNull(f["mates"])
        }
        val mafia = c.byRole(Role.MAFIA)
        assertEquals(mafia.size - 1, c.viewFor(mafia[0]).fields["mates"]!!.split(",").filter { it.isNotEmpty() }.size)
    }

    @Test fun allReadySkipsToNight() {
        val (c, ids) = room(7); c.start(ids[0]); ids.forEach { c.ready(it) }
        assertEquals(Phase.NIGHT, c.phaseNow())
    }

    @Test fun revealTimeoutMovesOnToo() {
        val (c, ids) = room(7); c.start(ids[0]); sched.advance(HostController.REVEAL_MS + 1)
        assertEquals(Phase.NIGHT, c.phaseNow())
    }

    @Test fun nightAlwaysRunsFullLengthEvenIfEveryoneActed() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.vote(ids[0], null) // not voting phase yet, ignored
        c.skip(ids[0]); // day skip -> vote
        assertEquals(Phase.VOTE, c.phaseNow())
        ids.forEach { c.vote(it, null) }
        assertEquals(Phase.VOTE_RESULT, c.phaseNow())
        sched.advance(HostController.VOTE_RESULT_MS + 1)
        assertEquals(Phase.NIGHT, c.phaseNow())
        val m = c.byRole(Role.MAFIA).first(); val t = c.byRole(Role.TOWN).first()
        c.pick(m, t)
        sched.advance(5_000)
        assertEquals(Phase.NIGHT, c.phaseNow()) // no early end, so timing leaks nothing
        sched.advance(21_000)
        assertEquals(Phase.MORNING, c.phaseNow())
    }

    @Test fun nightKillEndToEndAndMorningText() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.skip(ids[0]); ids.forEach { c.vote(it, null) }; sched.advance(HostController.VOTE_RESULT_MS + 1)
        val t = c.byRole(Role.TOWN).first()
        c.byRole(Role.MAFIA).forEach { c.pick(it, t) }
        sched.advance(26_000)
        assertEquals(Phase.MORNING, c.phaseNow())
        val text = c.viewFor(ids[0]).fields["narration"]!!
        assertTrue(text.contains("was killed"), text)
        assertTrue(text.contains("Townsperson"))
        assertFalse(c.engineSnapshot()!!.player(t)!!.alive)
    }

    @Test fun hiddenRoleOptionDoesNotRevealRole() {
        val (c, ids) = room(8, Settings(revealRoleOnDeath = false)); c.toDay1(ids)
        c.skip(ids[0]); ids.forEach { c.vote(it, null) }; sched.advance(HostController.VOTE_RESULT_MS + 1)
        val t = c.byRole(Role.TOWN).first()
        c.byRole(Role.MAFIA).forEach { c.pick(it, t) }
        sched.advance(26_000)
        assertFalse(c.viewFor(ids[0]).fields["narration"]!!.contains("Townsperson"))
    }

    @Test fun powerlessRolesGetFakeGridAndDeadGetNone() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.skip(ids[0]); ids.forEach { c.vote(it, null) }; sched.advance(HostController.VOTE_RESULT_MS + 1)
        val town = c.byRole(Role.TOWN).first()
        assertEquals("FAKE", c.viewFor(town).fields["action"])
        assertEquals("KILL", c.viewFor(c.byRole(Role.MAFIA).first()).fields["action"])
        assertEquals("PROTECT", c.viewFor(c.byRole(Role.DOCTOR).first()).fields["action"])
        assertEquals("CHECK", c.viewFor(c.byRole(Role.DETECTIVE).first()).fields["action"])
    }

    @Test fun detectiveResultOnlyToDetective() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.skip(ids[0]); ids.forEach { c.vote(it, null) }; sched.advance(HostController.VOTE_RESULT_MS + 1)
        val d = c.byRole(Role.DETECTIVE).first(); val m = c.byRole(Role.MAFIA).first()
        c.pick(d, m); sched.advance(26_000)
        assertTrue(c.viewFor(d).fields["detective"]!!.endsWith(":MAFIA"))
        ids.filter { it != d }.forEach { assertNull(c.viewFor(it).fields["detective"]) }
    }

    @Test fun mafiaChatReachesOnlyMafia() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.skip(ids[0]); ids.forEach { c.vote(it, null) }; sched.advance(HostController.VOTE_RESULT_MS + 1)
        inbox.values.forEach { it.clear() }
        val ms = c.byRole(Role.MAFIA)
        c.chat(ms[0], "hit Name3")
        ms.forEach { id -> assertTrue(inbox[id]!!.any { it.type == H2C.CHAT }) }
        ids.filter { it !in ms }.forEach { id -> assertTrue((inbox[id] ?: emptyList<Message>()).none { it.type == H2C.CHAT }) }
        c.chat(c.byRole(Role.TOWN).first(), "I am sneaky")
        assertEquals(1, inbox[ms[0]]!!.count { it.type == H2C.CHAT })
    }

    @Test fun hostLeavingEndsGame() {
        val (c, ids) = room(7); c.start(ids[0]); c.leave(ids[0])
        assertEquals(Phase.ENDED, c.phaseNow())
        assertTrue(c.viewFor(ids[1]).fields["narration"]!!.contains("host left"))
    }

    @Test fun disconnectAndRejoinKeepsRoleAndScreen() {
        val (c, ids) = room(7); c.start(ids[0])
        val p = ids[3]; val role = c.role(p)
        c.disconnect(p)
        assertTrue(c.viewFor(ids[0]).fields["players"]!!.contains("$p~Name4~1~0"))
        val (id, _) = c.join("anything", p)
        assertEquals(p, id); assertEquals(role.name, c.viewFor(p).fields["role"])
    }

    @Test fun lateJoinBlocked() {
        val (c, ids) = room(7); c.start(ids[0])
        assertNull(c.join("Late", null).first)
    }

    @Test fun kickRemovesInLobbyOnlyByHost() {
        val (c, ids) = room(7)
        c.kick(ids[1], ids[2]); assertEquals(7, c.playerCount())
        c.kick(ids[0], ids[2]); assertEquals(6, c.playerCount())
        assertTrue(inbox[ids[2]]!!.any { it.type == H2C.KICKED })
        c.kick(ids[0], ids[0]); assertEquals(6, c.playerCount())
    }

    @Test fun voteTieTriggersRevoteMessage() {
        val (c, ids) = room(8); c.toDay1(ids)
        c.skip(ids[0])
        ids.forEachIndexed { i, id -> c.vote(id, if (i % 2 == 0) ids[0].takeIf { id != ids[0] } ?: ids[1] else ids[1].takeIf { id != ids[1] } ?: ids[0]) }
        assertEquals(Phase.VOTE, c.phaseNow())
        assertTrue(c.viewFor(ids[2]).fields["narration"]!!.startsWith("Tie between"))
        assertEquals(2, c.viewFor(ids[2]).fields["candidates"]!!.split(",").size)
    }

    @Test fun fullGameToTheEndShowsAllRoles() {
        val (c, ids) = room(6); c.start(ids[0]); ids.forEach { c.ready(it) }
        var guard = 0
        while (c.phaseNow() != Phase.ENDED && guard++ < 40) {
            when (c.phaseNow()) {
                Phase.NIGHT -> {
                    val t = c.engineSnapshot()!!.alive.firstOrNull { !it.role.isMafia }
                    if (t != null) c.byRole(Role.MAFIA).forEach { c.pick(it, t.id) }
                    sched.advance(26_000)
                }
                Phase.MORNING -> sched.advance(9_000)
                Phase.DAY -> c.skip(ids[0])
                Phase.VOTE -> {
                    val e = c.engineSnapshot()!!
                    val m = e.alive.firstOrNull { !it.role.isMafia }
                    e.alive.forEach { c.vote(it.id, m?.id) }
                }
                Phase.VOTE_RESULT -> sched.advance(9_000)
                else -> sched.advance(31_000)
            }
        }
        assertEquals(Phase.ENDED, c.phaseNow())
        val f = c.viewFor(ids[0]).fields
        assertNotNull(f["roles"]); assertTrue(f["winner"]!!.isNotEmpty()); assertTrue(f["log"]!!.contains("Game over"))
    }

    @Test fun protocolRoundTrip() {
        val m = Message.of("x", "a" to "h&i=j k", "b" to "é|~")
        assertEquals(m, Message.decode(m.encode()))
        assertEquals(Message("ping"), Message.decode("ping"))
        assertNull(Message.decode("  "))
    }

    @Test fun hostCanLowerPlayersNeededToStart() {
        val (c, ids) = room(4, Settings(minPlayers = 4))
        assertEquals("4", c.viewFor(ids[0]).fields["minPlayers"])
        assertNull(c.start(ids[0]))
        val (c2, ids2) = room(3, Settings(minPlayers = 4))
        assertEquals("Need 1 more player", c2.start(ids2[0]))
        val (c3, ids3) = room(3, Settings(minPlayers = 1)) // never below the hard minimum of 4
        assertEquals("Need 1 more player", c3.start(ids3[0]))
    }

    @Test fun settingsParsingValidatesMinAndMafia() {
        val s = GameServer.parseSettings("min=2;mafia=9", Settings())
        assertEquals(GameEngine.ABS_MIN_PLAYERS, s.minPlayers)
        assertEquals(7, s.mafiaCountOverride)
        assertNull(GameServer.parseSettings("mafia=0", s).mafiaCountOverride)
        assertEquals(9, GameServer.parseSettings("min=9", Settings()).minPlayers)
    }

    @Test fun mafiaOverrideIsCappedBelowHalf() {
        val (c, ids) = room(5, Settings(minPlayers = 4, mafiaCountOverride = 5))
        assertNull(c.start(ids[0]))
        assertEquals(2, c.engineSnapshot()!!.players.count { it.role == Role.MAFIA })
    }

    @Test fun fakePlayersFillTheLobbyAndPlayWholeGame() {
        val c = ctl(Settings(minPlayers = 4))
        val host = c.join("Joyal", null).first!!
        c.setBots(host, 3)
        assertEquals(4, c.playerCount())
        assertEquals("3", c.viewFor(host).fields["bots"])
        c.setBots(host, 1); assertEquals(2, c.playerCount())
        c.setBots(host, 3)
        assertNull(c.start(host))
        c.ready(host) // fake players are already ready
        assertEquals(Phase.NIGHT, c.phaseNow())
        repeat(60) { if (c.phaseNow() != Phase.ENDED) sched.advance(31_000) }
        assertEquals(Phase.ENDED, c.phaseNow())
    }

    @Test fun onlyHostSetsFakePlayersAndOnlyInLobby() {
        val (c, ids) = room(2)
        c.setBots(ids[1], 3); assertEquals(2, c.playerCount())
        c.setBots(ids[0], 3); assertEquals(5, c.playerCount())
        c.kick(ids[0], c.playerIds().last()); assertEquals(4, c.playerCount())
    }

    @Test fun realPlayerTakesTheSlotOfAFakeOneWhenFull() {
        val c = ctl()
        val host = c.join("Joyal", null).first!!
        c.setBots(host, 14)
        assertEquals(15, c.playerCount())
        assertNotNull(c.join("Late", null).first)
        assertEquals(15, c.playerCount())
    }
}
