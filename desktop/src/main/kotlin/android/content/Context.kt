package android.content

import java.io.File

// Windows stand-ins for the few Android classes the shared iTeam code (android/…/Store.kt, Sync.kt …) names.

/** Where the app keeps its files on this PC. */
open class Context(val filesDir: File, val cacheDir: File) {
    val applicationContext: Context get() = this
}

interface SharedPreferences {
    val all: Map<String, *>
    fun getString(key: String, def: String?): String?
    fun edit(): Editor
    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }
}
