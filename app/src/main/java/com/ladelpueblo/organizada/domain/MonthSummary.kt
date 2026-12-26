package com.ladelpueblo.organizada.domain

import java.time.YearMonth

/** A Budget and what was really paid, in cents of pesos. */
data class Progress(val budget: Long, val real: Long) {
    /** Negative if it went over (B9). */
    val left: Long get() = budget - real

    /** How much of the Budget is used, from 0 to 1. */
    val used: Float
        get() = when {
            real <= 0 -> 0f
            real >= budget -> 1f
            else -> (real.toDouble() / budget).toFloat()
        }

    operator fun plus(other: Progress) = Progress(budget + other.budget, real + other.real)
}

/** [defaultBudget] is what was paid the month before (B2), even if the user typed another. */
data class CategoryMonth(val category: Category, val progress: Progress, val defaultBudget: Long) {
    val isInUse: Boolean get() = progress.budget != 0L || progress.real != 0L
}

data class GroupMonth(val group: CategoryGroup, val categories: List<CategoryMonth>) {
    val total: Progress = categories.map { it.progress }.fold(Progress(0, 0), Progress::plus)
}

/** Everything the Month view shows, computed like the Presupuesto tab (B7). */
class MonthSummary(
    val month: YearMonth,
    val groups: List<GroupMonth>,
    /** Pesos in movements without a category (B4). */
    val uncategorized: Long,
    /** Cents of a dollar for each category that has any, with the ones without a category as null (B6). */
    val dollars: List<Pair<String?, Long>>,
    private val movements: List<Movement>,
) {
    /** What there is to spend and what was spent, with the expenses without a category (B8). */
    val spending: Progress = groups.filter { it.group.type == MovementType.EXPENSE }
        .map { it.total }
        .fold(Progress(0, uncategorized), Progress::plus)

    fun category(name: String): CategoryMonth? = groups.flatMap { it.categories }.find { it.category.name == name }

    /** [name] is [MovementFilter.NO_CATEGORY] for the ones without one. */
    fun movementsOf(name: String): List<Movement> = movements.filter { it.category.orEmpty() == name }
}

/** @param typedBudgets by key, the Budgets that do not follow the month before (B3). */
fun monthSummary(
    month: YearMonth,
    movements: List<Movement>,
    categories: List<Category>,
    typedBudgets: Map<String, Long>,
): MonthSummary {
    val ofMonth = movements.filter { it.month == month }
    val pesos = ofMonth.sumByCategory { it.currency == Currency.ARS }
    val dollars = ofMonth.sumByCategory { it.currency == Currency.USD }
    val before = movements.filter { it.month == month.minusMonths(1) }
        .sumByCategory { it.currency == Currency.ARS && it.movementClass != MovementClass.ONE_OFF }
    val groups = CategoryGroup.entries.map { group ->
        GroupMonth(
            group,
            categories.filter { it.group == group }.map { category ->
                val default = (before[category.name] ?: 0).coerceAtLeast(0)
                val budget = typedBudgets[budgetKey(month, category.name)] ?: default
                CategoryMonth(category, Progress(budget, pesos[category.name] ?: 0), default)
            },
        )
    }
    return MonthSummary(
        month = month,
        groups = groups,
        uncategorized = pesos[null] ?: 0,
        dollars = (categories.map { it.name } + null).mapNotNull { name -> dollars[name]?.let { name to it } },
        movements = ofMonth,
    )
}

private fun List<Movement>.sumByCategory(condition: (Movement) -> Boolean): Map<String?, Long> =
    filter(condition).groupBy { it.category }.mapValues { (_, group) -> group.sumOf { it.cents } }
