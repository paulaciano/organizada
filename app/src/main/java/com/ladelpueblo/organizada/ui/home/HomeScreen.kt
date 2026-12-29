package com.ladelpueblo.organizada.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.ui.ConfirmDialog
import com.ladelpueblo.organizada.ui.ProblemText
import com.ladelpueblo.organizada.ui.SyncActions
import com.ladelpueblo.organizada.ui.SyncMessages
import com.ladelpueblo.organizada.ui.formatMoney
import com.ladelpueblo.organizada.ui.formatMonth
import com.ladelpueblo.organizada.ui.message
import com.ladelpueblo.organizada.ui.signin.SignInState
import com.ladelpueblo.organizada.ui.signin.SyncState
import com.ladelpueblo.organizada.ui.tryToOpen
import java.time.LocalDate
import java.time.YearMonth

private val MIN_TAB_TEXT = 8.sp

/** Kept while correcting a movement, to come back to the same place. */
class HomeLists(
    val movements: LazyListState,
    val month: LazyListState,
    val category: LazyListState,
    val review: LazyListState,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    account: SignInState.SignedIn,
    sync: SyncState,
    /** Null while loading. */
    list: MovementList?,
    selection: Selection,
    month: MonthView?,
    /** Null while loading. */
    toReview: List<Pair<LocalDate, List<Movement>>>?,
    today: LocalDate,
    lists: HomeLists,
    onSelect: ((Selection) -> Selection) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Movement) -> Unit,
    onImport: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSync: () -> Unit,
    onStartOver: () -> Unit,
) {
    val browser = LocalUriHandler.current
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    val select = { change: (Selection) -> Selection ->
        lists.movements.requestScrollToItem(0)
        onSelect(change)
    }
    val syncSection = @Composable {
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
    val openSpreadsheet = { linkFailed = !browser.tryToOpen(account.spreadsheet.url) }
    val invalidRows = sync.status?.invalidRowList.orEmpty()
    val isMovements = selection.tab == HomeTab.MOVEMENTS
    val isSearching = isMovements && selection.isSearching
    BackHandler(enabled = selection.isSearching || selection.isFiltering || !isMovements) {
        if (isMovements) {
            select { if (it.isSearching) it.closeSearch() else it.clearFilters() }
        } else {
            onSelect { it.copy(tab = HomeTab.MOVEMENTS) }
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            if (isSearching) {
                SearchBar(
                    text = selection.filter.text,
                    onChange = { text -> select { it.copy(filter = it.filter.copy(text = text)) } },
                    onClose = { select { it.closeSearch() } },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        if (isMovements) {
                            TextButton(onClick = { select { it.copy(isSearching = true) } }) {
                                Text(stringResource(R.string.search))
                            }
                        }
                        if (isMovements && !selection.isFiltering) {
                            TextButton(onClick = { select { it.copy(isFiltering = true) } }) {
                                Text(stringResource(R.string.filter))
                            }
                        }
                        HomeMenu(
                            email = account.email,
                            pending = sync.pending,
                            onOpenSpreadsheet = openSpreadsheet,
                            onSync = onSync,
                            onSignOut = onSignOut,
                        )
                    },
                )
            }
        },
        bottomBar = {
            // The keyboard needs the room.
            if (!isSearching) {
                Column {
                    if (selection.tab != HomeTab.REVIEW) AddButton(onAdd)
                    Tabs(selection.tab, toReview.orEmpty().sumOf { it.second.size } + invalidRows.size) { tab -> onSelect { it.copy(tab = tab) } }
                }
            }
        },
    ) { padding ->
        when (selection.tab) {
            HomeTab.MOVEMENTS -> MovementsContent(
                list, selection, today, sync, lists.movements, Modifier.padding(padding), select, onEdit, syncSection,
            )
            HomeTab.MONTH -> MonthContent(
                month, selection, lists.month, Modifier.padding(padding),
                select = {
                    lists.category.requestScrollToItem(0)
                    select(it)
                },
            ) {
                // What works well is told in the other tab.
                if (sync.status?.problem != null) syncSection()
            }
            HomeTab.REVIEW -> ReviewContent(
                toReview, invalidRows, today, lists.review, Modifier.padding(padding), onEdit, openSpreadsheet, onImport,
            ) {
                if (sync.status?.problem != null || linkFailed) syncSection()
            }
        }
    }
}

