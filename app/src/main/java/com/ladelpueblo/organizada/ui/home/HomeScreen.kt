package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.ui.ConfirmDialog
import com.ladelpueblo.organizada.ui.ProblemText
import com.ladelpueblo.organizada.ui.SyncActions
import com.ladelpueblo.organizada.ui.SyncMessages
import com.ladelpueblo.organizada.ui.dateText
import com.ladelpueblo.organizada.ui.formatAmount
import com.ladelpueblo.organizada.ui.message
import com.ladelpueblo.organizada.ui.signin.SignInState
import com.ladelpueblo.organizada.ui.signin.SyncState
import com.ladelpueblo.organizada.ui.tryToOpen
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    account: SignInState.SignedIn,
    sync: SyncState,
    /** Null while loading. */
    movements: List<Movement>?,
    today: LocalDate,
    listState: LazyListState,
    onAdd: () -> Unit,
    onEdit: (Movement) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSync: () -> Unit,
    onStartOver: () -> Unit,
) {
    val browser = LocalUriHandler.current
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    HomeMenu(
                        email = account.email,
                        pending = sync.pending,
                        onOpenSpreadsheet = { linkFailed = !browser.tryToOpen(account.spreadsheet.url) },
                        onSync = onSync,
                        onSignOut = onSignOut,
                    )
                },
            )
        },
        bottomBar = {
            Button(
                onClick = onAdd,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth(),
            ) { Text(stringResource(R.string.add_movement), style = MaterialTheme.typography.titleMedium) }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), listState) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Always present, so screen readers announce each new message.
                    Column(
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SyncMessages(sync)
                        account.problem?.let { ProblemText(it.message) }
                        if (linkFailed) ProblemText(R.string.problem_cannot_open)
                    }
                    SyncActions(sync, onSignIn, onSync, onStartOver)
                }
            }
            // Not before reading the spreadsheet, which may have some.
            if (movements?.isEmpty() == true && sync.status != null && sync.status.problem == null) {
                item { Text(stringResource(R.string.home_empty), Modifier.padding(16.dp)) }
            }
            byDay(movements.orEmpty()).forEach { (date, ofThatDay) ->
                item(key = date.toString()) {
                    Text(
                        dateText(date, today),
                        modifier = Modifier
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                            .semantics { heading() },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(ofThatDay, key = { it.id }) { MovementItem(it) { onEdit(it) } }
            }
        }
    }
}

/** The last ones entered, whatever their date, shown from the latest day to the earliest. */
internal fun byDay(movements: List<Movement>): List<Pair<LocalDate, List<Movement>>> =
    movements.groupBy { it.date }.toList().sortedByDescending { (date, _) -> date }

@Composable
private fun MovementItem(movement: Movement, onClick: () -> Unit) {
    val category = movement.category ?: stringResource(R.string.without_category)
    val title = movement.detail.ifBlank { movement.merchant }.ifBlank { category }
    val subtitle = listOf(category, movement.paymentMethod).filter { it.isNotBlank() && it != title }
    Column(Modifier.clickable(onClickLabel = stringResource(R.string.entry_edit_title), onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatAmount(movement),
                style = MaterialTheme.typography.bodyLarge,
                color = if (movement.type == MovementType.INCOME && movement.cents > 0) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun HomeMenu(
    email: String,
    pending: Int,
    onOpenSpreadsheet: () -> Unit,
    onSync: () -> Unit,
    onSignOut: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var signingOut by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun Option(label: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = {
            open = false
            onClick()
        },
    )
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.home_menu))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Option(R.string.open_spreadsheet, onOpenSpreadsheet)
            Option(R.string.sync_now, onSync)
            HorizontalDivider()
            Text(
                stringResource(R.string.signed_in_as, email),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Asks first only when something would be lost (Y8).
            Option(R.string.sign_out) { if (pending == 0) onSignOut() else signingOut = true }
        }
    }
    if (signingOut) {
        ConfirmDialog(
            question = stringResource(R.string.sign_out_question),
            warning = pluralStringResource(R.plurals.sign_out_warning, pending, pending),
            confirm = stringResource(R.string.sign_out),
            onDismiss = { signingOut = false },
            onConfirm = onSignOut,
        )
    }
}
