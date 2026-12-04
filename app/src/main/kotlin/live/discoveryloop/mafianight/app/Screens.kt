package live.discoveryloop.mafianight.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle


/** No profile picture: a blue gradient with film grain. Random per player, but seeded by the name so it is the same on every screen and phone. */
@Composable
fun Avatar(name: String, size: Int = 40, dim: Boolean = false) {
    val seed = name.lowercase().hashCode()
    val rnd = remember(seed) { java.util.Random(seed.toLong()) }
    val hueA = remember(seed) { 200f + java.util.Random(seed.toLong()).nextInt(45) }
    val hueB = remember(seed) { 215f + java.util.Random(seed.toLong() * 31).nextInt(40) }
    val angle = remember(seed) { java.util.Random(seed.toLong() * 17).nextInt(4) }
    val grain = remember(seed) { val r = java.util.Random(seed.toLong() * 7); List(160) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    val c1 = androidx.compose.ui.graphics.Color.hsv(hueA, 0.55f, 0.95f)
    val c2 = androidx.compose.ui.graphics.Color.hsv(hueB, 0.85f, 0.55f)
    Box(Modifier.size(size.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width; val h = this.size.height
            val (st, en) = when (angle) {
                0 -> androidx.compose.ui.geometry.Offset(0f, 0f) to androidx.compose.ui.geometry.Offset(w, h)
                1 -> androidx.compose.ui.geometry.Offset(w, 0f) to androidx.compose.ui.geometry.Offset(0f, h)
                2 -> androidx.compose.ui.geometry.Offset(0f, h) to androidx.compose.ui.geometry.Offset(w, 0f)
                else -> androidx.compose.ui.geometry.Offset(w / 2, 0f) to androidx.compose.ui.geometry.Offset(w / 2, h)
            }
            drawRect(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c1, c2), st, en), alpha = if (dim) 0.45f else 1f)
            grain.forEach { (x, y, t) ->
                drawCircle(if (t > 0.5f) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.18f),
                    radius = 0.6f * density, center = androidx.compose.ui.geometry.Offset(x * w, y * h))
            }
        }
        Text(name.take(1).uppercase(), color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (dim) 0.6f else 1f), fontWeight = FontWeight.SemiBold, fontSize = (size * 0.42).sp)
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (danger) Danger else MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().height(56.dp)
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SoftButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) { Text(text, fontSize = 16.sp) }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp),
        content = content
    )
}

