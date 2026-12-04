package live.discoveryloop.mafianight.engine

import kotlin.random.Random
import kotlin.test.*

class GameEngineTest {
    private fun players(n: Int) = (1..n).map { "p$it" to "Player$it" }
    private fun engine(n: Int = 8, s: Settings = Settings(), seed: Int = 1) =
        GameEngine(players(n), s, Random(seed))
    private fun started(n: Int = 8, s: Settings = Settings(), seed: Int = 1) =
        engine(n, s, seed).also { assertEquals(EngineResult.Ok, it.start()) }
    private fun GameEngine.withRole(r: Role) = players.filter { it.role == r && it.alive }
    private fun GameEngine.toNight2() {
        beginFirstNight(); resolveNight(); beginDay(); beginVote(); resolveVote(); beginNextNight()
    }

    @Test fun mafiaCountByPlayers() {
        assertEquals(1, GameEngine.defaultMafiaCount(6)); assertEquals(1, GameEngine.defaultMafiaCount(7))
        assertEquals(2, GameEngine.defaultMafiaCount(8)); assertEquals(2, GameEngine.defaultMafiaCount(11))
        assertEquals(3, GameEngine.defaultMafiaCount(12)); assertEquals(3, GameEngine.defaultMafiaCount(15))
    }

    @Test fun cannotStartWithTooFewOrMany() {
        assertTrue(engine(5).start() is EngineResult.Rejected)
        assertTrue(engine(16).start() is EngineResult.Rejected)
        assertEquals("Need 2 more players", engine(4).canStart())
    }

    @Test fun rolesAssignedCorrectly() {
        for (n in 6..15) {
            val e = started(n, seed = n)
            assertEquals(GameEngine.defaultMafiaCount(n), e.players.count { it.role == Role.MAFIA }, "mafia n=$n")
            assertEquals(1, e.players.count { it.role == Role.DOCTOR })
            assertEquals(1, e.players.count { it.role == Role.DETECTIVE })
            assertEquals(n, e.players.size)
            assertEquals(Phase.ROLE_REVEAL, e.phase)
        }
    }

    @Test fun hostGetsRandomRoleToo() {
        val seen = mutableSetOf<Role>()
        for (seed in 1..60) seen += started(8, seed = seed).player("p1")!!.role
        assertTrue(seen.containsAll(listOf(Role.MAFIA, Role.DOCTOR, Role.DETECTIVE, Role.TOWN)))
    }

    @Test fun mafiaOverrideIsCapped() {
        val e = started(6, Settings(mafiaCountOverride = 5))
        assertEquals(2, e.players.count { it.role == Role.MAFIA })
    }

    @Test fun doctorAndDetectiveToggles() {
        val e = started(8, Settings(doctor = false, detective = false))
        assertEquals(0, e.players.count { it.role == Role.DOCTOR || it.role == Role.DETECTIVE })
    }

    @Test fun nobodyDiesNight1() {
        val e = started(); e.beginFirstNight()
        val m = e.withRole(Role.MAFIA).first(); val t = e.withRole(Role.TOWN).first()
        assertTrue(e.submitMafiaVote(m.id, t.id) is EngineResult.Rejected)
        val r = e.resolveNight()
        assertNull(r.killedId); assertEquals(8, e.alive.size); assertEquals(Phase.MORNING, e.phase)
    }

    @Test fun detectiveNight1OnlyIfEnabled() {
        val e = started(); e.beginFirstNight()
        val d = e.withRole(Role.DETECTIVE).first(); val t = e.withRole(Role.TOWN).first()
        assertTrue(e.submitDetective(d.id, t.id) is EngineResult.Rejected)
        val e2 = started(s = Settings(detectiveChecksNight1 = true)); e2.beginFirstNight()
        val d2 = e2.withRole(Role.DETECTIVE).first(); val m = e2.withRole(Role.MAFIA).first()
        assertEquals(EngineResult.Ok, e2.submitDetective(d2.id, m.id))
        assertEquals(true, e2.resolveNight().detectiveSawMafia)
    }

