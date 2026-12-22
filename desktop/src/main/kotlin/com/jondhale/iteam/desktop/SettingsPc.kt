package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Settings like the iPhone (19 Dec 2026): a list of sections on the left, the chosen one on the right.

object PcPrefs {
    fun on(k: String, def: Boolean = true) = Pc.setting(k).let { if (it.isEmpty()) def else it == "1" }
    fun set(k: String, v: Boolean) = Pc.setSetting(k, if (v) "1" else "0")
    val hiddenModules: Set<String> get() = Pc.setting("hiddenModules").split(",").filter { it.isNotBlank() }.toSet()
    fun hide(id: String, hidden: Boolean) = Pc.setSetting("hiddenModules", (if (hidden) hiddenModules + id else hiddenModules - id).joinToString(","))
}

private data class SSec(val id: String, val icon: String, val title: String, val colors: List<Color>)
private val sections = listOf(
    SSec("profile", "👤", "My profile", listOf(Color(0xFF5B86E5), Color(0xFF36D1DC))),
    SSec("look", "🎨", "Appearance & themes", listOf(Color(0xFFEE0979), Color(0xFFFF6A00))),
    SSec("notify", "🔔", "Notifications", listOf(Color(0xFFFF416C), Color(0xFFFF4B2B))),
    SSec("chats", "💬", "Chats", listOf(Color(0xFF11998E), Color(0xFF38EF7D))),
    SSec("privacy", "🔒", "Privacy & security", listOf(Color(0xFF434343), Color(0xFF000000))),
    SSec("people", "👥", "People & blocked", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0))),
    SSec("companies", "🏢", "Companies & schools", listOf(Color(0xFF283C86), Color(0xFF45A247))),
    SSec("modules", "🧩", "Modules", listOf(Color(0xFFF7971E), Color(0xFFFFD200))),
    SSec("storage", "💾", "Storage & backup", listOf(Color(0xFF1D976C), Color(0xFF2F80ED))),
    SSec("ai", "✨", "AI assistant", listOf(Color(0xFF7F00FF), Color(0xFFE100FF))),
    SSec("tools", "🧰", "Email, card & archive", listOf(Color(0xFFFF8008), Color(0xFFFFC837))),
    SSec("help", "❓", "Help & about", listOf(Color(0xFF606C88), Color(0xFF3F4C6B))))

@Composable
fun SettingsHome() {
    var sec by remember { mutableStateOf(ShotStart.sub ?: "profile") }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(Modifier.padding(bottom = 18.dp).enter(0), verticalAlignment = Alignment.CenterVertically) {
                Avatar(Engine.store.myName.ifBlank { "Me" }, 54); Spacer(Modifier.width(12.dp))
                Column { Text(Engine.store.myName.ifBlank { "You" }, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                    Text("iTeam for Windows ${Pc.version}", fontSize = 12.sp, color = Look.soft) } }
            sections.forEachIndexed { i, s -> val src = remember { MutableInteractionSource() }; val on = sec == s.id
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).enterFromLeft(60 + i * 50).clip(RoundedCornerShape(14.dp)).background(if (on) Look.accTint else Color.Transparent)
                    .springy(src).clickable(src, null) { sec = s.id }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(s.colors)), contentAlignment = Alignment.Center) { Text(s.icon, fontSize = 16.sp) }
                    Spacer(Modifier.width(12.dp))
                    Text(s.title, Modifier.weight(1f), fontSize = 15.sp, color = if (on) Look.accText else Look.ink, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    Text("›", color = Look.soft, fontSize = 18.sp)
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        androidx.compose.animation.AnimatedContent(sec, Modifier.weight(1f).fillMaxHeight(), transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(360, easing = Look.springOut)) { it / 12 }) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) }, label = "settings") { id ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 36.dp, vertical = 28.dp)) {
                Title(sections.first { it.id == id }.title); Spacer(Modifier.height(18.dp))
                when (id) {
                    "profile" -> ProfileSec()
                    "look" -> Appearance()
                    "notify" -> NotifySec()
                    "chats" -> ChatsSec()
                    "privacy" -> PrivacySec()
                    "people" -> PeopleSec()
                    "companies" -> CompaniesSec()
                    "modules" -> ModulesSec()
                    "storage" -> { StorageCard(canMove = false); Spacer(Modifier.height(16.dp)); BackupAndServerCard(); Spacer(Modifier.height(16.dp)); AutoBackupCard(); Spacer(Modifier.height(16.dp)); WebNetworkCard(); Spacer(Modifier.height(16.dp)); Group("Restore from a backup file") { RestoreButton() } }
                    "ai" -> { AiCard(); Spacer(Modifier.height(16.dp)); AutopilotCardPc() }
                    "tools" -> ToolsSec()
                    else -> HelpSec()
                }
            }
        }
    }
}

