package com.ladelpueblo.organizada

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ladelpueblo.organizada.data.google.PendingIntentScreen
import com.ladelpueblo.organizada.ui.WelcomeScreen
import com.ladelpueblo.organizada.ui.signin.SignInViewModel
import com.ladelpueblo.organizada.ui.theme.OrganizadaTheme

class MainActivity : ComponentActivity() {
    private val signIn: SignInViewModel by viewModels { SignInViewModel.Factory }

    private val consent = registerForActivityResult(StartIntentSenderForResult()) {
        signIn.onConsentResult(it.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by signIn.state.collectAsState()
            LaunchedEffect(Unit) {
                signIn.consentScreens.collect { screen ->
                    if (screen is PendingIntentScreen) {
                        consent.launch(IntentSenderRequest.Builder(screen.pendingIntent.intentSender).build())
                    }
                }
            }
            OrganizadaTheme {
                WelcomeScreen(state, onSignIn = signIn::signIn, onSignOut = signIn::signOut)
            }
        }
    }
}
