package live.discoveryloop.mafianight.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Permissions are asked once, only when the player opens Create or Join, not at launch.
        val askPerms = {
            val prefs = getSharedPreferences("mn", MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("permsAsked", false)) {
                prefs.edit().putBoolean("permsAsked", true).apply()
                perms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.NEARBY_WIFI_DEVICES))
            }
        }

        setContent {
            val screen by vm.screen.collectAsStateWithLifecycle()
            val ui by vm.ui.collectAsStateWithLifecycle()
            val rooms by vm.rooms.collectAsStateWithLifecycle()
            val error by vm.error.collectAsStateWithLifecycle()
            val chat by vm.chat.collectAsStateWithLifecycle()
            val hostInfo by vm.hostInfo.collectAsStateWithLifecycle()
            val connected by vm.connected.collectAsStateWithLifecycle()

            LaunchedEffect(screen) { if (screen == Screen.CREATE || screen == Screen.JOIN) askPerms() }
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            // Leaving the name field: drop focus and force the keyboard down once a game screen is up (retry, the window may attach late).
            LaunchedEffect(screen, ui.phase) {
                if (screen == Screen.GAME) {
                    focus.clearFocus(true)
                    repeat(4) {
                        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                        kotlinx.coroutines.delay(300)
                    }
                }
            }
            val night = screen == Screen.GAME && ui.phase == "NIGHT"
            BackHandler(enabled = screen != Screen.HOME) {
                if (screen == Screen.GAME) vm.leave() else vm.go(Screen.HOME)
            }
            MafiaTheme(forceDark = night) {
                when (screen) {
                    Screen.HOME -> HomeScreen(vm, error)
                    Screen.CREATE -> CreateScreen(vm, error)
                    Screen.JOIN -> JoinScreen(vm, rooms, error)
                    Screen.GAME -> when (ui.phase) {
                        "LOBBY" -> LobbyScreen(vm, ui, hostInfo, error)
                        "ROLE_REVEAL" -> RoleRevealScreen(vm, ui)
                        "NIGHT" -> NightScreen(vm, ui, chat)
                        "MORNING" -> MorningScreen(vm, ui, false)
                        "DAY" -> DayScreen(vm, ui)
                        "VOTE" -> VoteScreen(vm, ui)
                        "VOTE_RESULT" -> MorningScreen(vm, ui, true)
                        "ENDED" -> EndScreen(vm, ui)
                        else -> HomeScreen(vm, error)
                    }
                }
                if (screen == Screen.GAME && !connected && ui.phase != "ENDED") {
                    ReconnectBar(error) { vm.rejoin() }
                }
            }
        }
    }
}