@Composable
fun Title(text: String, sub: String? = null) {
    Text(text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
    if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
}

@Composable
fun Countdown(deadline: Long, label: String = "") {
    var left by remember(deadline) { mutableStateOf(((deadline - System.currentTimeMillis()) / 1000).coerceAtLeast(0)) }
    LaunchedEffect(deadline) { while (true) { left = ((deadline - System.currentTimeMillis()) / 1000).coerceAtLeast(0); delay(250) } }
    if (deadline > 0) {
        val m = left / 60; val s = left % 60
        Text((if (label.isNotEmpty()) "$label  " else "") + "%d:%02d".format(m, s), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Page(scroll: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content
        )
    }
}

// ---- home / create / join ------------------------------------------------

@Composable
fun HomeScreen(vm: GameViewModel, error: String?) {
    Page(scroll = true) {
        Spacer(Modifier.height(40.dp))
        Title("Mafia Night", "Offline party game for your group. No internet needed.")
        Spacer(Modifier.height(24.dp))
        BigButton("Create room") { vm.go(Screen.CREATE) }
        SoftButton("Join room") { vm.go(Screen.JOIN) }
        var how by remember { mutableStateOf(false) }
        SoftButton(if (how) "Hide how to play" else "How to play") { how = !how }
        if (how) HowToPlay()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun HowToPlay() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val cards = listOf(
            "Goal" to "Town wins by finding every mafia. Mafia win when they equal the number of everyone else.",
            "Night" to "Everyone closes eyes (or just looks at their phone). Mafia pick a victim. The doctor protects someone. The detective checks someone.",
            "Day" to "Someone may be dead. Everyone talks out loud, then votes on their phone. Most votes is out. A tie means one re-vote.",
            "Roles" to "Mafia, Doctor, Detective, Townsperson. Everyone gets a random role, the host too.",
            "Setup" to "One phone creates the room. Turn on its hotspot (or use the same WiFi). Others join. 4 to 15 players (6 by default; the host can change it)."
        )
        cards.forEach { (t, b) -> Card { Text(t, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text(b, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

@Composable
fun CreateScreen(vm: GameViewModel, error: String?) {
    var name by remember { mutableStateOf(vm.name) }
    var needName by remember { mutableStateOf(false) }
    Page(scroll = true) {
        Title("Create room", "You will be the host and also play.")
        OutlinedTextField(name, { name = it.take(16); needName = false }, label = { Text("Your name") }, singleLine = true,
            isError = needName, supportingText = if (needName) ({ Text("Type your name first") }) else null,
            modifier = Modifier.fillMaxWidth().testTag("nameField"), shape = RoundedCornerShape(12.dp))
        Card {
            Text("Before you open the room", fontWeight = FontWeight.Bold)
            Text("Turn on your phone's hotspot, or connect everyone to the same WiFi. The game works without internet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        BigButton("Open room") { if (name.isBlank()) needName = true else { focus.clearFocus(); kb?.hide(); vm.createRoom(name.trim()) } }
        SoftButton("Back") { vm.go(Screen.HOME) }
    }
}

@Composable
fun JoinScreen(vm: GameViewModel, rooms: List<RoomFound>, error: String?) {
    var name by remember { mutableStateOf(vm.name) }
    var ip by remember { mutableStateOf("") }
    var needName by remember { mutableStateOf(false) }
    var lan by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { lan = vm.localIp() != null; delay(3000) } }
    Page(scroll = true) {
        Title("Join room", "Same WiFi or the host's hotspot.")
        if (!lan) Card {
            Text("Not on Wi-Fi", fontWeight = FontWeight.Bold, color = Danger)
            Text("This phone has no Wi-Fi or hotspot connection, so it cannot find the host. Connect to the host's Wi-Fi or hotspot first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(name, { name = it.take(16); needName = false }, label = { Text("Your name") }, singleLine = true,
            isError = needName, supportingText = if (needName) ({ Text("Type your name first") }) else null,
            modifier = Modifier.fillMaxWidth().testTag("nameField"), shape = RoundedCornerShape(12.dp))
        Text("Rooms nearby", fontWeight = FontWeight.Bold)
        if (rooms.isEmpty()) Text("Looking for rooms...", color = MaterialTheme.colorScheme.onSurfaceVariant)
        rooms.forEach { r ->
            Card(Modifier.clickable { if (name.isBlank()) needName = true else vm.join(name.trim(), r.host, r.port) }) {
                Text("Room ${r.name}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("Tap to join", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val scan = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
            val hp = r.contents?.let { parseJoinPayload(it) }
            if (hp != null && name.isNotBlank()) vm.join(name.trim(), hp.first, hp.second)
        }
        SoftButton("Scan host's QR code") {
            if (name.isBlank()) needName = true
            else scan.launch(com.journeyapps.barcodescanner.ScanOptions().setBeepEnabled(false).setOrientationLocked(true).setPrompt("Scan the QR code on the host's phone"))
        }
        Text("Not showing up? Enter the host address", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(ip, { ip = it.trim() }, label = { Text("Host address, e.g. 192.168.43.1") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ipField"), shape = RoundedCornerShape(12.dp))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        SoftButton("Join by address") {
            if (name.isBlank()) needName = true
            else if (ip.isNotBlank()) {
                val host = ip.substringBefore(':'); val port = ip.substringAfter(':', "47321").toIntOrNull() ?: 47321
                vm.join(name.trim(), host, port)
            }
        }
        SoftButton("Back") { vm.go(Screen.HOME) }
    }
}

// ---- lobby ------------------------------------------------------------------

@Composable
fun LobbyScreen(vm: GameViewModel, ui: Ui, hostInfo: String, error: String?) {
    val netOk by vm.netOk.collectAsStateWithLifecycle()
    val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus(); kb?.hide() } // the name field's keyboard must not cover the lobby
    var showSettings by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    if (ui.isHost) LaunchedEffect(Unit) { while (true) { vm.refreshNetwork(); delay(4000) } }
    Page {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Room ${ui.room}", if (ui.isHost) "Share this code. Others tap Join room." else "Waiting for the host to start.")
            if (ui.isHost) {
                if (!netOk || hostInfo.isEmpty()) Card(Modifier.testTag("netWarning")) {
                    Text("No Wi-Fi or hotspot", fontWeight = FontWeight.Bold, color = Danger)
                    Text("This phone looks like it is on mobile data only, so nobody can join. Turn on your hotspot or connect to Wi-Fi, then tap Check again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    SoftButton("Check again") { vm.refreshNetwork() }
                } else {
                    Text("Host address: $hostInfo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SoftButton(if (showQr) "Hide QR code" else "Show QR code to join") { showQr = !showQr }
                    if (showQr) androidx.compose.foundation.Image(qrBitmap(joinPayload(hostInfo, ui.room)), "Join QR code",
                        Modifier.size(200.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp)))
                }
            }
            val n = ui.players.size
            Text("$n player${if (n == 1) "" else "s"}. Need ${ui.minPlayers} to start. Mafia: ${ui.mafiaCount}", fontWeight = FontWeight.SemiBold)
            ui.players.forEach { p ->
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.name)
                        Column(Modifier.weight(1f)) {
                            Text(p.name + if (p.id == ui.you) " (you)" else "", fontWeight = FontWeight.SemiBold)
                            if (p.id.startsWith("b")) Text("fake player", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            else if (!p.online) Text("offline", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        if (ui.isHost && p.id != ui.you) TextButton(onClick = { vm.kick(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
                    }
                }
            }
            if (ui.isHost) {
                Card {
                    Text("Test mode", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Add fake players to try a full game on this phone alone. They pick and vote by themselves.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    StepRow("Fake players", ui.bots, 0, 14, 1, "bots") { vm.setBots(it) }
                }
                Card(Modifier.clickable { showSettings = !showSettings }.testTag("settingsToggle")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Game settings", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(if (showSettings) "Hide" else "Edit", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (showSettings) SettingsPanel(ui) { vm.sendSettings(it) }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (ui.isHost) {
            val need = ui.minPlayers - ui.players.size
            BigButton(if (need > 0) "Need $need more player${if (need == 1) "" else "s"}" else "Start game", enabled = need <= 0) { vm.start() }
        }
        SoftButton("Leave room") { vm.leave() }
    }
}

@Composable
fun SettingsPanel(ui: Ui, onChange: (String) -> Unit) {
    val s = ui.settings
    fun b(k: String, d: Boolean) = s[k]?.toBooleanStrictOrNull() ?: d
    fun i(k: String, d: Int) = s[k]?.toIntOrNull() ?: d
    fun push(vararg over: Pair<String, String>) {
        val m = LinkedHashMap(s); over.forEach { m[it.first] = it.second }
        onChange(m.entries.joinToString(";") { it.key + "=" + it.value })
    }
    val maxMafia = ((maxOf(ui.players.size, i("min", ui.minPlayers)) - 1) / 2).coerceIn(1, 7)
    val mafiaSet = i("mafia", 0)
    Card {
        Text("Players and roles", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        StepRow("Players needed to start", i("min", ui.minPlayers), 4, 15, 1, "min", "Lowest is 4. The host can start once this many have joined.") { push("min" to it.toString()) }
        StepRow("Mafia", if (mafiaSet == 0) ui.mafiaCount else mafiaSet, 1, maxMafia, 1, "mafia",
            if (mafiaSet == 0) "Auto: 1 mafia up to 7 players, 2 up to 11, 3 above. Tap + or - to set your own." else "Set by you. Always fewer than half the players.",
            valueText = if (mafiaSet == 0) "Auto ${ui.mafiaCount}" else "$mafiaSet") { push("mafia" to it.toString()) }
        if (mafiaSet != 0) TextButton(onClick = { push("mafia" to "0") }, modifier = Modifier.heightIn(min = 48.dp).testTag("mafiaAuto")) { Text("Back to auto") }
        ToggleRow("Doctor", b("doctor", true), "Protects one person each night. Cannot protect the same person two nights in a row.") { push("doctor" to it.toString()) }
        ToggleRow("Detective", b("detective", true), "Checks one person each night and learns if they are mafia.") { push("detective" to it.toString()) }
        ToggleRow("Detective can check on night 1", b("night1", false), "Off by default. Night 1 has no kills, so a check there gives the detective an early clue.") { push("night1" to it.toString()) }
        ToggleRow("Mafia must agree (unanimous)", b("unanimous", false), "On: all mafia must pick the same person or nobody dies. Off: most votes wins.") { push("unanimous" to it.toString()) }
        ToggleRow("Show role when someone dies", b("reveal", true), "On: everyone sees the role of a player who is killed or voted out.") { push("reveal" to it.toString()) }
        Text("Timers", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
        StepRow("Night length (s)", i("night", 25), 10, 90, 5, "night") { push("night" to it.toString()) }
        StepRow("Discussion (s)", i("talk", 180), 30, 900, 30, "talk") { push("talk" to it.toString()) }
        StepRow("Vote (s)", i("vote", 30), 10, 120, 5, "vote") { push("vote" to it.toString()) }
    }
}

@Composable
fun ToggleRow(label: String, value: Boolean, help: String? = null, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("toggle:$label")
        .toggleable(value = value, role = Role.Switch, onValueChange = onChange)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(
                checked = value, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary, checkedBorderColor = cs.primary,
                    uncheckedThumbColor = cs.onSurfaceVariant, uncheckedTrackColor = cs.surfaceContainerHighest, uncheckedBorderColor = cs.onSurfaceVariant
                )
            )
        }
        if (help != null) Text(help, fontSize = 12.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
fun StepRow(label: String, value: Int, lo: Int, hi: Int, step: Int, tag: String, help: String? = null, valueText: String = "$value", onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            FilledTonalIconButton(onClick = { onChange((value - step).coerceAtLeast(lo)) }, enabled = value > lo, modifier = Modifier.size(44.dp).testTag("step:$tag:minus")) { Text("\u2212", fontSize = 20.sp) }
            Text(valueText, Modifier.widthIn(min = 56.dp).testTag("step:$tag:value"), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            FilledTonalIconButton(onClick = { onChange((value + step).coerceAtMost(hi)) }, enabled = value < hi, modifier = Modifier.size(44.dp).testTag("step:$tag:plus")) { Text("+", fontSize = 20.sp) }
        }
        if (help != null) Text(help, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RoleRevealScreen(vm: GameViewModel, ui: Ui) {
    var shown by remember { mutableStateOf(false) }
    Page {
        Title("Your role", "Press and hold the card. Release to hide it.")
        Box(
            Modifier.fillMaxWidth().weight(1f).testTag("roleCard").clip(RoundedCornerShape(16.dp))
                .background(if (shown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                .pointerInput(Unit) { detectTapGestures(onPress = { shown = true; tryAwaitRelease(); shown = false }) },
            contentAlignment = Alignment.Center
        ) {
            if (!shown) Text("Hold to reveal", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(roleLabel(ui.role), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.height(8.dp))
                Text(roleBlurb(ui.role), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f))
                if (ui.role == "MAFIA") {
                    Spacer(Modifier.height(12.dp))
                    Text(if (ui.mates.isEmpty()) "You are the only mafia." else "Mafia team: " + ui.mates.joinToString { ui.name(it) },
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Countdown(ui.deadline)
        BigButton(if (ui.ready) "Waiting for others" else "I've seen my role", enabled = !ui.ready) { vm.ready() }
        if (ui.isHost) SoftButton("Skip waiting") { vm.skip() }
    }
}

// ---- night ------------------------------------------------------------------

@Composable
fun NightScreen(vm: GameViewModel, ui: Ui, chat: List<String>) {
    var picked by remember(ui.night) { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf("") }
    Page {
        Title("Night ${ui.night}", ui.narration)
        Countdown(ui.deadline)
        if (!ui.alive) {
            Card { Text("You are out. Stay quiet and watch.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else if (ui.night == 1 && ui.action == "NONE") {
            Card { Text(if (ui.role == "MAFIA") "Mafia team: " + ui.mates.joinToString { ui.name(it) }.ifEmpty { "just you" } else "Close your eyes and wait. Nobody dies tonight.") }
        } else {
            val prompt = when (ui.action) {
                "KILL" -> "Choose who to kill"
                "PROTECT" -> "Choose who to protect"
                "CHECK" -> "Choose who to check"
                else -> "Choose someone" // fake grid for roles with no power, looks the same to everyone
            }
            Text(prompt, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            val candidates = ui.alivePlayers.filter { p ->
                when (ui.action) {
                    "KILL" -> p.id !in ui.mates && p.id != ui.you
                    "CHECK" -> p.id != ui.you
                    else -> true
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(candidates) { p ->
                    val blocked = ui.action == "PROTECT" && ui.noProtect == p.id
                    val sel = picked == p.id
                    val teamPicks = ui.picks.filterValues { it == p.id }.keys.map { ui.name(it) }
                    Card(Modifier.clickable(enabled = !blocked) { picked = p.id; vm.pick(p.id) }
                        .then(if (sel) Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(16.dp)) else Modifier)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Avatar(p.name)
                            Column(Modifier.weight(1f)) {
                                Text(p.name + if (p.id == ui.you) " (you)" else "", fontWeight = FontWeight.SemiBold)
                                if (blocked) Text("protected last night", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (teamPicks.isNotEmpty()) Text("chosen by ${teamPicks.joinToString()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (sel) Text("\u2713", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp)
                        }
                    }
                }
            }
            if (ui.role == "MAFIA" && ui.night > 1 && ui.mates.isNotEmpty()) {
                chat.takeLast(3).forEach { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(msg, { msg = it.take(100) }, placeholder = { Text("Mafia chat") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                    TextButton(onClick = { if (msg.isNotBlank()) { vm.sendChat(msg); msg = "" } }) { Text("Send") }
                }
            }
        }
    }
}

// ---- morning / day / vote ------------------------------------------------------

@Composable
fun MorningScreen(vm: GameViewModel, ui: Ui, result: Boolean) {
    Page {
        Title(if (result) "Vote result" else "Morning", ui.narration)
        ui.detective?.let { (n, m) ->
            Card { Text("Detective result", fontWeight = FontWeight.Bold); Text("$n is ${if (m) "MAFIA" else "not mafia"}", fontSize = 20.sp, color = if (m) Danger else successColor()) }
        }
        if (result && ui.tally.isNotEmpty()) {
            Card {
                Text("Votes", fontWeight = FontWeight.Bold)
                ui.tally.entries.sortedByDescending { it.value }.forEach { Text("${ui.name(it.key)}: ${it.value}") }
            }
        }
        Spacer(Modifier.weight(1f))
        Countdown(ui.deadline)
        if (ui.isHost) SoftButton("Continue") { vm.skip() }
        if (!ui.alive) Text("You are out. You can watch.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun DayScreen(vm: GameViewModel, ui: Ui) {
    Page {
        Title(ui.narration, "Talk it out in the room. Voting starts when the timer ends.")
        Countdown(ui.deadline, "Discussion")
        Text("Still in the game", fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.players) { p ->
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.name, dim = !p.alive)
                        Text(p.name + if (p.id == ui.you) " (you)" else "", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        if (!p.alive) Text("out", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (!p.online) Text("offline", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (ui.isHost) SoftButton("Skip to vote") { vm.skip() }
    }
}

@Composable
fun VoteScreen(vm: GameViewModel, ui: Ui) {
    var picked by remember(ui.narration, ui.candidates) { mutableStateOf<String?>(null) }
    var abstain by remember(ui.narration, ui.candidates) { mutableStateOf(false) }
    Page {
        Title("Vote", ui.narration)
        Countdown(ui.deadline)
        Text("${ui.votesCast} of ${ui.votesExpected} voted", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!ui.alive) Card { Text("You are out and cannot vote.") }
        val list = ui.alivePlayers.filter { ui.candidates.isEmpty() || it.id in ui.candidates }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list) { p ->
                val sel = picked == p.id
                Card(Modifier.clickable(enabled = ui.alive) { picked = p.id; abstain = false; vm.vote(p.id) }
                    .then(if (sel) Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(16.dp)) else Modifier)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.name)
                        Text(p.name + if (p.id == ui.you) " (you)" else "", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        if (sel) Text("\u2713", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp)
                    }
                }
            }
        }
        SoftButton(if (abstain) "Abstaining \u2713" else "Abstain", enabled = ui.alive) { picked = null; abstain = true; vm.vote(null) }
    }
}

// ---- end ---------------------------------------------------------------------

@Composable
fun EndScreen(vm: GameViewModel, ui: Ui) {
    Page {
        Title(when (ui.winner) { "TOWN" -> "Town wins"; "MAFIA" -> "Mafia win"; else -> "Game over" }, ui.narration)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ui.roles.isNotEmpty()) {
                item { Text("Everyone's role", fontWeight = FontWeight.Bold) }
                items(ui.players) { p ->
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Avatar(p.name, dim = !p.alive)
                            Text(p.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Text(roleLabel(ui.roles[p.id]), color = if (ui.roles[p.id] == "MAFIA") Danger else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            if (ui.log.isNotEmpty()) {
                item { Spacer(Modifier.height(6.dp)); Text("Timeline", fontWeight = FontWeight.Bold) }
                items(ui.log) { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        BigButton("Back to home") { vm.leave() }
    }
}

@Composable
fun ReconnectBar(error: String?, onRejoin: () -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp), contentAlignment = Alignment.TopCenter) {
        Card(Modifier.clickable { onRejoin() }) {
            Text(error ?: "Disconnected from the host", color = MaterialTheme.colorScheme.error)
            Text("Tap to rejoin", fontWeight = FontWeight.Bold)
        }
    }
}
