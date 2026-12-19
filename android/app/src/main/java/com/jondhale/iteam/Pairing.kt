package com.jondhale.iteam

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** "Link with my iPhone" (19 Dec 2026), like WhatsApp Web. This computer or phone shows a QR code; the iPhone that is
 *  already signed in scans it (Settings → Link a computer or phone) and hands over the account's security key, sealed
 *  so only this device can open it (X25519 → HKDF-SHA256 → ChaCha20-Poly1305; the server only passes the box on).
 *  Afterwards this device is part of that account: the same chats, matters and meetings as the iPhone. */
class Pairing(private val platform: String, private val deviceID: String) {
    private val base = BuildConfig.RELAY_URL.trimEnd('/')
    private val http = CloudKit.http.newBuilder().readTimeout(40, java.util.concurrent.TimeUnit.SECONDS).build()
    private val priv = E2E.newIdentity()
    private val pub: String = E2E.publicKey(priv)
    var pairID = ""; private set
    private var secret = ""

    /** What the QR code holds: the one-time id and this device's public key. */
    val qrText: String get() = "iteam-link:$pairID:$pub"

    class Result(val token: String, val userID: String, val deviceID: String, val name: String, val identity: ByteArray)

    private fun send(req: Request): JSONObject = http.newCall(req).execute().use { r ->
        val text = r.body?.string().orEmpty()
        val o = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        if (!r.isSuccessful) throw CloudError(o.optString("error").ifEmpty { "Server error ${r.code}" })
        o
    }

    fun start() {
        val body = JSONObject().put("pub", pub).put("device", JSONObject().put("id", deviceID).put("platform", platform))
        val o = send(Request.Builder().url("$base/v1/pair/start").post(body.toString().toRequestBody("application/json".toMediaType())).build())
        pairID = o.getString("pair"); secret = o.getString("secret")
    }

    /** Waits up to 25 seconds for the iPhone. Null while it has not approved yet; throws when the code expired. */
    fun poll(): Result? {
        val o = send(Request.Builder().url("$base/v1/pair/$pairID?wait=25&secret=${java.net.URLEncoder.encode(secret, "UTF-8")}").get().build())
        if (o.optBoolean("waiting")) return null
        val key = E2E.pairwiseKey(priv, o.getString("from"), "iteam-pair-v1:$pairID", "iteam-pair-v1")
        val plain = JSONObject(String(E2E.open(E2E.unb64(o.getString("box")), key)))
        val identity = E2E.unb64(plain.getString("identity"))
        if (identity.size != 32 || plain.optString("me") != o.getString("userID") ||
            (plain.optString("pub").isNotEmpty() && plain.optString("pub") != E2E.publicKey(identity))) throw CloudError("The code does not match. Show a new one.")
        return Result(o.getString("token"), o.getString("userID"), o.getString("deviceID"), plain.optString("name"), identity)
    }
}
