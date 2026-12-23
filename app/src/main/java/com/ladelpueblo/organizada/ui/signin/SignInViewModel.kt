package com.ladelpueblo.organizada.ui.signin

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ladelpueblo.organizada.BuildConfig
import com.ladelpueblo.organizada.OrganizadaApp
import com.ladelpueblo.organizada.data.google.AccountReader
import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.ConsentScreen
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SessionDao
import com.ladelpueblo.organizada.data.spreadsheet.Spreadsheet
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetBootstrap
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SignInState {
    data object Loading : SignInState
    data class SignedOut(val problem: SignInProblem? = null) : SignInState
    data object CreatingSpreadsheet : SignInState
    data class SignedIn(
        val email: String,
        val spreadsheet: Spreadsheet,
        val problem: SignInProblem? = null,
    ) : SignInState
}

enum class SignInProblem { ACCESS_NOT_GRANTED, NO_CONNECTION, UNEXPECTED }

class SignInViewModel(
    private val access: GoogleAccess,
    private val accounts: AccountReader,
    private val bootstrap: SpreadsheetBootstrap,
    private val sessions: SessionDao,
    private val logFailure: (Exception) -> Unit = {},
) : ViewModel() {
    private val _state = MutableStateFlow<SignInState>(SignInState.Loading)
    val state: StateFlow<SignInState> = _state.asStateFlow()

    // A channel, not state: rotating the phone must not open the consent screen twice.
    private val _consentScreens = Channel<ConsentScreen>(Channel.CONFLATED)
    val consentScreens: Flow<ConsentScreen> = _consentScreens.receiveAsFlow()

    private var attempt: Job? = null

    init {
        var hasAccess = false
        // Until access is confirmed nobody has asked for anything, so a failure just leaves the welcome screen.
        start(onProblem = { SignInState.SignedOut(it.takeIf { hasAccess }) }) {
            // Without asking Google, so it also opens offline (A8).
            sessions.current()?.let { return@start SignInState.SignedIn(it.email, Spreadsheet(it.spreadsheetId)) }
            when (val result = access.authorize()) {
                is Authorization.Granted -> {
                    hasAccess = true
                    signedIn(result.token) { SignInState.SignedOut() }
                }
                else -> SignInState.SignedOut()
            }
        }
    }

    fun signIn() = start { resolve(access.authorize()) }

    fun onConsentResult(result: Intent?) = start { resolve(access.finishConsent(result)) }

    fun signOut() {
        val current = _state.value as? SignInState.SignedIn ?: return
        start(onProblem = { current.copy(problem = it) }) {
            // Closing the screen halfway must not leave the data on the phone without access to it (Y8).
            withContext(NonCancellable) {
                access.revoke(current.email)
                sessions.deleteEverything()
            }
            SignInState.SignedOut()
        }
    }

    private suspend fun resolve(result: Authorization): SignInState = when (result) {
        is Authorization.Granted -> signedIn(result.token, ::resolve)
        is Authorization.ConsentNeeded -> {
            _consentScreens.send(result.screen)
            SignInState.Loading
        }
        Authorization.Denied -> SignInState.SignedOut(SignInProblem.ACCESS_NOT_GRANTED)
    }

    private suspend fun signedIn(
        token: String,
        onAccessLost: suspend (Authorization) -> SignInState,
    ): SignInState = try {
        open(token)
    } catch (e: GoogleApiException) {
        if (!e.isTokenRejected) throw e
        access.discardToken(token)
        when (val renewed = access.authorize()) {
            is Authorization.Granted -> open(renewed.token)
            else -> onAccessLost(renewed)
        }
    }

    private suspend fun open(token: String): SignInState {
        val email = accounts.email(token)
        val spreadsheet = bootstrap.findOrCreate(token, onCreating = { _state.value = SignInState.CreatingSpreadsheet })
        sessions.save(Session(email, spreadsheet.id))
        return SignInState.SignedIn(email, spreadsheet)
    }

    private fun start(
        onProblem: (SignInProblem) -> SignInState = { SignInState.SignedOut(it) },
        block: suspend () -> SignInState,
    ) {
        attempt?.cancel()
        _state.value = SignInState.Loading
        attempt = viewModelScope.launch {
            _state.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logFailure(e)
                onProblem(SignInProblem.NO_CONNECTION)
            } catch (e: Exception) {
                logFailure(e)
                onProblem(SignInProblem.UNEXPECTED)
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (checkNotNull(this[APPLICATION_KEY]) as OrganizadaApp).container
                SignInViewModel(
                    access = container.access,
                    accounts = container.accounts,
                    bootstrap = container.bootstrap,
                    sessions = container.database.session(),
                    logFailure = { if (BuildConfig.DEBUG) Log.w("SignIn", "Sign-in failed", it) },
                )
            }
        }
    }
}
