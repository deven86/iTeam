package com.jondhale.iteam

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// MARK: - Rooms

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomsTab(app: AppState, open: (Page) -> Unit) {
    var discover by remember { mutableStateOf<List<Rooms.Room>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        discover = withContext(Dispatchers.IO) { runCatching { app.rooms.discover() }.getOrElse { Rooms.countryRooms } }
        loading = false
    }
    val mine = remember(app.tick) { app.rooms.joinedRooms() }
    val threads = remember(app.tick) { app.rooms.threads() }
    Scaffold(topBar = { PremiumTopBar(tr("Rooms"), null) { TextButton({ open(Page.CrushPage) }) { Text("💗", fontSize = 22.sp) } } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { Text(tr("Meet people under a room name. Private chats are end-to-end encrypted; real contacts are shared only when both tap Reveal."),
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val blockedPeople = app.rooms.blockedPeople()
            if (blockedPeople.isNotEmpty()) {
                item { Text(tr("Blocked in Rooms"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall) }
                blockedPeople.forEach { (name, ids) ->
                    item(key = "b$name") { ListItem(headlineContent = { Text(name) }, trailingContent = { TextButton({ app.rooms.unblock(ids); app.changed() }) { Text(tr("Unblock")) } }) }
                }
            }
            if (threads.isNotEmpty()) {
                item { Text(tr("Private chats"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall) }
                items(threads, key = { it.first + it.second }) { (room, other) ->
                    val m = app.rooms.member(other)
                    val n = app.rooms.unread(room, other)
                    ListItem(modifier = Modifier.clickable { open(Page.RoomDM(room, other)) },
                        leadingContent = { Avatar(m?.alias ?: "?", 40) },
                        headlineContent = { Text("${m?.alias ?: "Someone"} ${Rooms.symbol(m?.gender ?: "")}") },
                        supportingContent = { Text(app.rooms.joinedRooms().firstOrNull { it.id == room }?.name ?: "") },
                        trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) {
                            val mineR = app.rooms.iRevealed(room, other); val theirsR = app.rooms.theirReveal(room, other) != null
                            when {
                                mineR && theirsR -> Text(tr("Connected"), color = Color(0xFF2E7D32), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                theirsR -> Text(tr("👁 They revealed"), color = Color(0xFFE65100), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                mineR -> Text(tr("You revealed"), style = MaterialTheme.typography.labelSmall)
                            }
                            if (n > 0) { Spacer(Modifier.width(6.dp)); Badge(containerColor = Teal) { Text("$n") } }
                        } })
                }
            }
            if (mine.isNotEmpty()) {
                item { Text(tr("My rooms"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall) }
                items(mine, key = { "m" + it.id }) { r ->
                    ListItem(modifier = Modifier.clickable { open(Page.Room(r)) }, headlineContent = { Text(r.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("as ${app.rooms.persona(r.id)?.optString("alias") ?: ""}") })
                }
            }
            item {
                Text(tr("Discover"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(search, { search = it }, placeholder = { Text(tr("Search rooms")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            }
            items(discover.filter { search.isBlank() || it.name.contains(search, true) }.filter { d -> mine.none { it.id == d.id } }, key = { "d" + it.id }) { r ->
                ListItem(modifier = Modifier.clickable { open(Page.Room(r)) }, headlineContent = { Text(r.name) },
                    supportingContent = { Text(r.about, maxLines = 2) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(app: AppState, room: Rooms.Room, onBack: () -> Unit, open: (Page) -> Unit) {
    val scope = rememberCoroutineScope()
    var msgs by remember { mutableStateOf<List<Rooms.RMsg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf(Rooms.genders[3]) }
    var menu by remember { mutableStateOf(false) }
    val persona = remember(app.tick) { app.rooms.persona(room.id) }
    val list = rememberLazyListState()
    // 18+ and the room rules, agreed to once (26 Dec 2026). A birthday under 18 closes Rooms.
    val year = app.store.pref("birthday.year", "").toIntOrNull()
    val minor = year != null && java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - year < 18
    var agreed by remember { mutableStateOf(app.store.prefBool("rooms.adult", false)) }
    if (minor || !agreed) { RoomRules(app, room.name, minor, onBack) { app.store.setPref("rooms.adult", true); agreed = true }; return }
    var acting by remember { mutableStateOf<Rooms.RMsg?>(null) }
    val shown = remember(msgs, app.tick) { msgs.filter { !app.rooms.isBlocked(it.sndr, it.creator) } }
    acting?.let { m -> RoomSafetyDialog(app, m, room.name) { _ -> acting = null } }
    var askName by remember { mutableStateOf(true) }
    var newAlias by remember { mutableStateOf(persona?.optString("alias") ?: "") }
    if (askName && persona != null) AlertDialog(onDismissRequest = { askName = false }, title = { Text("Enter ${room.name} as") },
        text = { Column {
            OutlinedTextField(newAlias, { newAlias = it.take(30) }, label = { Text(tr("Room name")) }, singleLine = true)
            Text(tr("This is the name others in the room see. Change it any time from the ⋮ menu."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        } },
        confirmButton = { TextButton({ val a = newAlias; askName = false; app.run(scope) { app.rooms.rename(room.id, a) } }, enabled = newAlias.isNotBlank()) { Text(tr("Continue")) } })
    // Older messages loaded with "Load earlier messages" stay above the last 3 days, which refresh every 6 s.
    var older by remember { mutableStateOf<List<Rooms.RMsg>>(emptyList()) }
    var moreOlder by remember { mutableStateOf(true) }
    var loadingOlder by remember { mutableStateOf(false) }
    LaunchedEffect(persona) {
        // 18 Dec: the whole room chat is kept on iTeam's server. Opening a room (new members too) shows the
        // latest messages whatever their age, not only the last 3 days, so a quiet room never looks empty.
        var pages = 0
        while (pages < 3) {
            val first = older.firstOrNull()?.at ?: System.currentTimeMillis()
            val got = withContext(Dispatchers.IO) { runCatching { app.rooms.roomChatBefore(room, first) }.getOrDefault(emptyList()) }
            val ids = older.map { it.id }.toHashSet(); val add = got.filter { it.id !in ids }
            pages++
            if (add.isEmpty()) { moreOlder = false; break }
            older = add + older; msgs = older
            if (older.size >= 60) break
        }
        while (true) {
            val recent = withContext(Dispatchers.IO) { if (Probe.on) Probe.roomSample else runCatching { app.rooms.roomChat(room) }.getOrNull() }
            if (recent != null) { val ids = recent.map { it.id }.toHashSet(); msgs = older.filter { it.id !in ids } + recent }
            delay(6000)
        }
    }
    LaunchedEffect(msgs.lastOrNull()?.id) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(room.name, maxLines = 1) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
            if (persona != null) Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
                    persona?.let { p -> DropdownMenuItem({ Text("Change my room name (now ${p.optString("alias")})") }, { menu = false; newAlias = p.optString("alias"); askName = true }) }
                    DropdownMenuItem({ Text(tr("Leave room")) }, { menu = false; app.run(scope) { app.rooms.leave(room) }; onBack() })
                }
            }
        })
    }, bottomBar = {
        if (persona != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, placeholder = { Text("Message the room as ${persona.optString("alias")}") }, modifier = Modifier.weight(1f), maxLines = 4)
            IconButton({
                val t = text.trim(); if (t.isEmpty()) return@IconButton
                text = ""
                scope.launch {
                    try { withContext(Dispatchers.IO) { app.rooms.sendRoom(room, t) }; msgs = withContext(Dispatchers.IO) { app.rooms.roomChat(room) } }
                    catch (e: Exception) { app.toast = e.message; text = t }
                }
            }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Brand) }
        }
    }) { pad ->
        if (persona == null) {
            Column(Modifier.padding(pad).padding(24.dp)) {
                Text(room.about, style = MaterialTheme.typography.bodyMedium)
                Text(tr("Join with a room name — your real name and number stay hidden."), Modifier.padding(top = 16.dp), fontWeight = FontWeight.Bold)
                OutlinedTextField(alias, { alias = it.take(30) }, label = { Text(tr("Room name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(Modifier.padding(top = 8.dp)) { Rooms.genders.forEach { g -> FilterChip(gender == g, { gender = g }, label = { Text(g) }, modifier = Modifier.padding(end = 4.dp)) } }
                Button({ app.run(scope) { app.rooms.join(room, alias, gender) } }, enabled = alias.isNotBlank(), modifier = Modifier.padding(top = 12.dp)) { Text(tr("Join room")) }
                Text(tr("Be kind. Rooms are moderated — breaking the rules gets an account banned from all rooms."), Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else LazyColumn(state = list, modifier = Modifier.padding(pad).padding(horizontal = 10.dp).fillMaxSize()) {
            item {
                if (msgs.isEmpty() && !moreOlder) Text(tr("Say hello 👋"), Modifier.fillMaxWidth().padding(top = 40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (msgs.isNotEmpty() && moreOlder) TextButton({
                    loadingOlder = true
                    scope.launch {
                        val first = msgs.firstOrNull()?.at ?: System.currentTimeMillis()
                        val got = withContext(Dispatchers.IO) { runCatching { app.rooms.roomChatBefore(room, first) }.getOrDefault(emptyList()) }
                        val ids = msgs.map { it.id }.toHashSet(); val add = got.filter { it.id !in ids }
                        moreOlder = add.isNotEmpty(); older = add + older; msgs = add + msgs; loadingOlder = false
                    }
                }, enabled = !loadingOlder, modifier = Modifier.fillMaxWidth()) { Text(tr(if (loadingOlder) "Loading…" else "Load earlier messages")) }
            }
            items(shown, key = { it.id }) { m ->
                val mine = m.sndr == persona.optString("id")
                val who = app.rooms.member(m.sndr)
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (!mine) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${who?.alias ?: "Guest"} ${Rooms.symbol(who?.gender ?: "")}", style = MaterialTheme.typography.labelSmall,
                            color = Teal, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { open(Page.RoomDM(room.id, m.sndr)) })
                        Text("⋮", Modifier.clickable { acting = m }.padding(horizontal = 10.dp, vertical = 2.dp), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // Crush (18+): a secret heart to the person behind this room name.
                        if (m.creator.isNotEmpty() && m.creator != app.store.me) {
                            val had = Crush.hasHeart(m.creator)
                            Text(if (had) "💗" else "🤍", fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp).clickable {
                                scope.launch {
                                    runCatching { withContext(Dispatchers.IO) {
                                        if (Crush.state == null) Crush.call(app.store)
                                        when {
                                            !Crush.adult() -> throw Exception(tr("Open Rooms → 💗 and confirm you are 18 or older first."))
                                            had -> Crush.call(app.store, org.json.JSONObject().put("to", m.creator).put("remove", true))
                                            else -> Crush.heart(app.store, m.creator, who?.alias ?: "Someone", room.name)
                                        }
                                    } }.onSuccess { app.toast = tr(if (had) "Secret heart withdrawn" else "Secret heart sent 💗") }.onFailure { app.toast = it.message }
                                }
                            })
                        }
                    }
                    Text(m.text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (mine) Brand else MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 8.dp),
                        color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface)
                    Text(time(m.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Text(tr("Tap someone's name to chat privately. Tap ⋮ beside a name to report or block."), Modifier.fillMaxWidth().padding(12.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomDMScreen(app: AppState, room: String, other: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    val msgs = remember(app.tick) { app.rooms.dms(room, other) }
    val m = app.rooms.member(other)
    val persona = app.rooms.persona(room)
    var safety by remember { mutableStateOf(false) }
    if (safety) RoomSafetyDialog(app, msgs.lastOrNull { it.sndr == other } ?: Rooms.RMsg("", room, other, "", 0, "", 0),
        app.rooms.joinedRooms().firstOrNull { it.id == room }?.name.orEmpty() + " (private chat)") { done -> safety = false; if (done) onBack() }
    val revealed = remember(app.tick) { app.rooms.iRevealed(room, other) }
    val theirs = remember(app.tick) { app.rooms.theirReveal(room, other) }
    LaunchedEffect(Unit) { app.rooms.markRead(room, other) }
    LaunchedEffect(Unit) { while (true) { if (withContext(Dispatchers.IO) { runCatching { app.rooms.pollDMs() }.getOrDefault(0) } > 0) app.changed(); delay(5000) } }
    Scaffold(topBar = {
        TopAppBar(title = { Column { Text("${m?.alias ?: "Someone"} ${Rooms.symbol(m?.gender ?: "")}"); Text(tr("🔒 Private · end-to-end encrypted"), style = MaterialTheme.typography.labelSmall) } },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { TextButton({ safety = true }) { Text(tr("Report / Block"), color = MaterialTheme.colorScheme.error) } })
    }, bottomBar = {
        if (persona != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, placeholder = { Text(tr("Message")) }, modifier = Modifier.weight(1f), maxLines = 4)
            IconButton({ val t = text.trim(); if (t.isNotEmpty()) { text = ""; app.run(scope) { app.rooms.sendDM(room, other, t) } } }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Brand) }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 10.dp).fillMaxSize()) {
            item {
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        when {
                            revealed && theirs != null -> {
                                Text(tr("You both revealed — add each other as real contacts."), fontWeight = FontWeight.Bold)
                                Button({ app.run(scope) { app.sync.addContact(theirs); app.toast = "Added to your contacts" } }, Modifier.padding(top = 6.dp)) { Text(tr("Add contact")) }
                            }
                            revealed -> Text(tr("You revealed. Waiting for them to reveal too — they'll see who you are only then."))
                            else -> {
                                if (theirs != null) Text("👁 ${app.rooms.member(other)?.alias ?: "They"} has revealed", fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                                Text(if (theirs != null) "Reveal yours to connect on iTeam — until then they still don't know who you are." else "Want to swap real contacts?", fontWeight = if (theirs != null) FontWeight.Normal else FontWeight.Bold)
                                OutlinedButton({ app.run(scope) { app.rooms.reveal(room, other, app.sync.inviteLink()) } }, Modifier.padding(top = 6.dp)) { Text(tr("Reveal")) }
                            }
                        }
                    }
                }
            }
            items(msgs, key = { it.id }) { x ->
                val mine = x.sndr == persona?.optString("id")
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    Text(x.text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (mine) Brand else MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 8.dp),
                        color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface)
                    Text(time(x.at), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// MARK: - Nearby

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var radius by remember { mutableFloatStateOf(5f) }
    var results by remember { mutableStateOf<List<Nearby.Listing>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var filter by remember { mutableIntStateOf(0) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) pendingAction?.invoke() else app.toast = "Location is needed for Nearby" }
    fun withLocation(f: () -> Unit) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) f()
        else { pendingAction = f; perm.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
    }
    fun search() = withLocation {
        busy = true
        scope.launch {
            try {
                val loc = Nearby.locate(ctx) ?: throw IllegalStateException("Couldn't get your location — turn on Location")
                results = withContext(Dispatchers.IO) { app.nearby.search(loc, radius.toDouble()) }
            } catch (e: Exception) { app.toast = e.message }
            busy = false
        }
    }
    val until = remember(app.tick, setup) { app.nearby.until }
    Scaffold(topBar = { PremiumTopBar(tr("Nearby"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            item {
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (until > 0) Icons.Default.Sensors else Icons.Default.VisibilityOff, null, tint = if (until > 0) Color(0xFF22C55E) else Color.Gray)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(if (until > 0) "You're findable nearby" else "You're not findable", fontWeight = FontWeight.Bold)
                            Text(if (until > 0) "Until ${time(until)} ${dateText(until)}" else "Let nearby iTeam users find you or your business.", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton({ setup = true }) { Text(if (until > 0) "Change" else "Turn on") }
                    }
                }
                Text("Within ${radius.toInt()} km", fontWeight = FontWeight.Bold)
                Slider(radius, { radius = it }, valueRange = 1f..15f, steps = 13)
                Row { listOf("All", "People", "Businesses").forEachIndexed { i, s -> FilterChip(filter == i, { filter = i }, label = { Text(s) }, modifier = Modifier.padding(end = 6.dp)) } }
                Button({ search() }, Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = !busy) {
                    Icon(Icons.Default.TravelExplore, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "Searching…" else "Search nearby")
                }
                if (results.isEmpty() && !busy) Text(tr("Only people and businesses who turned on “Be findable” appear. Distances are approximate (about 1 km)."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(results.filter { filter == 0 || (filter == 1) == (it.kind == "person") }, key = { it.id }) { l ->
                ListItem(leadingContent = { Avatar(l.name, 42) }, headlineContent = { Text(l.name, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(listOf(if (l.kind == "person") "" else l.category, String.format("≈ %.1f km", l.km), l.about).filter { it.isNotEmpty() }.joinToString(" · ")) },
                    trailingContent = {
                        val known = app.store.contacts.containsKey(l.id)
                        if (known) Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF22C55E))
                        else TextButton({ scope.launch {
                            try { val c = withContext(Dispatchers.IO) { app.sync.addContactID(l.id) }; app.changed(); open(Page.Chat(c)) } catch (e: Exception) { app.toast = e.message }
                        } }) { Text(tr("Add")) }
                    })
                HorizontalDivider()
            }
        }
    }
    if (setup) NearbySetupDialog(app, onDone = { setup = false }, withLocation = ::withLocation)
}

@Composable
fun NearbySetupDialog(app: AppState, onDone: () -> Unit, withLocation: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var business by remember { mutableStateOf(app.store.secret("nearby.kind") == "business") }
    var name by remember { mutableStateOf(app.store.secret("nearby.name") ?: app.store.myName) }
    var cat by remember { mutableStateOf(app.store.secret("nearby.cat") ?: "Other") }
    var about by remember { mutableStateOf(app.store.secret("nearby.about") ?: "") }
    var hours by remember { mutableIntStateOf(24) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Be findable nearby")) },
        text = {
            Column {
                Row { FilterChip(!business, { business = false }, label = { Text(tr("Person")) }); Spacer(Modifier.width(6.dp)); FilterChip(business, { business = true }, label = { Text(tr("Business")) }) }
                OutlinedTextField(name, { name = it }, label = { Text(if (business) "Business name" else "Name shown") }, singleLine = true)
                if (business) {
                    var open by remember { mutableStateOf(false) }
                    Box { TextButton({ open = true }) { Text("Category: $cat") }
                        DropdownMenu(open, { open = false }) { Nearby.categories.forEach { c -> DropdownMenuItem({ Text(c) }, { cat = c; open = false }) } } }
                }
                OutlinedTextField(about, { about = it.take(160) }, label = { Text(tr("One line about you (optional)")) })
                Row(Modifier.padding(top = 6.dp)) { listOf(1 to "1 h", 24 to "1 day", 168 to "7 days", 720 to "30 days").forEach { (h, l) ->
                    FilterChip(hours == h, { hours = h }, label = { Text(l) }, modifier = Modifier.padding(end = 4.dp)) } }
                Text(tr("Others see this name, the line above and your distance rounded to about 1 km — never your exact location, phone or email."),
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                if (app.nearby.until > 0) TextButton({ app.run(scope) { app.nearby.remove() }; onDone() }) { Text(tr("Stop being findable"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                withLocation {
                    busy = true
                    scope.launch {
                        try {
                            val loc = Nearby.locate(ctx) ?: throw IllegalStateException("Couldn't get your location — turn on Location")
                            withContext(Dispatchers.IO) {
                                app.store.setSecret("nearby.kind", if (business) "business" else "person"); app.store.setSecret("nearby.name", name)
                                app.store.setSecret("nearby.cat", cat); app.store.setSecret("nearby.about", about)
                                app.nearby.publish(loc, name.trim(), if (business) "business" else "person", if (business) cat else "", about, hours)
                            }
                            app.changed(); onDone()
                        } catch (e: Exception) { app.toast = e.message }
                        busy = false
                    }
                }
            }, enabled = name.isNotBlank() && !busy) { Text(if (busy) "…" else "Turn on") }
        },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

// MARK: - More

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreTab(app: AppState, open: (Page) -> Unit) {
    var invite by remember { mutableStateOf(false) }
    Scaffold(topBar = { PremiumTopBar(tr("More"), null) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                ListItem(modifier = Modifier.clickable { open(Page.Profile) }, leadingContent = { Avatar(app.store.myName, 52) },
                    headlineContent = { Text(app.store.myName, fontWeight = FontWeight.Bold) }, supportingContent = { Text(tr("Profile & settings")) })
                HorizontalDivider()
                ListItem(modifier = Modifier.clickable { invite = true }, leadingContent = { Icon(Icons.Default.QrCode, null) }, headlineContent = { Text(tr("My QR code")) })
                ListItem(modifier = Modifier.clickable { open(Page.Nearby) }, leadingContent = { Icon(Icons.Default.NearMe, null) }, headlineContent = { Text(tr("People & businesses nearby")) })
                ListItem(modifier = Modifier.clickable { open(Page.NewGroup) }, leadingContent = { Icon(Icons.Default.GroupAdd, null) }, headlineContent = { Text(tr("New group")) })
                HorizontalDivider()
                ListItem(modifier = Modifier.clickable { open(Page.Modules) }, leadingContent = { Icon(Icons.Default.Apps, null) },
                    headlineContent = { Text(tr("Modules"), fontWeight = FontWeight.SemiBold) }, supportingContent = { Text(tr(if (PlayCut.medical) "Builder & Infra, Khata, Tuition, Rent, Legal, Bills, Kids, Travel, Pet Care" else "Builder & Infra, Khata, Tuition, Rent, Legal, Clinic, Bills, Kids, Travel, Pet Care")) })
                ListItem(modifier = Modifier.clickable { open(Page.Builder) }, leadingContent = { Icon(Icons.Default.Apartment, null) }, headlineContent = { Text(tr("Builder & Infra")) })
                Text(tr("Everything is free on Android. Attendance, Finance, CRM, Society and Gym are next."),
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (invite) InviteDialog(app.sync) { invite = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(app: AppState, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(app.store.myName) }
    Scaffold(topBar = { PremiumTopBar(tr("Profile"), onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(tr("Your name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button({ app.run(scope) { app.sync.rename(name); app.toast = "Saved" } }, enabled = name.isNotBlank() && name != app.store.myName, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Save")) }
            Text(tr("Your messages are end-to-end encrypted with a key that lives only on this phone. Messages travel through Apple's iCloud — no iTeam server."),
                Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodySmall)
            Text("App version ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelSmall)
        }
    }
}


/** Before the first room: 18 or older, and the rules. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomRules(app: AppState, title: String, minor: Boolean, onBack: () -> Unit, onAgree: () -> Unit) {
    var ok by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text(title, maxLines = 1) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.padding(pad).padding(24.dp)) {
            if (minor) { Text(tr("Your birthday says you're under 18, so Rooms aren't available."), fontWeight = FontWeight.Bold); return@Column }
            Text(tr("Room rules"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            listOf("Be kind: no abuse, hate, threats or sexual content.", "Never share your address, money details or codes with strangers.",
                "Report or block anyone from the ⋮ beside their name. Reports go to the iTeam team.", "Breaking the rules gets an account banned from all rooms.").forEach {
                Text("• " + tr(it), Modifier.padding(top = 10.dp)) }
            Row(Modifier.padding(top = 18.dp).clickable { ok = !ok }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(ok, { ok = it }); Text(tr("I am 18 or older and I agree to these rules")) }
            Button(onAgree, Modifier.padding(top = 12.dp), enabled = ok) { Text(tr("Continue")) }
        }
    }
}

/** Report (which also blocks) or block a person in Rooms. [close] gets true when something was done. */
@Composable
private fun RoomSafetyDialog(app: AppState, m: Rooms.RMsg, roomName: String, close: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val who = app.rooms.member(m.sndr)?.alias ?: "Someone"
    var reason by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { close(false) }, title = { Text(who) }, text = {
        Column {
            Text(tr("Report and block"), fontWeight = FontWeight.Bold)
            listOf("Abuse or hate", "Sexual content", "Spam or scam", "Under 18", "Something else").forEach { r ->
                Row(Modifier.fillMaxWidth().clickable { reason = r }, verticalAlignment = Alignment.CenterVertically) { RadioButton(reason == r, { reason = r }); Text(tr(r)) } }
            Text(tr("The report and this message go to the iTeam team. They are not told who reported them."), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        TextButton({ val r = reason; app.run(scope) { withContext(Dispatchers.IO) { app.rooms.report(m, roomName, r) }; app.toast = tr("Reported and blocked. Thank you."); app.changed(); close(true) } },
            enabled = reason.isNotEmpty()) { Text(tr("Report")) }
    }, dismissButton = {
        Row {
            TextButton({ app.rooms.block(m.sndr, m.creator); app.toast = tr("Blocked"); app.changed(); close(true) }) { Text(tr("Only block")) }
            TextButton({ close(false) }) { Text(tr("Cancel")) }
        }
    })
}
