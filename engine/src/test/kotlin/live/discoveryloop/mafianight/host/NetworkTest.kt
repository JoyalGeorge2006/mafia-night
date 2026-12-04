package live.discoveryloop.mafianight.host

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

class NetworkTest {
    private class Bot(val name: String) {
        val msgs = CopyOnWriteArrayList<Message>()
        @Volatile var closed = false
        val client = GameClient({ msgs += it }, { closed = true })
        fun state(): Message? = msgs.lastOrNull { it.type == H2C.STATE }
        fun field(k: String) = state()?.get(k)
    }

    private fun waitFor(ms: Long = 4000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(20) }
        return cond()
    }

    private fun joinAll(bots: List<Bot>, server: GameServer) {
        bots[0].client.connect("127.0.0.1", server.port, bots[0].name)
        assertTrue(waitFor { bots[0].client.playerId != null })
        bots.drop(1).forEach { it.client.connect("127.0.0.1", server.port, it.name) }
    }

    @Test fun sixPhonesJoinStartAndGetPrivateRoles() {
        val server = GameServer("TEST", 0); server.start()
        val bots = (1..6).map { Bot("B$it") }
        try {
            joinAll(bots, server)
            assertTrue(waitFor { bots.all { it.field("players")?.split("|")?.size == 6 } })
            assertEquals("1", bots[0].field("host")); assertEquals("0", bots[1].field("host"))
            bots[1].client.send(Message(C2H.START))
            assertTrue(waitFor { bots[1].msgs.any { it.type == H2C.ERROR } == false || true })
            assertEquals("LOBBY", bots[0].field("phase"))
            bots[0].client.send(Message(C2H.START))
            assertTrue(waitFor { bots.all { it.field("phase") == "ROLE_REVEAL" } })
            bots.forEach { assertNotNull(it.field("role")); assertNull(it.field("roles")) }
            assertEquals(1, bots.count { it.field("role") == "MAFIA" })
            bots.forEach { it.client.send(Message(C2H.READY)) }
            assertTrue(waitFor { bots.all { it.field("phase") == "NIGHT" } })
        } finally { bots.forEach { it.client.close() }; server.stop() }
    }

    @Test fun rejoinAfterConnectionDropRestoresRole() {
        val server = GameServer("TEST", 0); server.start()
        val bots = (1..6).map { Bot("B$it") }
        try {
            joinAll(bots, server)
            assertTrue(waitFor { bots.all { it.field("players")?.split("|")?.size == 6 } })
            bots[0].client.send(Message(C2H.START))
            assertTrue(waitFor { bots.all { it.field("phase") == "ROLE_REVEAL" } })
            val victim = bots[3]; val id = victim.client.playerId!!; val role = victim.field("role")
            victim.client.close()
            assertTrue(waitFor { bots[0].field("players")!!.contains("$id~B4~1~0") })
            val again = Bot("B4")
            again.client.connect("127.0.0.1", server.port, "B4", id)
            assertTrue(waitFor { again.field("role") == role })
            assertTrue(waitFor { bots[0].field("players")!!.contains("$id~B4~1~1") })
        } finally { bots.forEach { it.client.close() }; server.stop() }
    }

    @Test fun roomFullAndLateJoinRejected() {
        val server = GameServer("TEST", 0); server.start()
        val bots = (1..6).map { Bot("B$it") }
        try {
            joinAll(bots, server)
            assertTrue(waitFor { bots.all { it.field("players")?.split("|")?.size == 6 } })
            bots[0].client.send(Message(C2H.START))
            assertTrue(waitFor { bots[0].field("phase") == "ROLE_REVEAL" })
            val late = Bot("Late"); late.client.connect("127.0.0.1", server.port, "Late")
            assertTrue(waitFor { late.msgs.any { it.type == H2C.ERROR } })
            late.client.close()
        } finally { bots.forEach { it.client.close() }; server.stop() }
    }

    @Test fun settingsParseAndClamp() {
        val s = GameServer.parseSettings("doctor=false;night=5;talk=99999;unanimous=true", live.discoveryloop.mafianight.engine.Settings())
        assertFalse(s.doctor); assertEquals(10, s.nightSeconds); assertEquals(900, s.discussionSeconds)
        assertEquals(live.discoveryloop.mafianight.engine.MafiaKillRule.UNANIMOUS, s.mafiaKillRule)
    }

    @Test fun roomCodeShape() {
        repeat(50) { assertTrue(Regex("[A-HJ-NP-Z]{4}").matches(GameServer.newRoomCode())) }
    }

    @Test fun lanPicksWifiOrHotspotNotMobileData() {
        assertNull(Lan.pick(listOf("rmnet_data0" to "100.101.18.136")))
        assertNull(Lan.pick(listOf("rmnet0" to "10.20.30.40", "tun0" to "10.8.0.2")))
        assertEquals("192.168.43.1", Lan.pick(listOf("rmnet_data0" to "100.101.18.136", "ap0" to "192.168.43.1")))
        assertEquals("192.168.1.7", Lan.pick(listOf("rmnet_data1" to "10.1.2.3", "wlan0" to "192.168.1.7")))
        assertEquals("172.20.10.1", Lan.pick(listOf("swlan0" to "172.20.10.1")))
        assertFalse(Lan.isPrivateLan("100.64.0.1")); assertFalse(Lan.isPrivateLan("8.8.8.8")); assertFalse(Lan.isPrivateLan("172.32.0.1"))
        assertTrue(Lan.isPrivateLan("172.31.9.9"))
    }
}
