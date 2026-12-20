package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.MessageDigest
import java.security.SecureRandom

// Chat lock on the PC (20 Dec 2026), the phones' idea: locked chats leave the chat list and open only after this PC's
// chat-lock PIN; they lock again when iTeam's window is left. Notifications never show what a locked chat says.
// The list of locked chats is kept on this PC only (each device locks its own).

object PcLock {
    /** Locked chats are showing (after the PIN), until the window is left. */
    var open by mutableStateOf(false)
    fun locked(): Set<String> = runCatching { Engine.store.prefList("chats.locked", emptyList()).toSet() }.getOrDefault(emptySet())
    fun isLocked(id: String) = id in locked()
    fun setLocked(id: String, on: Boolean) {
        val l = locked(); Engine.store.setPref("chats.locked", (if (on) l + id else l - id).toList()); Engine.tick.intValue++
    }
    fun hasPin() = Engine.store.pref("chats.lockPin").contains(":")
    private fun hash(salt: String, pin: String) = MessageDigest.getInstance("SHA-256").digest("$salt:chatlock:$pin".toByteArray()).joinToString("") { "%02x".format(it) }
    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        Engine.store.setPref("chats.lockPin", salt + ":" + hash(salt, pin))
    }
    fun check(pin: String): Boolean {
        val v = Engine.store.pref("chats.lockPin"); val salt = v.substringBefore(":", ""); val h = v.substringAfter(":", "")
        return salt.isNotEmpty() && MessageDigest.isEqual(hash(salt, pin).toByteArray(), h.toByteArray())
    }
}

/** Asks for the chat-lock PIN (or sets one the first time). [onOk] runs only after the right PIN. */
@Composable
fun LockPinSheet(title: String, onClose: () -> Unit, onOk: () -> Unit) {
    val first = remember { !PcLock.hasPin() }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var tries by remember { mutableIntStateOf(0) }
    var resetAsk by remember { mutableStateOf(false) }
    Sheet(title, onClose, 460) {
        if (first) Text("Choose a chat-lock PIN for this PC (4 to 8 digits). You'll need it to open locked chats here.", color = Look.ink, fontSize = 14.sp)
        else Text("Enter this PC's chat-lock PIN.", color = Look.ink, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Field(pin, { pin = it.filter(Char::isDigit).take(8) }, "PIN", Modifier.width(220.dp), label = "PIN")
        if (first) { Spacer(Modifier.height(8.dp)); Field(again, { again = it.filter(Char::isDigit).take(8) }, "PIN again", Modifier.width(220.dp), label = "PIN again") }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            Btn(if (first) "Set PIN" else "Open", enabled = pin.length >= 4 && tries < 5) {
                if (first) {
                    if (pin != again) { err = "The two PINs are different."; return@Btn }
                    PcLock.setPin(pin); onOk()
                } else if (PcLock.check(pin)) onOk()
                else { tries++; pin = ""; err = if (tries >= 5) "Too many wrong PINs. Close iTeam and try again later." else "Wrong PIN." }
            }
        }
        if (!first) Row(Modifier.padding(top = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Forgot it?", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.width(8.dp)); SoftBtn("Reset the chat lock") { resetAsk = true } }
    }
    if (resetAsk) Sheet("Reset the chat lock?", { resetAsk = false }, 480) {
        Text("This removes the lock from every chat on this PC and the PIN. Your phones are told (a note in Notes to self), so nobody can do it without you knowing.",
            color = Look.ink, fontSize = 14.sp)
        ButtonBar {
            SoftBtn("Cancel") { resetAsk = false }
            Btn("Reset", color = Look.red) {
                Engine.store.setPref("chats.lockPin", null); Engine.store.setPref("chats.locked", null); PcLock.open = false; Engine.tick.intValue++
                val me = Engine.store.me
                bg { Engine.sync.sendText("s_$me", "🔓 The chat lock on your Windows PC was reset (" + java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date()) +
                    "). If that wasn't you, check who uses that PC.") }
                Toast.show("Chat lock removed on this PC"); resetAsk = false; onClose()
            }
        }
    }
}
