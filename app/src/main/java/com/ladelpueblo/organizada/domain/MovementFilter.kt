package com.ladelpueblo.organizada.domain

import java.time.YearMonth

/** Null means any, and [text] looks in every month (M19). */
data class MovementFilter(
    val text: String = "",
    /** [NO_CATEGORY] for the ones without one. */
    val category: String? = null,
    val paymentMethod: String? = null,
    val movementClass: MovementClass? = null,
    val origin: Origin? = null,
    val status: MovementStatus? = null,
) {
    private val words = fold(text).split(' ').filter { it.isNotEmpty() }

    val hasText: Boolean get() = words.isNotEmpty()

    val hasChoices: Boolean get() = withoutChoices() != this

    fun withoutChoices() = MovementFilter(text)

    fun accepts(candidate: SearchableMovement, month: YearMonth): Boolean {
        val movement = candidate.movement
        return (if (hasText) words.all { it in candidate.text } else movement.month == month) &&
            (category == null || category == movement.category.orEmpty()) &&
            (paymentMethod == null || paymentMethod == movement.paymentMethod) &&
            (movementClass == null || movementClass == movement.movementClass) &&
            (origin == null || origin == movement.origin) &&
            (status == null || status == movement.status)
    }

    companion object {
        const val NO_CATEGORY = ""
    }
}

class SearchableMovement(val movement: Movement) {
    // Most movements are listed without ever being searched.
    internal val text by lazy { fold("${movement.detail}\n${movement.merchant}\n${movement.category.orEmpty()}") }
}

data class Total(val type: MovementType, val currency: Currency, val cents: Long)

/** One for each type and currency there is, with the ones in pesos first (M5, M19). */
fun totals(movements: List<Movement>): List<Total> = movements
    .groupBy { it.currency to it.type }
    .map { (key, group) -> Total(key.second, key.first, group.sumOf { it.cents }) }
    .sortedWith(compareBy({ it.currency }, { it.type }))