    @Test fun mafiaKillsOnNight2() {
        val e = started(); e.toNight2()
        val target = e.withRole(Role.TOWN).first()
        e.withRole(Role.MAFIA).forEach { assertEquals(EngineResult.Ok, e.submitMafiaVote(it.id, target.id)) }
        val r = e.resolveNight()
        assertEquals(target.id, r.killedId); assertFalse(e.player(target.id)!!.alive)
    }

    @Test fun doctorSavesTarget() {
        val e = started(); e.toNight2()
        val target = e.withRole(Role.TOWN).first(); val doc = e.withRole(Role.DOCTOR).first()
        e.withRole(Role.MAFIA).forEach { e.submitMafiaVote(it.id, target.id) }
        assertEquals(EngineResult.Ok, e.submitDoctor(doc.id, target.id))
        val r = e.resolveNight()
        assertNull(r.killedId); assertEquals(target.id, r.savedId); assertTrue(e.player(target.id)!!.alive)
    }

    @Test fun doctorCanSaveSelfButNotSameTwiceInARow() {
        val e = started(10); e.toNight2()
        val doc = e.withRole(Role.DOCTOR).first()
        assertEquals(EngineResult.Ok, e.submitDoctor(doc.id, doc.id))
        e.resolveNight(); e.beginDay(); e.beginVote(); e.resolveVote(); e.beginNextNight()
        assertTrue(e.submitDoctor(doc.id, doc.id) is EngineResult.Rejected)
        val other = e.alive.first { it.id != doc.id }
        assertEquals(EngineResult.Ok, e.submitDoctor(doc.id, other.id))
    }

    @Test fun mafiaCannotKillMafiaOrDead() {
        val e = started(); e.toNight2()
        val ms = e.withRole(Role.MAFIA)
        assertTrue(e.submitMafiaVote(ms[0].id, ms[1].id) is EngineResult.Rejected)
        assertTrue(e.submitMafiaVote("nobody", ms[0].id) is EngineResult.Rejected)
    }

    @Test fun nonMafiaCannotUseMafiaPower() {
        val e = started(); e.toNight2()
        val town = e.withRole(Role.TOWN)
        assertTrue(e.submitMafiaVote(town[0].id, town[1].id) is EngineResult.Rejected)
        assertTrue(e.submitDoctor(town[0].id, town[1].id) is EngineResult.Rejected)
        assertTrue(e.submitDetective(town[0].id, town[1].id) is EngineResult.Rejected)
    }

    @Test fun majorityVoteWins() {
        val e = started(12); e.toNight2()
        val ms = e.withRole(Role.MAFIA); val towns = e.withRole(Role.TOWN)
        e.submitMafiaVote(ms[0].id, towns[0].id); e.submitMafiaVote(ms[1].id, towns[0].id); e.submitMafiaVote(ms[2].id, towns[1].id)
        assertEquals(towns[0].id, e.resolveNight().killedId)
    }

    @Test fun tieIsRandomAmongTied() {
        var firstPicked = 0; var secondPicked = 0
        for (seed in 1..40) {
            val e = started(8, seed = seed); e.toNight2()
            val ms = e.withRole(Role.MAFIA); val towns = e.withRole(Role.TOWN)
            e.submitMafiaVote(ms[0].id, towns[0].id); e.submitMafiaVote(ms[1].id, towns[1].id)
            val k = e.resolveNight().killedId
            if (k == towns[0].id) firstPicked++ else if (k == towns[1].id) secondPicked++ else fail("killed someone not tied")
        }
        assertTrue(firstPicked > 0 && secondPicked > 0)
    }

    @Test fun unanimousRuleNeedsAllMafia() {
        val e = started(8, Settings(mafiaKillRule = MafiaKillRule.UNANIMOUS)); e.toNight2()
        val ms = e.withRole(Role.MAFIA); val towns = e.withRole(Role.TOWN)
        e.submitMafiaVote(ms[0].id, towns[0].id); e.submitMafiaVote(ms[1].id, towns[1].id)
        assertNull(e.resolveNight().killedId)
        val e2 = started(8, Settings(mafiaKillRule = MafiaKillRule.UNANIMOUS)); e2.toNight2()
        val t = e2.withRole(Role.TOWN).first()
        e2.withRole(Role.MAFIA).forEach { e2.submitMafiaVote(it.id, t.id) }
        assertEquals(t.id, e2.resolveNight().killedId)
    }

