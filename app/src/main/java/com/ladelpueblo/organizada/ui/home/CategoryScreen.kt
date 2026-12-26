package com.ladelpueblo.organizada.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.CategoryMonth
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementFilter
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.hasBudgetColumns
import com.ladelpueblo.organizada.ui.ProblemText
import com.ladelpueblo.organizada.ui.entry.Amount
import com.ladelpueblo.organizada.ui.entry.ThousandsTransformation
import com.ladelpueblo.organizada.ui.formatMonth
import com.ladelpueblo.organizada.ui.monthName
import com.ladelpueblo.organizada.ui.symbol
import java.time.LocalDate
import java.time.YearMonth

/** The movements of a category in a month, and its Budget. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    name: String,
    month: MonthView?,
    today: LocalDate,
    listState: LazyListState,
    failed: Boolean,
    onChangeBudget: (YearMonth, category: String, cents: Long?) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Movement) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (name == MovementFilter.NO_CATEGORY) stringResource(R.string.without_category) else name)
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.category_close))
                    }
                },
            )
        },
        bottomBar = { AddButton(onAdd, Modifier.navigationBarsPadding()) },
    ) { padding ->
        val summary = month?.summary ?: return@Scaffold
        val movements = remember(summary, name) { summary.movementsOf(name) }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), listState) {
            item(key = "header") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(formatMonth(summary.month), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (failed) ProblemText(R.string.budget_failed)
                    summary.category(name)?.let { category ->
                        BudgetCard(category, summary.month, month.whyBudgetIsFixed(name, today)) { onChangeBudget(summary.month, name, it) }
                    }
                    if (movements.isEmpty()) Text(stringResource(R.string.home_empty_month))
                }
            }
            movementDays(movements.groupBy { it.date }.toList(), today, showsCategory = false, onEdit = onEdit)
        }
    }
}

/** Null if the Budget can be changed (B3). */
internal fun MonthView.whyBudgetIsFixed(category: String, today: LocalDate): Int? = when {
    category !in withBudgetRow -> R.string.budget_no_row
    !hasBudgetColumns(summary.month, YearMonth.from(today)) -> R.string.budget_far_month
    else -> null
}

@Composable
private fun BudgetCard(
    category: CategoryMonth,
    month: YearMonth,
    /** Why the Budget cannot be changed, if so. */
    reason: Int?,
    onChange: (Long?) -> Unit,
) = OutlinedCard(Modifier.fillMaxWidth()) {
    var changing by rememberSaveable { mutableStateOf(false) }
    val progress = category.progress
    val type = category.category.group.type
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (type == MovementType.EXPENSE) {
            Text(
                if (progress.left < 0) {
                    stringResource(R.string.budget_over, pesos(-progress.left))
                } else {
                    stringResource(R.string.budget_left, pesos(progress.left))
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            ProgressBar(progress)
        }
        val text = when (type) {
            MovementType.EXPENSE -> R.string.budget_spent
            MovementType.INCOME -> R.string.budget_earned
            MovementType.SAVINGS -> R.string.budget_saved
        }
        Text(stringResource(text, pesos(progress.real), pesos(progress.budget)))
        if (reason == null) {
            TextButton(onClick = { changing = true }) { Text(stringResource(R.string.budget_change)) }
        } else {
            Text(
                stringResource(reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (changing) BudgetDialog(category, month, onChange) { changing = false }
}

@Composable
private fun BudgetDialog(category: CategoryMonth, month: YearMonth, onChange: (Long?) -> Unit, onDismiss: () -> Unit) {
    // The one it had when opened: a sync may change it meanwhile.
    val initial = rememberSaveable { category.progress.budget }
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(selected(initial)) }
    var backToDefault by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.budget_title, category.category.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(
                    value = field,
                    onValueChange = {
                        if (it.text != field.text) backToDefault = false
                        field = cleaned(it)
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text(formatMonth(month)) },
                    prefix = { Text(symbol(Currency.ARS) + " ") },
                    visualTransformation = ThousandsTransformation,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    singleLine = true,
                )
                val before = when (category.category.group.type) {
                    MovementType.EXPENSE -> R.string.budget_before_expense
                    MovementType.INCOME -> R.string.budget_before_income
                    MovementType.SAVINGS -> R.string.budget_before_savings
                }
                Text(stringResource(before, monthName(month.minusMonths(1)), pesos(category.defaultBudget)))
                TextButton(onClick = {
                    field = selected(category.defaultBudget)
                    backToDefault = true
                }) { Text(stringResource(R.string.budget_use_default)) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = field.text.isNotEmpty(),
                onClick = {
                    onDismiss()
                    // Saving it as it was does not turn the default one into a typed one.
                    val cents = Amount(field.text).cents
                    if (backToDefault) onChange(null) else if (cents != initial) onChange(cents)
                },
            ) { Text(stringResource(R.string.entry_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** All selected, so typing replaces it. */
private fun selected(cents: Long): TextFieldValue = Amount.of(cents).digits.let { TextFieldValue(it, TextRange(0, it.length)) }

private fun cleaned(typed: TextFieldValue): TextFieldValue {
    val digits = Amount().typed(typed.text).digits
    if (digits == typed.text) return typed
    val cursor = typed.selection.end + digits.length - typed.text.length
    return TextFieldValue(digits, TextRange(cursor.coerceIn(0, digits.length)))
}
