package com.jondhale.iteam

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

// Split from Relay.kt on 18 Dec 2026 so Relay.kt is shared with the Windows app.

/** Asks Google for an ID token (Sign in with Google). Must be called from an Activity. */
suspend fun googleIdToken(activity: Activity): String {
    if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()) throw CloudError(tr("Google sign-in isn't set up in this build yet"))
    val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
    val res = CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
    val c = res.credential
    if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(c.data).idToken
    throw CloudError(tr("Google sign-in didn't return an account"))
}

