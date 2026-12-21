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
        // 21 Dec 2026: iTeam installed on D: still kept its data on C:. A first start with nothing on C: yet now puts
        // the data on the drive iTeam was installed on ("<drive>:\iTeam Data").
        if (chosen.isEmpty() && !hasData(home)) installDrive()?.let { d -> if (chooseDataDir(File(d)) == null) return dataDirOrHome() }
        val dir = if (chosen.isNotEmpty()) File(chosen) else home
        return if (dir.isDirectory || dir.mkdirs()) dir else home
    }
    private fun dataDirOrHome(): File = runCatching { File(pointer.readText().trim()) }.getOrNull()?.takeIf { it.isDirectory } ?: home

    /** The drive iTeam's program is on, when that is not C: (for example "D:\"). */
    fun installDrive(): String? {
        val app = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() } ?: return null
        val root = File(app).absoluteFile.toPath().root?.toString() ?: return null
        return root.takeIf { !it.startsWith("C", ignoreCase = true) && File(it).usableSpace > 2L * 1_073_741_824 }
    }

    /** iTeam's own records are in this folder (not only the pointer and this PC's small settings). */
    fun hasData(dir: File): Boolean = File(dir, "data.json").exists() || File(dir, "iteam.keys.bin").exists()

    /** Total size of a folder. */
    fun folderSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /**
     * Moves iTeam's data to "<parent>\iTeam Data" after sign-in (21 Dec 2026). iTeam stops writing, copies every
     * file, checks the copy (same files, same sizes), and only then points to the new folder and removes the old copy.
     * The caller restarts iTeam. Returns an error text, or null when it worked.
     */
    fun moveDataDir(parent: File, stopWriting: () -> Unit, progress: (Float) -> Unit): String? {
        val from = dataDir.absoluteFile
        val target = File(parent, "iTeam Data").absoluteFile
        if (target == from) return "iTeam already keeps its data there."
        if (target.toPath().startsWith(from.toPath())) return "Choose a folder outside the current data folder."
        if (target.isDirectory && hasData(target)) return "${target.absolutePath} already holds iTeam data. Choose another folder."
        val keep = setOf("location.txt", "settings.properties")
        val files = from.walkTopDown().filter { it.isFile && !(from == home && it.parentFile == home && it.name in keep) && !it.name.endsWith(".tmp") }.toList()
        val need = files.sumOf { it.length() }
        if (!target.isDirectory && !target.mkdirs()) return "iTeam can't create a folder in ${parent.absolutePath}."
        if (target.usableSpace < need + 200L * 1_048_576) return "Not enough free space there: iTeam needs ${size(need)}."
        stopWriting()
        var done = 0L
        try {
            for (f in files) {
                val to = File(target, f.relativeTo(from).path)
                to.parentFile.mkdirs()
                f.copyTo(to, overwrite = true)
                done += f.length(); progress(done.toFloat() / need.coerceAtLeast(1))
            }
            val bad = files.firstOrNull { File(target, it.relativeTo(from).path).length() != it.length() }
            if (bad != null) error("the copy of ${bad.name} is not complete")
        } catch (e: Throwable) {
            target.deleteRecursively()
            return "Moving stopped (${e.message}). Nothing was changed: iTeam still uses ${from.absolutePath}."
        }
        pointer.writeText(target.path)
        dataDir = target
        // The old copy goes only after the new folder is in use. In %APPDATA%\iTeam the pointer and settings stay.
        files.forEach { runCatching { it.delete() } }
        from.walkBottomUp().filter { it.isDirectory && it != home && it != from }.forEach { runCatching { it.delete() } }
        if (from != home) runCatching { from.delete() }
        return null
    }

    /** Starts iTeam again (after moving the data or signing out). */
    fun restart() {
        System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { runCatching { ProcessBuilder(it).start() } }
        kotlin.system.exitProcess(0)
    }

    /** Erases this account from this PC: every file in the data folder (the drive choice and this PC's look stay). */
    fun eraseData() {
        val keep = setOf("location.txt", "settings.properties")
        dataDir.listFiles()?.forEach { f -> if (!(dataDir == home && f.name in keep)) runCatching { f.deleteRecursively() } }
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
