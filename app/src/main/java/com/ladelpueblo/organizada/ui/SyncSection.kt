package com.ladelpueblo.organizada.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.data.local.SyncProblem
import com.ladelpueblo.organizada.ui.signin.SyncState

@Composable
fun SyncMessages(sync: SyncState) {
    val status = sync.status
    when (status?.problem) {
        SyncProblem.ACCESS_LOST -> ProblemText(R.string.sync_access_lost)
        SyncProblem.SPREADSHEET_MISSING -> ProblemText(R.string.sync_spreadsheet_missing)
        SyncProblem.SPREADSHEET_CHANGED ->
            ProblemText(stringResource(R.string.sync_spreadsheet_changed, status.detail.orEmpty()))
        SyncProblem.UNEXPECTED -> ProblemText(R.string.sync_unexpected)
        null -> Unit
    }
    when {
        sync.pending > 0 -> QuietText(pluralStringResource(R.plurals.sync_pending, sync.pending, sync.pending))
        status != null && status.problem == null -> QuietText(stringResource(R.string.sync_done))
    }
    if (status != null && status.invalidRows > 0) {
        ProblemText(
            pluralStringResource(R.plurals.sync_invalid_rows, status.invalidRows, status.invalidRows, status.detail.orEmpty()),
        )
    }
}

@Composable
fun SyncActions(problem: SyncProblem?, onSignIn: () -> Unit, onSync: () -> Unit, onStartOver: () -> Unit) {
    when (problem) {
        null -> Unit
        SyncProblem.ACCESS_LOST -> Button(onClick = onSignIn) { Text(stringResource(R.string.sync_sign_in_again)) }
        SyncProblem.SPREADSHEET_CHANGED, SyncProblem.UNEXPECTED ->
            Button(onClick = onSync) { Text(stringResource(R.string.sync_now)) }
        SyncProblem.SPREADSHEET_MISSING -> {
            Button(onClick = onSync) { Text(stringResource(R.string.sync_restored)) }
            ConfirmedTextButton(
                label = stringResource(R.string.sync_start_over),
                question = stringResource(R.string.sync_start_over_question),
                warning = stringResource(R.string.sync_start_over_warning),
                onConfirm = onStartOver,
            )
        }
    }
}

/** Asks first only when something would be lost (Y8). */
@Composable
fun SignOutButton(pending: Int, onSignOut: () -> Unit) = ConfirmedTextButton(
    label = stringResource(R.string.sign_out),
    question = stringResource(R.string.sign_out_question),
    warning = if (pending == 0) null else pluralStringResource(R.plurals.sign_out_warning, pending, pending),
    onConfirm = onSignOut,
)

/** Without a [warning] it does not ask. */
@Composable
private fun ConfirmedTextButton(label: String, question: String, warning: String?, onConfirm: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { if (warning == null) onConfirm() else asking = true }) { Text(label) }
    if (asking && warning != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(question) },
            text = { Text(warning) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onConfirm()
                }) { Text(label) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun QuietText(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
