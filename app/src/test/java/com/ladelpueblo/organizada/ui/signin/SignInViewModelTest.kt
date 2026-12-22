package com.ladelpueblo.organizada.ui.signin

import android.content.Intent
import com.ladelpueblo.organizada.data.google.AccountReader
import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.ConsentScreen
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.ui.signin.SignInProblem.ACCESS_NOT_GRANTED
import com.ladelpueblo.organizada.ui.signin.SignInProblem.NO_CONNECTION
import com.ladelpueblo.organizada.ui.signin.SignInProblem.UNEXPECTED
import com.ladelpueblo.organizada.ui.signin.SignInState.SignedIn
import com.ladelpueblo.organizada.ui.signin.SignInState.SignedOut
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

private const val EMAIL = "persona@example.com"

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val google = FakeGoogle()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun opening_withAccessAlreadyGranted_goesStraightIn() {
        google.authorize = { Authorization.Granted("token") }
        assertEquals(SignedIn(EMAIL), viewModel().state.value)
    }

    @Test
    fun opening_withoutAccess_showsWelcomeWithoutAsking() {
        assertEquals(SignedOut(), viewModel().state.value)
    }

    @Test
    fun A8_opening_withoutConnection_showsWelcomeWithoutError() {
        google.authorize = { throw IOException() }
        assertEquals(SignedOut(), viewModel().state.value)
    }

    @Test
    fun signIn_opensConsentAndGoesInWhenGranted() = runTest {
        val viewModel = viewModel()
        viewModel.signIn()
        assertSame(google.screen, viewModel.consentScreens.first())

        google.consent = { Authorization.Granted("token") }
        viewModel.onConsentResult(null)
        assertEquals(SignedIn(EMAIL), viewModel.state.value)
    }

    @Test
    fun A7_accessNotGranted_explainsAndAllowsTryingAgain() {
        val viewModel = viewModel()
        viewModel.signIn()
        viewModel.onConsentResult(null)
        assertEquals(SignedOut(ACCESS_NOT_GRANTED), viewModel.state.value)

        google.authorize = { Authorization.Granted("token") }
        viewModel.signIn()
        assertEquals(SignedIn(EMAIL), viewModel.state.value)
    }

    @Test
    fun A8_signIn_withoutConnection_saysSoAndAllowsTryingAgain() {
        val viewModel = viewModel()
        google.authorize = { Authorization.Granted("token") }
        google.email = { throw IOException() }
        viewModel.signIn()
        assertEquals(SignedOut(NO_CONNECTION), viewModel.state.value)

        google.email = { EMAIL }
        viewModel.signIn()
        assertEquals(SignedIn(EMAIL), viewModel.state.value)
    }

    @Test
    fun rejectedToken_isDiscardedAndRequestedAgain() {
        google.authorize = { Authorization.Granted(if ("old" in google.discarded) "new" else "old") }
        google.email = { token -> if (token == "old") throw GoogleApiException(401) else EMAIL }
        assertEquals(SignedIn(EMAIL), viewModel().state.value)
        assertEquals(listOf("old"), google.discarded)
    }

    @Test
    fun tokenRejectedTwice_stopsTrying() {
        val viewModel = viewModel()
        google.authorize = { Authorization.Granted("token") }
        google.email = { throw GoogleApiException(401) }
        viewModel.signIn()
        assertEquals(SignedOut(UNEXPECTED), viewModel.state.value)
        assertEquals(1, google.discarded.size)
    }

    @Test
    fun signIn_withAccessRevokedElsewhere_opensConsent() = runTest {
        val viewModel = viewModel()
        google.authorize = {
            if (google.discarded.isEmpty()) Authorization.Granted("old") else Authorization.ConsentNeeded(google.screen)
        }
        google.email = { throw GoogleApiException(401) }
        viewModel.signIn()
        assertSame(google.screen, viewModel.consentScreens.first())
    }

    private fun viewModel() = SignInViewModel(google, google)
}

private class FakeGoogle : GoogleAccess, AccountReader {
    val screen = object : ConsentScreen {}
    val discarded = mutableListOf<String>()
    var authorize: () -> Authorization = { Authorization.ConsentNeeded(screen) }
    var consent: () -> Authorization = { Authorization.Denied }
    var email: (String) -> String = { EMAIL }

    override suspend fun authorize() = authorize.invoke()
    override suspend fun finishConsent(result: Intent?) = consent()
    override suspend fun discardToken(token: String) { discarded += token }
    override suspend fun email(token: String) = email.invoke(token)
}