@Composable
private fun MovementsContent(
    list: MovementList?,
    selection: Selection,
    today: LocalDate,
    sync: SyncState,
    listState: LazyListState,
    modifier: Modifier,
    select: ((Selection) -> Selection) -> Unit,
    onEdit: (Movement) -> Unit,
    syncSection: @Composable () -> Unit,
) {
    LazyColumn(modifier.fillMaxSize(), listState) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!selection.isSearching) syncSection()
                if (selection.isSearching || selection.isFiltering) Filters(selection, list, select)
                if (selection.filter.hasText) {
                    Text(
                        stringResource(R.string.search_every_month),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    MonthSelector(selection.month) { month -> select { it.copy(month = month) } }
                }
                if (list?.isFiltered == true) Summary(list)
            }
        }
        // Not before reading the spreadsheet, which may have some.
        val isRead = sync.status != null && sync.status.problem == null
        if (list != null && list.count == 0 && (list.hasMovements || isRead)) {
            val message = when {
                !list.hasMovements -> R.string.home_empty
                list.isFiltered -> R.string.home_no_matches
                else -> R.string.home_empty_month
            }
            item(key = "empty") { Text(stringResource(message), Modifier.padding(16.dp)) }
        }
        movementDays(list?.days.orEmpty(), today, showsMerchant = selection.filter.hasText, onEdit = onEdit)
    }
}

@Composable
internal fun AddButton(onClick: () -> Unit, modifier: Modifier = Modifier) = Button(
    onClick = onClick,
    modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
) { Text(stringResource(R.string.add_movement), style = MaterialTheme.typography.titleMedium) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(
    selected: HomeTab,
    toReview: Int,
    onSelect: (HomeTab) -> Unit,
) = Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
    SecondaryTabRow(
        selectedTabIndex = selected.ordinal,
        modifier = Modifier.navigationBarsPadding(),
        containerColor = Color.Transparent,
        divider = {},
    ) {
        HomeTab.entries.forEach { tab ->
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        when (tab) {
                            HomeTab.MOVEMENTS -> stringResource(R.string.tab_movements)
                            HomeTab.MONTH -> stringResource(R.string.tab_month)
                            HomeTab.REVIEW ->
                                if (toReview == 0) stringResource(R.string.tab_review)
                                else stringResource(R.string.tab_review_count, toReview)
                        },
                        maxLines = 1,
                        // With large text, a smaller word reads better than a broken one.
                        autoSize = TextAutoSize.StepBased(MIN_TAB_TEXT, LocalTextStyle.current.fontSize),
                    )
                },
            )
        }
    }
}

@Composable
internal fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit) = Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(onClick = { onChange(month.minusMonths(1)) }) {
        Icon(painterResource(R.drawable.ic_previous), stringResource(R.string.month_previous))
    }
    Text(
        formatMonth(month),
        modifier = Modifier.weight(1f).semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    IconButton(onClick = { onChange(month.plusMonths(1)) }) {
        Icon(painterResource(R.drawable.ic_next), stringResource(R.string.month_next))
    }
}

/** How many movements are listed and how much they add up to (M19). */
@Composable
private fun Summary(list: MovementList) = Surface(
    color = MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
) {
    Column(Modifier.padding(12.dp)) {
        Text(
            pluralStringResource(R.plurals.movement_count, list.count, list.count),
            style = MaterialTheme.typography.titleMedium,
        )
        list.totals.forEach {
            val label = when (it.type) {
                MovementType.EXPENSE -> R.string.total_expenses
                MovementType.INCOME -> R.string.total_income
                MovementType.SAVINGS -> R.string.total_savings
            }
            Text(stringResource(label, formatMoney(it.cents, it.currency)))
        }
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
