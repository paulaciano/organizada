package com.ladelpueblo.organizada.ui.signin

import android.content.Intent
import com.ladelpueblo.organizada.data.google.AccountReader
import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.ConsentScreen
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SessionDao
import com.ladelpueblo.organizada.data.local.SyncProblem
import com.ladelpueblo.organizada.data.local.SyncStatus
import com.ladelpueblo.organizada.data.spreadsheet.Spreadsheet
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetBootstrap
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetGateway
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetLayout
import com.ladelpueblo.organizada.data.spreadsheet.newSpreadsheetLayout
import com.ladelpueblo.organizada.ui.signin.SignInProblem.ACCESS_NOT_GRANTED
import com.ladelpueblo.organizada.ui.signin.SignInProblem.NO_CONNECTION
import com.ladelpueblo.organizada.ui.signin.SignInProblem.UNEXPECTED
import com.ladelpueblo.organizada.ui.signin.SignInState.SignedIn
import com.ladelpueblo.organizada.ui.signin.SignInState.SignedOut
import java.io.IOException
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

private const val EMAIL = "persona@example.com"
private val SPREADSHEET = Spreadsheet("planilla")

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val google = FakeGoogle()
    private val sessions = FakeSessions()
    private val status = MutableStateFlow<SyncStatus?>(null)
    private var syncs = 0

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun opening_withAccessAlreadyGranted_goesStraightIn() {
        google.authorize = { Authorization.Granted("token") }
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel().state.value)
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
    fun A8_opening_afterTheFirstSignIn_worksWithoutConnection() {
        google.authorize = { Authorization.Granted("token") }
        viewModel()

        google.authorize = { throw IOException() }
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel().state.value)
    }

    @Test
    fun signIn_opensConsentAndGoesInWhenGranted() = runTest {
        val viewModel = viewModel()
        viewModel.signIn()
        assertSame(google.screen, viewModel.consentScreens.first())

        google.consent = { Authorization.Granted("token") }
        viewModel.onConsentResult(null)
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel.state.value)
    }

    @Test
    fun A7_accessNotGranted_explainsAndAllowsTryingAgain() {
        val viewModel = viewModel()
        viewModel.signIn()
        viewModel.onConsentResult(null)
        assertEquals(SignedOut(ACCESS_NOT_GRANTED), viewModel.state.value)

        google.authorize = { Authorization.Granted("token") }
        viewModel.signIn()
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel.state.value)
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
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel.state.value)
    }

    @Test
    fun rejectedToken_isDiscardedAndRequestedAgain() {
        google.authorize = { Authorization.Granted(if ("old" in google.discarded) "new" else "old") }
        google.email = { token -> if (token == "old") throw GoogleApiException(401) else EMAIL }
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel().state.value)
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

    @Test
    fun signingIn_withoutSpreadsheet_showsItIsBeingCreated() = runTest {
        google.authorize = { Authorization.Granted("token") }
        google.existing = null
        val fillStarted = CompletableDeferred<Unit>()
        google.beforeFill = { fillStarted.await() }
        val viewModel = viewModel()
        assertEquals(SignInState.CreatingSpreadsheet, viewModel.state.value)

        fillStarted.complete(Unit)
        assertEquals(SignedIn(EMAIL, SPREADSHEET), viewModel.state.value)
    }

    @Test
    fun opening_withAccessButFailing_saysSo() {
        google.authorize = { Authorization.Granted("token") }
        google.email = { throw IOException() }
        assertEquals(SignedOut(NO_CONNECTION), viewModel().state.value)
    }

    @Test
    fun signOut_revokesAccess() {
        google.authorize = { Authorization.Granted("token") }
        val viewModel = viewModel()
        viewModel.signOut()
        assertEquals(SignedOut(), viewModel.state.value)
        assertEquals(listOf(EMAIL), google.revoked)
        assertNull("Y8", sessions.current)
    }

    @Test
    fun signOut_failing_keepsTheSessionAndSaysSo() {
        google.authorize = { Authorization.Granted("token") }
        google.onRevoke = { throw IOException() }
        val viewModel = viewModel()
        viewModel.signOut()
        assertEquals(SignedIn(EMAIL, SPREADSHEET, NO_CONNECTION), viewModel.state.value)
        assertEquals(Session(EMAIL, SPREADSHEET.id), sessions.current)
    }

    @Test
    fun Y7_goingIn_syncs() {
        google.authorize = { Authorization.Granted("token") }
        viewModel()
        assertEquals(1, syncs)
    }

    @Test
    fun A7_recoveringLostAccess_keepsTheSession_whateverHappens() {
        sessions.current = Session(EMAIL, SPREADSHEET.id)
        google.existing = null
        val viewModel = viewModel()
        viewModel.signIn()
        viewModel.onConsentResult(null)
        assertEquals(SignedIn(EMAIL, SPREADSHEET, ACCESS_NOT_GRANTED), viewModel.state.value)

        google.created = Spreadsheet("otra")
        google.authorize = { Authorization.Granted("token") }
        viewModel.signIn()
        assertEquals("A9: it does not create another one", SignedIn(EMAIL, SPREADSHEET), viewModel.state.value)
        assertEquals(listOf(EMAIL, EMAIL), google.asked)
    }

    @Test
    fun A9_startingOver_createsAnotherSpreadsheet() {
        sessions.current = Session(EMAIL, SPREADSHEET.id)
        google.existing = null
        google.created = Spreadsheet("nueva")
        val viewModel = viewModel()
        google.authorize = { throw IOException() }
        viewModel.startOver()
        assertEquals(Session(EMAIL, SPREADSHEET.id), sessions.current)

        google.authorize = { Authorization.Granted(if (google.discarded.isEmpty()) "old" else "new") }
        google.onRelease = { token -> if (token == "old") throw GoogleApiException(401) }
        viewModel.startOver()
        assertEquals("the old one is let go", listOf(SPREADSHEET), google.released)
        assertEquals(SignedIn(EMAIL, Spreadsheet("nueva")), viewModel.state.value)
        assertEquals(Session(EMAIL, "nueva"), sessions.current)
    }

    @Test
    fun signOut_withAccessAlreadyLost_doesNotNeedGoogle() {
        sessions.current = Session(EMAIL, SPREADSHEET.id)
        status.value = SyncStatus(SyncProblem.ACCESS_LOST)
        google.onRevoke = { throw IOException() }
        val viewModel = viewModel()
        viewModel.signOut()
        assertEquals(SignedOut(), viewModel.state.value)
        assertNull(sessions.current)
    }

    private fun viewModel() = SignInViewModel(
        google,
        google,
        SpreadsheetBootstrap(google) { newSpreadsheetLayout(YearMonth.of(2027, 1)) },
        sessions,
        pendingCount = flowOf(0),
        syncStatus = status,
        scheduler = { syncs++ },
    )
}

