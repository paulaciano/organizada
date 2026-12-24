package com.ladelpueblo.organizada.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.ui.signin.SignInProblem
import com.ladelpueblo.organizada.ui.signin.SignInState

@Composable
fun WelcomeScreen(state: SignInState, onSignIn: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .background(colorResource(R.color.plum), RoundedCornerShape(32.dp)),
            )
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
            Text(
                stringResource(R.string.welcome_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (state !is SignInState.SignedOut) {
                val description = stringResource(R.string.sign_in_loading)
                CircularProgressIndicator(Modifier.semantics { contentDescription = description })
            }
            StatusMessages(state)
            if (state is SignInState.SignedOut) {
                Button(onClick = onSignIn) {
                    Text(stringResource(if (state.problem == null) R.string.sign_in else R.string.sign_in_again))
                }
            }
        }
    }
}

/** Always present, so screen readers announce each new message. */
@Composable
private fun StatusMessages(state: SignInState) = Column(
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    when (state) {
        SignInState.CreatingSpreadsheet -> Text(stringResource(R.string.creating_spreadsheet), textAlign = TextAlign.Center)
        is SignInState.SignedOut -> state.problem?.let { ProblemText(it.message) }
        SignInState.Loading, is SignInState.SignedIn -> Unit
    }
}

@Composable
internal fun ProblemText(@StringRes message: Int) = ProblemText(stringResource(message))

@Composable
internal fun ProblemText(message: String) = Text(
    message,
    color = MaterialTheme.colorScheme.error,
    textAlign = TextAlign.Center,
)

internal fun UriHandler.tryToOpen(url: String): Boolean = try {
    openUri(url)
    true
} catch (_: IllegalArgumentException) {
    false
}

internal val SignInProblem.message
    get() = when (this) {
        SignInProblem.ACCESS_NOT_GRANTED -> R.string.problem_access_not_granted
        SignInProblem.NO_CONNECTION -> R.string.problem_no_connection
        SignInProblem.UNEXPECTED -> R.string.problem_unexpected
    }
