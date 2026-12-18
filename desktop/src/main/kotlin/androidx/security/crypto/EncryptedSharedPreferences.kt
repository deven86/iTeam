package androidx.security.crypto

import android.content.Context
import android.content.SharedPreferences
import com.sun.jna.platform.win32.Crypt32Util
import org.json.JSONObject
import java.io.File

class MasterKey {
    enum class KeyScheme { AES256_GCM }
    class Builder(@Suppress("UNUSED_PARAMETER") ctx: Context) {
        fun setKeyScheme(@Suppress("UNUSED_PARAMETER") s: KeyScheme) = this
        fun build() = MasterKey()
    }
}

/**
 * The PC's key store: one file, locked by Windows for this Windows user (DPAPI), so another Windows account
 * or a copy of the file on another PC cannot read the keys.
 */
class EncryptedSharedPreferences private constructor(private val file: File) : SharedPreferences {
    enum class PrefKeyEncryptionScheme { AES256_SIV }
    enum class PrefValueEncryptionScheme { AES256_GCM }

    companion object {
        @JvmStatic fun create(ctx: Context, name: String, key: MasterKey, k: PrefKeyEncryptionScheme, v: PrefValueEncryptionScheme): SharedPreferences =
            EncryptedSharedPreferences(File(ctx.filesDir, "$name.bin"))
        private val windows = (System.getProperty("os.name") ?: "").startsWith("Windows")
    }

    private val map = HashMap<String, String>()

    init {
        if (file.exists()) {
            val raw = file.readBytes()
            val plain = if (windows) Crypt32Util.cryptUnprotectData(raw) else raw
            val o = JSONObject(String(plain, Charsets.UTF_8))
            for (k in o.keys()) map[k] = o.getString(k)
        }
    }

    @Synchronized private fun write() {
        val plain = JSONObject(map as Map<*, *>).toString().toByteArray(Charsets.UTF_8)
        val out = if (windows) Crypt32Util.cryptProtectData(plain) else plain
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(out)
        java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    override val all: Map<String, *> @Synchronized get() = HashMap(map)
    @Synchronized override fun getString(key: String, def: String?): String? = map[key] ?: def
    override fun edit(): SharedPreferences.Editor = Ed()

    private inner class Ed : SharedPreferences.Editor {
        private val ops = ArrayList<() -> Unit>()
        override fun putString(key: String, value: String?) = apply { ops.add { if (value == null) map.remove(key) else map[key] = value } }
        override fun remove(key: String) = apply { ops.add { map.remove(key) } }
        override fun clear() = apply { ops.add { map.clear() } }
        override fun apply() { commit() }
        override fun commit(): Boolean = synchronized(this@EncryptedSharedPreferences) { ops.forEach { it() }; ops.clear(); write(); true }
    }
}
