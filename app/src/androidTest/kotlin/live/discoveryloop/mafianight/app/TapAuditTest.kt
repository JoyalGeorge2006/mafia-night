package live.discoveryloop.mafianight.app

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Taps every button, row, switch and stepper in the real app on an emulator, against a real host on this device
 * with fake players. Each tap asserts that something changed. Also saves real screenshots of the key screens.
 */
@RunWith(AndroidJUnit4::class)
class TapAuditTest {
    private val grant = GrantPermissionRule.grant(
        "android.permission.POST_NOTIFICATIONS", "android.permission.NEARBY_WIFI_DEVICES", "android.permission.CAMERA")
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(grant).around(compose)
    private val rule get() = compose

    @After fun cleanup() {
        compose.activity.runOnUiThread { ViewModelProvider(compose.activity)[GameViewModel::class.java].leave() }
    }

    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(700)
        val inst = InstrumentationRegistry.getInstrumentation()
        val bmp = inst.uiAutomation.takeScreenshot()
        val dir = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun scrollTo(n: SemanticsNodeInteraction) { runCatching { n.performScrollTo() } }
    private fun tapText(t: String) { val n = rule.onNodeWithText(t); scrollTo(n); n.performClick() }
    private fun tapTag(t: String) { val n = rule.onNodeWithTag(t); scrollTo(n); n.performClick() }
    private fun has(t: String, sub: Boolean = false) = rule.onAllNodesWithText(t, substring = sub).fetchSemanticsNodes().isNotEmpty()
    private fun waitText(t: String, ms: Long = 15000, sub: Boolean = false) = rule.waitUntil(ms) { has(t, sub) }
    private fun valueOf(tag: String): String = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    private fun toggleOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)

    private fun stepOnce(tag: String, dir: String) {
        val before = valueOf("step:$tag:value")
        tapTag("step:$tag:$dir")
        rule.waitUntil(8000) { valueOf("step:$tag:value") != before }
    }

    @Test fun tapEverything() {
        // Home
        tapText("How to play"); waitText("Hide how to play"); check(has("Goal")) { "how to play text not shown" }
        tapText("Hide how to play"); waitText("How to play")
        tapText("Join room"); waitText("Join by address")
        tapText("Join by address"); waitText("Type your name first")           // tap with no name explains itself
        tapText("Back"); waitText("Create room")
        tapText("Create room"); waitText("Open room")
        tapText("Open room"); waitText("Type your name first")
        tapTag("nameField"); rule.onNodeWithTag("nameField").performTextInput("Joyal")
        tapText("Open room")
        waitText("Leave room", 20000)
        shot("20-lobby-collapsed")

        // Lobby: players, QR / network card, test mode
        check(has("1 player.", true)) { "grammar: expected '1 player.'" }
        if (has("Show QR code to join")) { tapText("Show QR code to join"); waitText("Hide QR code"); shot("21-lobby-qr"); tapText("Hide QR code"); waitText("Show QR code to join") }
        else { check(has("No Wi-Fi or hotspot")); tapText("Check again") }
        repeat(6) { stepOnce("bots", "plus") }
        waitText("7 players.", 8000, true)
        tapText("Game settings")   // open settings
        waitText("Players and roles")
        shot("22-lobby-settings-open")

        // Every switch flips and flips back
        for (label in listOf("Doctor", "Detective", "Detective can check on night 1", "Mafia must agree (unanimous)", "Show role when someone dies")) {
            val tag = "toggle:$label"
            val before = toggleOf(tag)
            tapTag(tag); rule.waitUntil(8000) { toggleOf(tag) != before }
            tapTag(tag); rule.waitUntil(8000) { toggleOf(tag) == before }
        }
        // Steppers
        stepOnce("mafia", "plus"); check(valueOf("step:mafia:value") == "2") { "mafia plus: ${valueOf("step:mafia:value")}" }
        tapText("Back to auto"); rule.waitUntil(8000) { valueOf("step:mafia:value").startsWith("Auto") }
        stepOnce("min", "minus"); stepOnce("min", "minus"); check(valueOf("step:min:value") == "4") { "min: ${valueOf("step:min:value")}" }
        repeat(3) { stepOnce("night", "minus") }; check(valueOf("step:night:value") == "10")
        repeat(5) { stepOnce("talk", "minus") }; check(valueOf("step:talk:value") == "30")
        repeat(4) { stepOnce("vote", "minus") }; check(valueOf("step:vote:value") == "10")
        // Back to 4 players: remove three fake players with the row Remove buttons
        repeat(3) {
            val before = rule.onAllNodesWithText("Remove").fetchSemanticsNodes().size
            val n = rule.onAllNodesWithText("Remove")[0]; scrollTo(n); n.performClick()
            rule.waitUntil(8000) { rule.onAllNodesWithText("Remove").fetchSemanticsNodes().size == before - 1 }
        }
        waitText("4 players.", 8000, true)
        tapText("Game settings"); rule.waitUntil(5000) { !has("Players and roles") }   // collapses again
        shot("23-lobby-4-players")

        // Start and play the first rounds
        waitText("Start game"); tapText("Start game")
        waitText("Your role", 10000)
        val card = rule.onNodeWithText("Hold to reveal")
        card.performTouchInput { down(center) }
        rule.waitUntil(5000) { has("Detective") || has("Doctor") || has("Mafia") || has("Townsperson") }
        shot("24-role-held")
        card.performTouchInput { up() }
        tapText("I've seen my role")
        waitText("Night 1", 15000, true); shot("25-night-1")
        waitText("Morning", 40000); tapText("Continue")
        waitText("Skip to vote", 15000); shot("26-day"); tapText("Skip to vote")
        waitText("Abstain", 15000); shot("27-vote")
        // Fake players have already voted, so the host's vote ends the round at once: accept either screen.
        tapText("Abstain"); rule.waitUntil(8000) { has("Abstaining", true) || has("Vote result") }
        val names = listOf("Anu", "Ravi", "Mia")
        waitText("Vote result", 20000); tapText("Continue")
        // next night or end screen
        rule.waitUntil(20000) { has("Night 2", true) || has("Back to home") }
        if (has("Night 2", true)) {
            shot("28-night-2")
            val c = names.firstOrNull { has(it) }
            if (c != null && !has("You are out")) { tapText(c); waitText("\u2713", 5000) }
            compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            waitText("Create room", 10000)
        } else { shot("29-end"); tapText("Back to home"); waitText("Create room", 10000) }
    }
}
