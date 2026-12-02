package com.jondhale.iteam

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/** Google Play In-App Updates (immediate): used when the owner set a minimum Android version and this is the Play build. */
object PlayUpdate {
    private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

    private fun openStore(a: Activity) = runCatching {
        a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(AppVersion.updateUrl)))
    }

    /** Starts Google's full-screen update if this is a Play install with an update waiting. Returns false otherwise (caller opens the store page). */
    fun start(ctx: Context): Boolean {
        if (!BuildConfig.PLAY) return false
        val act = ctx.activity() ?: return false
        return runCatching {
            val mgr = AppUpdateManagerFactory.create(act)
            mgr.appUpdateInfo.addOnSuccessListener { info ->
                val ok = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE || info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                if (ok && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                    runCatching { mgr.startUpdateFlowForResult(info, act, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build(), 4711) }.onFailure { openStore(act) }
                } else openStore(act)
            }.addOnFailureListener { openStore(act) }
            true
        }.getOrDefault(false)
    }
}
