package com.ladelpueblo.organizada

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ladelpueblo.organizada.data.google.PendingIntentScreen
import com.ladelpueblo.organizada.ui.WelcomeScreen
import com.ladelpueblo.organizada.ui.entry.EntryScreen
import com.ladelpueblo.organizada.ui.entry.EntryViewModel
import com.ladelpueblo.organizada.ui.signin.SignInState
import com.ladelpueblo.organizada.ui.signin.SignInViewModel
import com.ladelpueblo.organizada.ui.theme.OrganizadaTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val signIn: SignInViewModel by viewModels { SignInViewModel.Factory }
    private val entry: EntryViewModel by viewModels { EntryViewModel.Factory }

    private val consent = registerForActivityResult(StartIntentSenderForResult()) {
        signIn.onConsentResult(it.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openConsentScreens()
        setContent {
            val state by signIn.state.collectAsState()
            val sync by signIn.sync.collectAsState()
            OrganizadaTheme {
                var adding by rememberSaveable { mutableStateOf(false) }
                val catalog by entry.catalog.collectAsState()
                val loaded = catalog
                if (adding && state is SignInState.SignedIn && loaded != null) {
                    val current = entry.entry(loaded)
                    EntryScreen(
                        entry = current,
                        result = entry.result,
                        onChange = entry::change,
                        onSave = { addAnother -> entry.save(current, addAnother) },
                        onResultHandled = entry::resultHandled,
                        onClose = { adding = false },
                    )
                } else {
                    WelcomeScreen(
                        state = state,
                        sync = sync,
                        onAdd = {
                            entry.open()
                            adding = true
                        },
                        onSignIn = signIn::signIn,
                        onSignOut = signIn::signOut,
                        onSync = signIn::syncNow,
                        onStartOver = signIn::startOver,
                    )
                }
            }
        }
    }

    // Also when coming back from the spreadsheet (Y7).
    override fun onStart() {
        super.onStart()
        signIn.syncNow()
    }

    // Only while visible: Android may block a screen opened from the background.
    private fun openConsentScreens() = lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            signIn.consentScreens.collect { screen ->
                if (screen is PendingIntentScreen) {
                    consent.launch(IntentSenderRequest.Builder(screen.pendingIntent.intentSender).build())
                }
            }
        }
    }
}
