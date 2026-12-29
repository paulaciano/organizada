package com.ladelpueblo.organizada.ui.statement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.statement.DIFFERENCE_MERCHANT
import com.ladelpueblo.organizada.domain.statement.SameExpense
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.domain.statement.StatementLine
import com.ladelpueblo.organizada.ui.Choice
import com.ladelpueblo.organizada.ui.ConfirmDialog
import com.ladelpueblo.organizada.ui.ProblemText
import com.ladelpueblo.organizada.ui.formatAmount
import com.ladelpueblo.organizada.ui.formatDate
import com.ladelpueblo.organizada.ui.formatMoney
import com.ladelpueblo.organizada.ui.monthName
import java.time.YearMonth

/** What a statement has, before saving it (S17). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementScreen(
    state: ImportState,
    saveFailed: Boolean,
    onChooseCard: (String) -> Unit,
    onAnswer: (manualId: String, isSame: Boolean) -> Unit,
    onSave: (StatementImport) -> Unit,
    onPickAnother: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val import = (state as? ImportState.Preview)?.import
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(import?.let { stringResource(R.string.import_title_card, it.card) } ?: stringResource(R.string.import_title))
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.category_close))
                    }
                },
            )
        },
        bottomBar = { if (state is ImportState.Preview) SaveBar(import, saveFailed, onSave, onClose) },
    ) { padding ->
        when (state) {
            is ImportState.Preview -> Preview(state, Modifier.padding(padding), onChooseCard, onAnswer)
            is ImportState.Failed -> Message(Modifier.padding(padding)) {
                ProblemText(state.problem.message)
                Button(onClick = onPickAnother) { Text(stringResource(R.string.import_pick_another)) }
            }
            ImportState.Reading, ImportState.Closed -> Message(Modifier.padding(padding)) {
                CircularProgressIndicator()
                Text(stringResource(R.string.import_reading))
            }
        }
    }
}

private val ImportProblem.message
    get() = when (this) {
        ImportProblem.PROTECTED -> R.string.import_protected
        ImportProblem.NOT_SUPPORTED -> R.string.import_not_supported
        ImportProblem.UNREADABLE -> R.string.import_unreadable
        ImportProblem.NOT_A_PDF -> R.string.import_not_a_pdf
        ImportProblem.CANNOT_OPEN -> R.string.import_cannot_open
    }

@Composable
private fun Message(modifier: Modifier, content: @Composable () -> Unit) = Column(
    modifier.fillMaxSize().padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) { content() }

@Composable
private fun SaveBar(
    import: StatementImport?,
    failed: Boolean,
    onSave: (StatementImport) -> Unit,
    onClose: () -> Unit,
) = Column(
    Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    var replacing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        if (failed) ProblemText(R.string.entry_failed)
        if (import?.canSave == false) QuietText(stringResource(R.string.import_answer_first))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
        Button(
            onClick = { if (import != null) if (import.isReplacement) replacing = true else onSave(import) },
            enabled = import?.canSave == true,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.entry_save), style = MaterialTheme.typography.titleMedium) }
    }
    if (replacing && import != null) {
        ConfirmDialog(
            question = stringResource(R.string.import_replace_question),
            warning = stringResource(R.string.import_replace_warning),
            confirm = stringResource(R.string.import_replace),
            onDismiss = { replacing = false },
            onConfirm = { onSave(import) },
        )
    }
}

@Composable
private fun Preview(
    preview: ImportState.Preview,
    modifier: Modifier,
    onChooseCard: (String) -> Unit,
    onAnswer: (manualId: String, isSame: Boolean) -> Unit,
) = LazyColumn(modifier.fillMaxSize()) {
    val import = preview.import
    item(key = "header") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            CardChoice(preview.cards, import?.card, onChooseCard)
            Dates(preview.statement)
            Totals(preview.statement)
        }
    }
    if (import != null) {
        items(import.questions, key = { "same " + it.manual.id }) { question ->
            SameExpenseCard(question) { onAnswer(question.manual.id, it) }
        }
        item(key = "count") { Count(import) }
        // What is still missing goes first. The sort keeps the order of the statement for the rest.
        val order = compareBy<Movement>({ it.merchant != DIFFERENCE_MERCHANT }, { it.status != MovementStatus.TO_REVIEW })
        items(import.movements.sortedWith(order)) { Line(it) }
    }
    if (preview.statement.ignored.isNotEmpty()) {
        item(key = "ignored") { Ignored(preview.statement.ignored) }
    }
}

@Composable
private fun CardChoice(cards: List<String>, chosen: String?, onChoose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.import_card))
            Box {
                Choice(chosen ?: stringResource(R.string.import_choose_card), selected = chosen != null, opensMenu = true) {
                    open = true
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    cards.forEach { name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                open = false
                                if (name != chosen) onChoose(name)
                            },
                        )
                    }
                }
            }
        }
        if (cards.isEmpty()) ProblemText(R.string.import_no_cards)
    }
}

@Composable
private fun Dates(statement: Statement) = Column {
    Text(stringResource(R.string.import_dates, formatDate(statement.closing), formatDate(statement.due)))
    val month = YearMonth.from(statement.due)
    Text(
        stringResource(R.string.import_month, "${monthName(month)} ${month.year}"),
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Totals(statement: Statement) = Surface(
    color = MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth(),
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.import_total))
        Text(amounts(statement.balance), style = MaterialTheme.typography.titleLarge)
        if (statement.differences.isEmpty()) {
            Text(stringResource(R.string.import_matches))
        } else {
            Text(
                stringResource(R.string.import_difference, amounts(statement.differences)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** As in `$ 150.000 y US$ 10,00`. Dollars only if there are some. */
