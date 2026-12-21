package com.jondhale.iteam.desktop

import java.io.File

/** Round trip of the second backup's full copy (run: gradle -p desktop mirrorCheck). */
fun main() {
    val base = kotlin.io.path.createTempDirectory("mirror").toFile()
    val data = File(base, "data").apply { mkdirs() }
    File(data, "data.json").writeText("{\"a\":1}")
    File(data, "Files/x").mkdirs(); File(data, "Files/x/photo.jpg").writeBytes(ByteArray(3_000_000) { (it % 251).toByte() })
    File(data, "iteam.keys.bin").writeText("never copied")
    val root = File(base, "backup").apply { mkdirs() }
    var written = 0L
    PcMirror.update(root, "password1", data, { "{\"identity.v1\":\"k\",\"me\":\"u\"}" }) { d, _ -> written = d }
    check(written >= 3_000_000) { "first copy wrote $written" }
    Thread.sleep(1100)
    File(data, "data.json").writeText("{\"a\":2}")
    written = 0
    PcMirror.update(root, "password1", data, { "{\"identity.v1\":\"k\",\"me\":\"u\"}" }) { d, _ -> written = d }
    check(written < 100) { "second copy rewrote unchanged files: $written" }
    check(PcMirror.key(root, "wrong-pass") == null) { "wrong password accepted" }
    val out = File(base, "out")
    val sec = PcMirror.restoreInto(root, "password1", out)
    check(File(out, "data.json").readText() == "{\"a\":2}") { "data.json differs" }
    check(File(out, "Files/x/photo.jpg").readBytes().contentEquals(File(data, "Files/x/photo.jpg").readBytes())) { "photo differs" }
    check(!File(out, "iteam.keys.bin").exists()) { "key file copied" }
    check(sec["identity.v1"] == "k") { "secrets lost" }
    runCatching { PcMirror.update(root, "other-pass", data, { "{}" }) { _, _ -> } }.let { check(it.isFailure) { "other password overwrote the copy" } }
    println("MIRROR CHECK OK")
    base.deleteRecursively()
}
