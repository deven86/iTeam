package com.jondhale.iteam.desktop

import java.io.File

/** Facts about this PC and where iTeam keeps its data on it. */
object Pc {
    val version: String = System.getProperty("jpackage.app-version") ?: "dev"
    val os: String = (System.getProperty("os.name") ?: "") + " " + (System.getProperty("os.version") ?: "")

    /** %APPDATA%\iTeam: only a tiny pointer file lives here, so the big data can sit on any drive. */
    private val home: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + File.separator + ".iteam")
        File(base, "iTeam").also { it.mkdirs() }
    }
    private val pointer: File get() = File(home, "location.txt")

    /** Small settings of this PC that are not account data (the look): kept beside the pointer, so they work before sign-in. */
    private val settingsFile: File get() = File(home, "settings.properties")
    private val settings by lazy { java.util.Properties().also { p -> runCatching { settingsFile.inputStream().use { p.load(it) } } } }
    fun setting(k: String): String = synchronized(settings) { settings.getProperty(k, "") }
    fun setSetting(k: String, v: String) = synchronized(settings) { settings.setProperty(k, v); runCatching { settingsFile.outputStream().use { settings.store(it, "iTeam") } } }

    /** Where iTeam keeps chats, files and backups on this PC (the chosen drive, or %APPDATA%\iTeam until one is chosen). */
    var dataDir: File = readPointer()
        private set

    private fun readPointer(): File {
        val chosen = runCatching { pointer.readText().trim() }.getOrDefault("")
        val dir = if (chosen.isNotEmpty()) File(chosen) else home
        return if (dir.isDirectory || dir.mkdirs()) dir else home
    }

    /** Uses "<parent>\iTeam Data" as the data folder. Returns an error text, or null when it worked. */
    fun chooseDataDir(parent: File): String? {
        val target = File(parent, "iTeam Data")
        if (!target.isDirectory && !target.mkdirs()) return "iTeam can't create a folder in ${parent.absolutePath}."
        val probe = File(target, ".write-test")
        if (runCatching { probe.writeText("ok"); probe.delete() }.isFailure) return "iTeam can't write to ${target.absolutePath}."
        pointer.writeText(target.absolutePath)
        dataDir = target
        return null
    }

    /** Every drive with its free space, biggest free space first. */
    fun drives(): List<Pair<String, Long>> =
        (File.listRoots() ?: emptyArray()).filter { it.totalSpace > 0 }.map { it.path to it.usableSpace }.sortedByDescending { it.second }

    fun size(bytes: Long): String {
        val gb = bytes / 1_073_741_824.0
        return if (gb >= 10) "${gb.toInt()} GB" else String.format("%.1f GB", gb)
    }
}