@Composable
private fun amounts(totals: Map<Currency, Long>): String {
    val shown = totals.filter { (_, cents) -> cents != 0L }.ifEmpty { mapOf(Currency.ARS to 0L) }
    return shown.map { (currency, cents) -> formatMoney(cents, currency) }.joinToString(stringResource(R.string.import_and))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SameExpenseCard(question: SameExpense, onAnswer: (Boolean) -> Unit) = Surface(
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.import_same_question),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Expense(R.string.import_same_statement, question.line, question.line.merchant)
        with(question.manual) {
            val category = category ?: stringResource(R.string.without_category)
            Expense(
                R.string.import_same_manual, this,
                title = detail.ifBlank { merchant }.ifBlank { category },
                others = listOf(paymentMethod, category),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.import_same_yes), question.isSame == true) { onAnswer(true) }
            Choice(stringResource(R.string.import_same_no), question.isSame == false) { onAnswer(false) }
        }
        Text(stringResource(R.string.import_same_hint), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Expense(from: Int, movement: Movement, title: String, others: List<String> = emptyList()) = Column {
    Text(stringResource(from), style = MaterialTheme.typography.bodySmall)
    Text(title, fontWeight = FontWeight.SemiBold)
    val facts = listOf(formatDate(movement.date), formatAmount(movement)) + others.filter { it.isNotBlank() && it != title }
    Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Count(import: StatementImport) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp).semantics(mergeDescendants = true) { heading() },
    horizontalArrangement = Arrangement.SpaceBetween,
) {
    val count = import.movements.size
    Text(pluralStringResource(R.plurals.movement_count, count, count), style = MaterialTheme.typography.titleMedium)
    if (import.toReview > 0) {
        Text(stringResource(R.string.import_to_review, import.toReview), color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
private fun Line(movement: Movement) = Column(Modifier.padding(horizontal = 16.dp)) {
    val needsReview = movement.status == MovementStatus.TO_REVIEW
    val facts = listOfNotNull(
        movement.category ?: stringResource(R.string.without_category),
        movement.installment?.let { stringResource(R.string.import_installment, it) },
        if (needsReview) stringResource(R.string.tab_review) else null,
    )
    AmountRow(movement.merchant, formatAmount(movement), facts.joinToString(" · "), stands = needsReview)
    HorizontalDivider()
}

@Composable
private fun Ignored(lines: List<StatementLine>) = Column(Modifier.padding(16.dp)) {
    QuietText(stringResource(R.string.import_ignored))
    lines.forEach { AmountRow(it.merchant, formatMoney(it.cents, it.currency)) }
}

@Composable
private fun AmountRow(title: String, amount: String, subtitle: String? = null, stands: Boolean = false) = Row(
    Modifier.fillMaxWidth().padding(vertical = if (subtitle == null) 4.dp else 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(title)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (stands) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Text(amount)
}

@Composable
private fun QuietText(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