    @Test fun noMafiaVoteMeansNoKill() {
        val e = started(); e.toNight2()
        assertNull(e.resolveNight().killedId)
    }

    @Test fun detectiveGetsCorrectResult() {
        val e = started(); e.toNight2()
        val d = e.withRole(Role.DETECTIVE).first()
        val m = e.withRole(Role.MAFIA).first(); val t = e.withRole(Role.TOWN).first()
        e.submitDetective(d.id, t.id); assertEquals(false, e.resolveNight().detectiveSawMafia)
        e.beginDay(); e.beginVote(); e.resolveVote(); e.beginNextNight()
        e.submitDetective(d.id, m.id); assertEquals(true, e.resolveNight().detectiveSawMafia)
    }

    @Test fun detectiveCannotCheckSelf() {
        val e = started(); e.toNight2()
        val d = e.withRole(Role.DETECTIVE).first()
        assertTrue(e.submitDetective(d.id, d.id) is EngineResult.Rejected)
    }

    @Test fun voteOutsPlayerWithMostVotes() {
        val e = started(); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        val target = e.alive[3]
        e.alive.forEach { if (it.id != target.id) e.castVote(it.id, target.id) else e.castVote(it.id, null) }
        val r = e.resolveVote()
        assertEquals(target.id, r.eliminatedId); assertFalse(e.player(target.id)!!.alive)
    }

    @Test fun tieTriggersOneRevoteThenNobody() {
        val e = started(8); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        val a = e.alive[0]; val b = e.alive[1]
        e.alive.forEachIndexed { i, p -> e.castVote(p.id, if (i % 2 == 0) b.id else a.id) }
        val r1 = e.resolveVote()
        assertNull(r1.eliminatedId); assertEquals(setOf(a.id, b.id), r1.tiedIds.toSet())
        assertEquals(Phase.VOTE, e.phase); assertTrue(e.isRevote())
        assertTrue(e.castVote(e.alive[2].id, e.alive[5].id) is EngineResult.Rejected)
        e.alive.forEachIndexed { i, p -> e.castVote(p.id, if (i % 2 == 0) b.id else a.id) }
        val r2 = e.resolveVote()
        assertNull(r2.eliminatedId); assertEquals(Phase.VOTE_RESULT, e.phase); assertEquals(8, e.alive.size)
    }

    @Test fun revoteCanEliminate() {
        val e = started(8); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        val a = e.alive[0]; val b = e.alive[1]
        e.alive.forEachIndexed { i, p -> e.castVote(p.id, if (i % 2 == 0) b.id else a.id) }
        e.resolveVote()
        e.alive.forEach { e.castVote(it.id, a.id) }
        assertEquals(a.id, e.resolveVote().eliminatedId)
    }

    @Test fun abstainMajorityMeansNobodyOut() {
        val e = started(8); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        e.castVote(e.alive[0].id, e.alive[1].id)
        // everyone else abstains (no vote counts as abstain)
        val r = e.resolveVote()
        assertNull(r.eliminatedId); assertEquals(8, e.alive.size)
    }

    @Test fun allAbstainMeansNobodyOut() {
        val e = started(8); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        assertNull(e.resolveVote().eliminatedId)
    }

    @Test fun deadCannotVoteOrBeVoted() {
        val e = started(); e.toNight2()
        val t = e.withRole(Role.TOWN).first()
        e.withRole(Role.MAFIA).forEach { e.submitMafiaVote(it.id, t.id) }
        e.resolveNight(); e.beginDay(); e.beginVote()
        assertTrue(e.castVote(t.id, e.alive[0].id) is EngineResult.Rejected)
        assertTrue(e.castVote(e.alive[0].id, t.id) is EngineResult.Rejected)
    }

    @Test fun townWinsWhenAllMafiaOut() {
        val e = started(6); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        val m = e.withRole(Role.MAFIA).first()
        e.alive.forEach { e.castVote(it.id, m.id) }
        e.resolveVote()
        assertEquals(Winner.TOWN, e.winner); assertEquals(Phase.ENDED, e.phase)
        assertTrue(e.beginNextNight() is EngineResult.Rejected)
    }

