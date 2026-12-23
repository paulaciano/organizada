package com.ladelpueblo.organizada.data.google

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.io.IOException
import kotlinx.coroutines.tasks.await

private const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

private const val GOOGLE_ACCOUNT = "com.google"

private val scopes = listOf(Scope(DRIVE_FILE_SCOPE))

class PendingIntentScreen(val pendingIntent: PendingIntent) : ConsentScreen

class DriveAuthorizer(context: Context) : GoogleAccess {
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val client = Identity.getAuthorizationClient(context)

    override suspend fun authorize(email: String?): Authorization = deniedIfCanceled {
        // Offline, Google shows its own error screen and then reports it as a cancellation.
        requireConnection()
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(scopes)
            .apply { if (email != null) setAccount(Account(email, GOOGLE_ACCOUNT)) }
            .build()
        client.authorize(request).await().toAuthorization()
    }

    override suspend fun finishConsent(result: Intent?): Authorization {
        if (result == null) return Authorization.Denied
        return deniedIfCanceled { client.getAuthorizationResultFromIntent(result).toAuthorization() }
    }

    override suspend fun discardToken(token: String) {
        translatingNetworkErrors { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    override suspend fun revoke(email: String) {
        requireConnection()
        val request = RevokeAccessRequest.builder()
            .setAccount(Account(email, GOOGLE_ACCOUNT))
            .setScopes(scopes)
            .build()
        translatingNetworkErrors { client.revokeAccess(request).await() }
    }

    private fun requireConnection() {
        if (network.activeNetwork == null) throw IOException("No active network")
    }

    private fun AuthorizationResult.toAuthorization(): Authorization {
        val screen = pendingIntent
        val token = accessToken
        return when {
            hasResolution() && screen != null -> Authorization.ConsentNeeded(PendingIntentScreen(screen))
            token != null && DRIVE_FILE_SCOPE in grantedScopes -> Authorization.Granted(token)
            else -> Authorization.Denied
        }
    }
}

internal inline fun deniedIfCanceled(block: () -> Authorization): Authorization = try {
    translatingNetworkErrors(block)
} catch (e: ApiException) {
    when (e.statusCode) {
        CommonStatusCodes.CANCELED -> Authorization.Denied
        // The account was removed from the phone.
        CommonStatusCodes.INVALID_ACCOUNT, CommonStatusCodes.SIGN_IN_REQUIRED -> Authorization.Denied
        else -> throw e
    }
}

/** The rest of the app only knows [IOException] as "no connection". */
internal inline fun <T> translatingNetworkErrors(block: () -> T): T = try {
    block()
} catch (e: ApiException) {
    throw if (e.statusCode == CommonStatusCodes.NETWORK_ERROR) IOException(e) else e
}