@Composable
internal fun Group(title: String, hint: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).enter(40).clip(RoundedCornerShape(20.dp)).background(Look.t.card).padding(22.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink)
        if (hint.isNotEmpty()) Text(hint, fontSize = 13.sp, color = Look.soft, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp)); content()
    }
}

@Composable
private fun Toggle(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 15.sp, color = Look.ink, fontWeight = FontWeight.Medium); if (sub.isNotEmpty()) Text(sub, fontSize = 12.5.sp, color = Look.soft) }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Look.acc))
    }
}

@Composable
private fun PcToggle(key: String, title: String, sub: String, def: Boolean = true) {
    var v by remember { mutableStateOf(PcPrefs.on(key, def)) }
    Toggle(title, sub, v) { v = it; PcPrefs.set(key, it) }
}

@Composable
private fun ProfileSec() {
    var name by remember { mutableStateOf(Engine.store.myName) }
    Group("Your name", "People see this name in chats, tasks and every module.") {
        Row(verticalAlignment = Alignment.Bottom) {
            Field(name, { name = it }, "Your name", Modifier.weight(1f), label = "Name"); Spacer(Modifier.width(12.dp))
            Btn("Save", enabled = name.isNotBlank() && name.trim() != Engine.store.myName) { val n = name.trim(); bg { Engine.sync.rename(n) }; Toast.show("Name saved") } }
    }
    Group("Your iTeam ID", "Share it so people can add you.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Engine.store.me, Modifier.weight(1f), fontSize = 14.sp, color = Look.ink)
            SoftBtn("Copy") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(Engine.store.me), null); Toast.show("ID copied") } }
    }
    InviteGroup()
    LinkSettingsGroup()
    Group("Recovery PIN", "Lets you get your chats back on a new phone or PC.") {
        var set by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) { set = runCatching { Engine.sync.recoveryPinSet() }.getOrNull() }
        Text(when (set) { true -> "✅ Set — your keys are backed up."; false -> "⚠ Not set yet — set it on your phone: Settings → Backup."; else -> "Checking…" }, fontSize = 14.sp, color = Look.ink)
    }
    SignOutGroup()
}

