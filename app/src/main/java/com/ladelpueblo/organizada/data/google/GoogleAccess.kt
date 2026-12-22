package com.ladelpueblo.organizada.data.google

import android.content.Intent

interface GoogleAccess {
    /** Never shows anything: when the user has to decide, returns [Authorization.ConsentNeeded]. */
    suspend fun authorize(): Authorization

    suspend fun finishConsent(result: Intent?): Authorization

    suspend fun discardToken(token: String)
}

interface AccountReader {
    suspend fun email(token: String): String
}

sealed interface Authorization {
    class Granted(val token: String) : Authorization
    class ConsentNeeded(val screen: ConsentScreen) : Authorization
    data object Denied : Authorization
}

interface ConsentScreen

class GoogleApiException(val status: Int) : Exception("Google API answered $status") {
    val isTokenRejected get() = status == 401
}
