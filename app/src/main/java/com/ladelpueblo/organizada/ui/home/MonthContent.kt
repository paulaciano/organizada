package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.CategoryMonth
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.GroupMonth
import com.ladelpueblo.organizada.domain.MonthSummary
import com.ladelpueblo.organizada.domain.MovementFilter
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Progress
import com.ladelpueblo.organizada.ui.formatMoney

/** What is left to spend first, and income, savings and dollars last (B8). */
@Composable
internal fun MonthContent(
    month: MonthView?,
    selection: Selection,
    listState: LazyListState,
    modifier: Modifier,
    select: ((Selection) -> Selection) -> Unit,
    syncSection: @Composable () -> Unit,
) = LazyColumn(modifier.fillMaxSize(), listState) {
    item(key = "header") {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            syncSection()
            MonthSelector(selection.month) { chosen -> select { it.copy(month = chosen) } }
        }
    }
    val summary = month?.summary ?: return@LazyColumn
    if (summary.groups.all { it.categories.isEmpty() }) {
        item(key = "empty") { Text(stringResource(R.string.entry_no_categories), Modifier.padding(16.dp)) }
        return@LazyColumn
    }
    val open = { name: String -> select { it.copy(openCategory = name) } }
    val showsAll = selection.showsEveryCategory
    item(key = "spending") { Spending(summary.spending) }
    summary.groups.filter { it.group.type == MovementType.EXPENSE }.forEach { group ->
        val shown = group.shown(showsAll)
        if (shown.isNotEmpty()) {
            item(key = group.group) { SectionTitle(group.group.label) { Left(group.total) } }
            items(shown, key = { "category ${it.category.name}" }) { CategoryItem(it) { open(it.category.name) } }
        }
    }
    if (summary.uncategorized != 0L) {
        item(key = "uncategorized") {
            AmountRow(stringResource(R.string.without_category), formatMoney(summary.uncategorized, Currency.ARS)) {
                open(MovementFilter.NO_CATEGORY)
            }
        }
    }
    item(key = "all") {
        TextButton(
            onClick = { select { it.copy(showsEveryCategory = !showsAll) } },
            modifier = Modifier.padding(horizontal = 4.dp),
        ) { Text(stringResource(if (showsAll) R.string.month_fewer_categories else R.string.month_all_categories)) }
    }
    incomeAndSavings(summary, showsAll, open)
    if (summary.dollars.isNotEmpty()) {
        item(key = "dollars") { SectionTitle(stringResource(R.string.month_dollars)) }
        items(summary.dollars, key = { (name, _) -> "USD ${name.orEmpty()}" }) { (name, cents) ->
            AmountRow(name ?: stringResource(R.string.without_category), formatMoney(cents, Currency.USD)) {
                open(name ?: MovementFilter.NO_CATEGORY)
            }
        }
    }
}

private fun LazyListScope.incomeAndSavings(summary: MonthSummary, showsAll: Boolean, open: (String) -> Unit) {
    item(key = "income and savings") { SectionTitle(stringResource(R.string.month_income_and_savings)) }
    summary.groups.filter { it.group.type != MovementType.EXPENSE }.forEach { group ->
        item(key = group.group) { ProgressRow(group.group.label, group.total) }
        if (showsAll) {
            items(group.shown(all = true), key = { "category ${it.category.name}" }) {
                ProgressRow(it.category.name, it.progress, isPart = true) { open(it.category.name) }
            }
        }
    }
}

/** Inactive ones only while they still have something (M9). */
private fun GroupMonth.shown(all: Boolean) = categories.filter { it.isInUse || (all && it.category.active) }

@Composable
private fun Spending(progress: Progress) = Surface(
    color = MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val isOver = progress.left < 0
        Text(stringResource(if (isOver) R.string.month_over else R.string.month_left))
        Text(
            formatMoney(if (isOver) -progress.left else progress.left, Currency.ARS),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
        )
        ProgressBar(progress, track = MaterialTheme.colorScheme.surface)
        Text(
            stringResource(R.string.month_spent, pesos(progress.real), pesos(progress.budget)),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SectionTitle(text: String, end: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        text,
        modifier = Modifier.weight(1f).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    end()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryItem(category: CategoryMonth, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    // With large text, the amount goes below instead of breaking the name.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(category.category.name, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Left(category.progress)
    }
    ProgressBar(category.progress)
    Text(
        stringResource(R.string.budget_spent, pesos(category.progress.real), pesos(category.progress.budget)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** B9 */
@Composable
private fun Left(progress: Progress) {
    val isOver = progress.left < 0
    Text(
        if (isOver) {
            stringResource(R.string.budget_over, pesos(-progress.left))
        } else {
            stringResource(R.string.budget_left, pesos(progress.left))
        },
        style = MaterialTheme.typography.labelLarge,
        color = if (isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

/** The text next to it already says the same. */
@Composable
internal fun ProgressBar(progress: Progress, track: Color = MaterialTheme.colorScheme.surfaceVariant) =
    LinearProgressIndicator(
        progress = { progress.used },
        modifier = Modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics {},
        color = if (progress.left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = track,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )

@Composable
private fun ProgressRow(name: String, progress: Progress, isPart: Boolean = false, onClick: (() -> Unit)? = null) =
    AmountRow(name, pesos(progress.real), stringResource(R.string.month_of_budget, pesos(progress.budget)), isPart, onClick)

@Composable
private fun AmountRow(
    name: String,
    amount: String,
    detail: String? = null,
    isPart: Boolean = false,
    onClick: (() -> Unit)? = null,
) = Column(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (isPart) 32.dp else 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Column(horizontalAlignment = Alignment.End) {
            Text(
                amount,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isPart) null else FontWeight.SemiBold,
            )
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

internal fun pesos(cents: Long) = formatMoney(cents, Currency.ARS)