    @Test fun mafiaWinAtParity() {
        val e = started(6) // 1 mafia, 5 others
        e.toNight2()
        // kill until parity: 1 mafia vs 1 other
        var rounds = 0
        while (e.winner == null && rounds < 10) {
            val t = e.alive.first { !it.role.isMafia }
            e.withRole(Role.MAFIA).forEach { e.submitMafiaVote(it.id, t.id) }
            e.resolveNight()
            if (e.winner != null) break
            e.beginDay(); e.beginVote(); e.resolveVote(); e.beginNextNight(); rounds++
        }
        assertEquals(Winner.MAFIA, e.winner)
    }

    @Test fun winCheckAfterNightKill() {
        val e = started(6, seed = 3); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        // vote out two non-mafia to bring parity close
        val nonMafia = e.alive.filter { !it.role.isMafia }
        e.alive.forEach { e.castVote(it.id, nonMafia[0].id) }
        e.resolveVote(); e.beginNextNight()
        val t = e.alive.first { !it.role.isMafia }
        e.withRole(Role.MAFIA).forEach { e.submitMafiaVote(it.id, t.id) }
        e.resolveNight()
        // 5 -> 4 alive (1 mafia, 3 town) not yet parity
        assertNull(e.winner)
    }

    @Test fun removePlayerInLobbyAndGame() {
        val e = engine(7); e.removePlayer("p7"); assertEquals(6, e.players.size)
        e.start(); val m = e.withRole(Role.MAFIA).first()
        e.removePlayer(m.id); assertEquals(Winner.TOWN, e.winner)
    }

    @Test fun leavingDoesNotCrashPendingVotes() {
        val e = started(8); e.beginFirstNight(); e.resolveNight(); e.beginDay(); e.beginVote()
        e.castVote(e.alive[0].id, e.alive[1].id)
        e.removePlayer(e.alive[0].id)
        e.resolveVote()
    }

    @Test fun cannotJoinAfterStart() {
        val e = started(); assertTrue(e.addLobbyPlayer("late", "Late") is EngineResult.Rejected)
    }

    @Test fun lobbyLimits() {
        val e = engine(15); assertTrue(e.addLobbyPlayer("x", "X") is EngineResult.Rejected)
        assertTrue(engine(6).addLobbyPlayer("p1", "Dup") is EngineResult.Rejected)
    }

    @Test fun phasesCannotBeSkipped() {
        val e = started()
        assertTrue(e.beginDay() is EngineResult.Rejected)
        assertTrue(e.beginVote() is EngineResult.Rejected)
        assertTrue(e.castVote("p1", null) is EngineResult.Rejected)
    }

    @Test fun fullRandomGamesAlwaysTerminate() {
        for (seed in 1..300) {
            val n = 6 + seed % 10
            val rnd = Random(seed)
            val e = GameEngine(players(n), Settings(), rnd); e.start(); e.beginFirstNight(); e.resolveNight()
            var guard = 0
            while (e.winner == null && guard++ < 60) {
                e.beginDay(); e.beginVote()
                e.alive.forEach { e.castVote(it.id, e.alive.random(rnd).id) }
                var r = e.resolveVote()
                if (e.phase == Phase.VOTE) { e.alive.forEach { e.castVote(it.id, e.revoteCandidates().random(rnd)) }; r = e.resolveVote() }
                if (e.winner != null) break
                e.beginNextNight()
                val t = e.alive.filter { !it.role.isMafia }.random(rnd)
                e.withRole(Role.MAFIA).forEach { e.submitMafiaVote(it.id, t.id) }
                e.withRole(Role.DOCTOR).forEach { d -> e.alive.filter { it.id != e.lastDoctorSaveId }.randomOrNull(rnd)?.let { x -> e.submitDoctor(d.id, x.id) } }
                e.resolveNight()
            }
            assertNotNull(e.winner, "seed $seed did not end")
            val mafia = e.alive.count { it.role.isMafia }
            if (e.winner == Winner.TOWN) assertEquals(0, mafia) else assertTrue(mafia >= e.alive.size - mafia)
        }
    }
}
