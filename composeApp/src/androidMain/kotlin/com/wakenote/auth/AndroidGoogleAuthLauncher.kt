package com.wakenote.auth

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.wakenote.core.config.WakeNoteConfig
import com.wakenote.domain.platform.GoogleAuthLauncher
import com.wakenote.domain.platform.GoogleAuthPayload
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID

class AndroidGoogleAuthLauncher : GoogleAuthLauncher {
    private var currentActivity: WeakReference<Activity>? = null

    fun attachActivity(activity: Activity) {
        currentActivity = WeakReference(activity)
    }

    fun detachActivity(activity: Activity) {
        if (currentActivity?.get() === activity) {
            currentActivity = null
        }
    }

    override suspend fun signIn(): Result<GoogleAuthPayload> = runCatching {
        val activity = currentActivity?.get()
            ?: error("No active Activity available for Google Sign-In.")
        val webClientId = WakeNoteConfig.GOOGLE_WEB_CLIENT_ID
        require(webClientId.isNotBlank()) {
            "GOOGLE_WEB_CLIENT_ID is missing in wakenote.properties."
        }

        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = sha256(rawNonce)

        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val response = CredentialManager.create(activity).getCredential(
            request = request,
            context = activity
        )

        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            GoogleAuthPayload.NativeIdToken(
                idToken = googleCredential.idToken,
                rawNonce = rawNonce
            )
        } else {
            error("Unexpected credential type received from Credential Manager.")
        }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
