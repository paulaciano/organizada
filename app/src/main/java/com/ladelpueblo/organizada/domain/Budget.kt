package com.ladelpueblo.organizada.domain

import java.time.YearMonth

/** A Budget typed by the user. Without one, the Budget of a month is what was paid the month before (B2). */
data class Budget(val month: YearMonth, val category: String, val cents: Long) {
    val key: String get() = budgetKey(month, category)
}

fun budgetKey(month: YearMonth, category: String): String = "$month|$category"

internal fun monthOf(budgetKey: String): YearMonth = YearMonth.parse(budgetKey.substringBefore('|'))

internal fun categoryOf(budgetKey: String): String = budgetKey.substringAfter('|')
