package live.discoveryloop.mafianight.app

import android.graphics.Bitmap
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** Runs the real MainActivity on an emulator, feeds it fixed states, and saves a PNG of each screen. */
class ScreenshotTest {
    @get:org.junit.Rule
    val grant: androidx.test.rule.GrantPermissionRule = androidx.test.rule.GrantPermissionRule.grant(
        "android.permission.POST_NOTIFICATIONS", "android.permission.NEARBY_WIFI_DEVICES", "android.permission.CAMERA")

    private val names = listOf("Joyal", "Anu", "Ravi", "Mia", "Sam", "Neha", "Kiran")
    private fun players(dead: Set<String> = emptySet()) = names.map { PlayerRow(it.lowercase(), it, it.lowercase() !in dead, true) }

    private fun shot(name: String) {
        Thread.sleep(900)
        val inst = InstrumentationRegistry.getInstrumentation()
        val bmp = inst.uiAutomation.takeScreenshot()
        val dir = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun capture() {
        val base = Ui(room = "KQTV", you = "joyal", isHost = true, players = players(), minPlayers = 6, mafiaCount = 2)
        val steps = listOf(
            Triple("01-home", Screen.HOME, base),
            Triple("02-join", Screen.JOIN, base),
            Triple("03-lobby", Screen.GAME, base.copy(phase = "LOBBY")),
            Triple("04-role", Screen.GAME, base.copy(phase = "ROLE_REVEAL", role = "DETECTIVE", deadline = System.currentTimeMillis() + 24000)),
            Triple("05-night-detective", Screen.GAME, base.copy(phase = "NIGHT", night = 2, role = "DETECTIVE", action = "CHECK", narration = "Night falls. Close your eyes. Mafia, choose your target.", deadline = System.currentTimeMillis() + 18000)),
            Triple("06-night-mafia", Screen.GAME, base.copy(phase = "NIGHT", night = 2, role = "MAFIA", action = "KILL", mates = listOf("kiran"), picks = mapOf("kiran" to "anu"), narration = "Night falls. Close your eyes. Mafia, choose your target.", deadline = System.currentTimeMillis() + 12000)),
            Triple("07-morning", Screen.GAME, base.copy(phase = "MORNING", players = players(setOf("anu")), narration = "Anu was killed in the night. They were Doctor.", detective = "Ravi" to false, deadline = System.currentTimeMillis() + 5000)),
            Triple("08-day", Screen.GAME, base.copy(phase = "DAY", players = players(setOf("anu")), narration = "Day 2. Discuss, then vote.", deadline = System.currentTimeMillis() + 161000)),
            Triple("09-vote", Screen.GAME, base.copy(phase = "VOTE", players = players(setOf("anu")), narration = "Vote for who to remove.", votesCast = 4, votesExpected = 6, deadline = System.currentTimeMillis() + 21000)),
            Triple("10-end", Screen.GAME, base.copy(phase = "ENDED", winner = "TOWN", narration = "All mafia are out.", roles = mapOf("joyal" to "TOWN", "anu" to "DOCTOR", "ravi" to "DETECTIVE", "mia" to "MAFIA", "sam" to "MAFIA", "neha" to "TOWN", "kiran" to "TOWN"))),
        )
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            for ((name, screen, ui) in steps) {
                sc.onActivity { a ->
                    ViewModelProvider(a)[GameViewModel::class.java].showDemo(screen, ui, listOf("Kiran: go for Anu"), "192.168.43.1:47321")
                }
                shot(name)
            }
        }
    }
}