/** Sign out of this PC (21 Dec 2026), so someone else can sign in here. The account stays; this PC's copy is erased. */
@Composable
private fun SignOutGroup() {
    var ask by remember { mutableStateOf(false) }
    var pinSet by remember { mutableStateOf<Boolean?>(null) }
    var typed by remember { mutableStateOf("") }
    Group("Sign out of this PC", "So someone else can sign in here. Your account, chats and records stay on your phone and other devices.") {
        SoftBtn("Sign out…", color = Look.redText) { ask = true; typed = ""; bg { pinSet = runCatching { Engine.sync.recoveryPinSet() }.getOrNull() } }
    }
    if (ask) Sheet("Sign out of this PC?", { ask = false }, 520) {
        Text("Everything iTeam keeps on this PC is erased: chats, records, files and this PC's key. Your account is not deleted. Sign in again any time with the same Google account or by linking your phone.", color = Look.ink, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Text(when (pinSet) {
            true -> "✅ Your Recovery PIN is set, so your key comes back when you sign in again."
            false -> "⚠ Your Recovery PIN is not set. Messages that only this PC has can't be opened after you sign in again. Set the PIN on your phone first (Settings → Backup), or save a backup (Storage & backup)."
            else -> "Checking your Recovery PIN…" }, color = if (pinSet == false) Look.redText else Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Field(typed, { typed = it }, "", Modifier.fillMaxWidth(), label = "Type SIGN OUT to confirm")
        ButtonBar {
            SoftBtn("Cancel") { ask = false }
            Btn("Sign out and erase this PC", enabled = typed.trim().equals("SIGN OUT", ignoreCase = true)) {
                ask = false
                bg { Engine.stop(); runCatching { PcAutoBackup.off() }; runCatching { Engine.store.wipe() }; Pc.eraseData(); Pc.restart() }
            }
        }
    }
}

@Composable
private fun NotifySec() {
    Group("Windows notifications", "Shown at the bottom right when iTeam is open but not in front.") {
        PcToggle("notify.messages", "New messages", "Who sent it and the first words")
        PcToggle("notify.preview", "Show message text", "Turn off to show only who sent it")
        PcToggle("notify.tasks", "Task reminders", "When a task you're on is due, and CRM follow-ups that have come")
        PcToggle("notify.meds", "Medicine times", "For the iLife Care people and pets you added, while iTeam is open on this PC")
        ButtonBar { SoftBtn("Send a test notification") { Engine.notify("iTeam", "This is how new messages appear on this PC."); Toast.show("Sent — look at the bottom right of the screen") } }
    }
    Group("Your phone", "Messages you send from this PC now also reach your own phone (quietly — no notification for your own message). Other people's phones get a notification at once.") {}
}

@Composable
private fun ChatsSec() {
    Group("Typing") {
        PcToggle("chat.enterSends", "Enter sends the message", "Shift + Enter makes a new line. Turn off to send with Ctrl + Enter")
    }
    Group("Chat look", "Chat background and bubbles are under Appearance & themes.") { }
}

@Composable
private fun PrivacySec() {
    var photoContacts by remember { mutableStateOf(Engine.store.prefBool("photoContactsOnly", true)) }
    Group("Profile photo") { Toggle("Only people I chat with see my photo", "Off: everyone on iTeam sees it", photoContacts) { photoContacts = it; Engine.store.setPref("photoContactsOnly", it) } }
    Group("Encryption", "Every chat, task and record is end-to-end encrypted. The server only passes sealed envelopes along.") { }
}

@Composable
private fun PeopleSec() {
    val tick by Engine.tick
    val contacts = remember(tick) { synchronized(Engine.store) { Engine.store.contacts.values.toList() }.sortedBy { it.name.lowercase() } }
    val blocked = remember(tick) { Engine.store.prefList("blocked", emptyList()) }
    var q by remember { mutableStateOf("") }
    var reporting by remember { mutableStateOf<com.jondhale.iteam.Contact?>(null) }
    Group("Blocked (${blocked.size})", "They can't message you; they aren't told.") {
        if (blocked.isEmpty()) Text("Nobody blocked.", color = Look.soft, fontSize = 14.sp)
        blocked.forEach { u -> Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(Engine.store.name(u), 36); Spacer(Modifier.width(10.dp)); Text(Engine.store.name(u), Modifier.weight(1f), color = Look.ink, fontSize = 14.sp)
            SoftBtn("Unblock") { Engine.store.setPref("blocked", blocked - u); Engine.tick.intValue++; Toast.show("Unblocked") } } }
    }
    Group("Contacts (${contacts.size})") {
        Field(q, { q = it }, "🔍  Search", Modifier.fillMaxWidth().padding(bottom = 10.dp))
        contacts.filter { q.isBlank() || it.name.contains(q, true) }.take(200).forEachIndexed { i, c -> Row(Modifier.padding(vertical = 4.dp).enter(minOf(i, 12) * 25), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.name, 36); Spacer(Modifier.width(10.dp)); Text(c.name, Modifier.weight(1f), color = Look.ink, fontSize = 14.sp)
            if (c.userID !in blocked) { SoftBtn("Report") { reporting = c }; Spacer(Modifier.width(6.dp))
                SoftBtn("Block", color = Look.redText) { Engine.store.setPref("blocked", blocked + c.userID); Engine.tick.intValue++; Toast.show("Blocked ${c.name}") } } } }
    }
    reporting?.let { c -> ReportSheet(c.userID, c.name) { reporting = null } }
}

