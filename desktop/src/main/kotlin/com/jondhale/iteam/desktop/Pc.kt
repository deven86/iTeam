package com.jondhale.iteam.desktop

import java.io.File

/** Facts about this PC and where iTeam keeps its data on it. */
object Pc {
    val version: String = System.getProperty("jpackage.app-version") ?: "dev"
    val os: String = (System.getProperty("os.name") ?: "") + " " + (System.getProperty("os.version") ?: "")

    /** %APPDATA%\iTeam on Windows (kept when the app is updated). */
    val dataDir: File by lazy {
        val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + File.separator + ".iteam")
        File(base, "iTeam").also { it.mkdirs() }
    }

    val freeSpace: String
        get() {
            val gb = dataDir.usableSpace / 1_073_741_824.0
            return if (gb >= 10) "${gb.toInt()} GB" else String.format("%.1f GB", gb)
        }
}