private class FakeSessions : SessionDao() {
    var current: Session? = null

    override suspend fun current() = current
    override suspend fun save(session: Session) { current = session }
    override suspend fun deleteMovements() = Unit
    override suspend fun deleteRules() = Unit
    override suspend fun deleteBudgets() = Unit
    override suspend fun deleteStatements() = Unit
    override suspend fun deletePendingChanges() = Unit
    override suspend fun deleteCategories() = Unit
    override suspend fun deletePaymentMethods() = Unit
    override suspend fun deleteSyncStatus() = Unit
    override suspend fun deleteSession() { current = null }
}

private class FakeGoogle : GoogleAccess, AccountReader, SpreadsheetGateway {
    val screen = object : ConsentScreen {}
    val asked = mutableListOf<String?>()
    val discarded = mutableListOf<String>()
    var authorize: () -> Authorization = { Authorization.ConsentNeeded(screen) }
    var consent: () -> Authorization = { Authorization.Denied }
    val revoked = mutableListOf<String>()
    var onRevoke: () -> Unit = {}
    val released = mutableListOf<Spreadsheet>()
    var onRelease: (String) -> Unit = {}
    var existing: Spreadsheet? = SPREADSHEET
    var created = SPREADSHEET
    var beforeFill: suspend () -> Unit = {}
    var email: (String) -> String = { EMAIL }

    override suspend fun authorize(email: String?): Authorization {
        asked += email
        return authorize.invoke()
    }
    override suspend fun finishConsent(result: Intent?) = consent()
    override suspend fun discardToken(token: String) { discarded += token }
    override suspend fun email(token: String) = email.invoke(token)
    override suspend fun revoke(email: String) {
        onRevoke()
        revoked += email
    }
    override suspend fun find(token: String) = existing
    override suspend fun create(token: String) = created
    override suspend fun release(token: String, spreadsheet: Spreadsheet) {
        onRelease(token)
        released += spreadsheet
    }
    override suspend fun isComplete(token: String, spreadsheet: Spreadsheet) = true
    override suspend fun fill(token: String, spreadsheet: Spreadsheet, layout: SpreadsheetLayout) = beforeFill()
}