@Composable
private fun CompaniesSec() {
    val tick by Engine.tick
    val cos = remember(tick) { Engine.store.attList().filter { it.ak == "company" && !it.deleted } }
    var setup by remember { mutableStateOf<Rec?>(null) }; var schools by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<String?>(null) }
    Group("Your companies (${cos.size})", "Made in Attendance; used by every module. Turn any of them into a school or institute.") {
        cos.forEachIndexed { i, c -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).enter(i * 30).clip(RoundedCornerShape(14.dp)).background(Look.accTint.copy(alpha = 0.4f)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (SchoolSetup.of(c.d) != null) "🏫" else "🏢", fontSize = 20.sp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(c.d.optString("name"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Look.ink)
                Text(if (c.d.optString("ownerID") == Engine.store.me) "Owner" else if (isStaff(c.d, Engine.store.me)) "Admin" else "Member", fontSize = 12.sp, color = Look.soft) }
            SoftBtn("Profile") { profile = c.id }; Spacer(Modifier.width(8.dp))
            if (Engine.sync.schoolIsAdmin(c.id)) SoftBtn(if (SchoolSetup.of(c.d) != null) "School set-up" else "Make it a school") { setup = c } } }
        ButtonBar { Btn("🏫 Schools & institutes") { schools = true } }
    }
    setup?.let { c -> SchoolSetupSheet(c, c.d.optString("name")) { setup = null } }
    if (schools) InstitutesSheet { schools = false }
    profile?.let { CompanyProfileSheet(it) { profile = null } }
}

@Composable
private fun ToolsSec() {
    var card by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf(false) }
    EmailDraftsGroup()
    Group("My business card", "Your details and the iTeam QR that adds you, as a picture to share.") { ButtonBar { Btn("🪪 Open my business card") { card = true } } }
    Group("Archive finished work", "Puts the files of finished matters and records into one ZIP you keep, then frees their space on this PC.") { ButtonBar { Btn("🗄 Archive finished work") { archive = true } } }
    if (card) BusinessCardSheet { card = false }
    if (archive) ArchiveSheet { archive = false }
}

@Composable
private fun ModulesSec() {
    var hidden by remember { mutableStateOf(PcPrefs.hiddenModules) }
    val all = listOf("sales" to "Sales & enquiries", "work" to "Meetings, polls & approvals", "build" to "Construction", "society" to "Society & apartments", "gym" to "Gym & Training",
        "life" to "Events, Views & iLife Care", "survey" to "Survey & Family Safety", "rooms" to "Rooms & Games", "personal" to "My Day, Wallet & Mindfulness") + BizSpecs.all.filter { it.module != "legal" }.map { it.module to it.title }
    Group("Show on the Modules screen", "Hiding a module never deletes its data.") {
        all.forEach { (id, t) -> Toggle(t, "", id !in hidden) { on -> PcPrefs.hide(id, !on); hidden = PcPrefs.hiddenModules } }
    }
}

@Composable
private fun HelpSec() {
    Group("iTeam for Windows", "Version ${Pc.version} · ${Pc.os}") {
        ButtonBar {
            SoftBtn("Website") { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://iteamchat.in")) } }
            SoftBtn("Download the latest") { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://github.com/deven86/iTeam/releases/download/windows-latest/iTeam-Windows.exe")) } }
            SoftBtn("Refresh now") { Engine.refreshNow(); Toast.show("Checking for new messages…") }
            Btn("📖 How to use iTeam (guide)") { openGuide() }
        }
    }
    GrievancesGroup()
    Group("Good to know") {
        listOf("Everything you do here also shows on your iPhone and Android, and the other way round.",
            "Every module is free on the PC.")
            .forEach { Text("•  $it", fontSize = 14.sp, color = Look.ink, modifier = Modifier.padding(vertical = 3.dp)) }
    }
}
