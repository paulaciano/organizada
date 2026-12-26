package com.ladelpueblo.organizada.domain

import java.time.YearMonth

private const val MONTHS_AWAY = 12L

/** A Budget typed by the user. Without one, the Budget of a month is what was paid the month before (B2). */
data class Budget(val month: YearMonth, val category: String, val cents: Long) {
    val key: String get() = budgetKey(month, category)
}

fun budgetKey(month: YearMonth, category: String): String = "$month|$category"

/** The months that can get columns in the spreadsheet: farther ones are usually a mistyped date (B1). */
fun hasBudgetColumns(month: YearMonth, current: YearMonth): Boolean =
    month in current.minusMonths(MONTHS_AWAY)..current.plusMonths(MONTHS_AWAY)

internal fun monthOf(budgetKey: String): YearMonth = YearMonth.parse(budgetKey.substringBefore('|'))

internal fun categoryOf(budgetKey: String): String = budgetKey.substringAfter('|')
