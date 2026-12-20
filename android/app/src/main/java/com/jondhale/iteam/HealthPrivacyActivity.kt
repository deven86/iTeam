package com.jondhale.iteam

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** Health Connect asks every app to explain how it uses health data: this opens iTeam's privacy page and closes. */
class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://iteamchat.in/privacy.html"))) }
        finish()
    }
}
