package com.ladelpueblo.organizada.domain

import com.ladelpueblo.organizada.movement
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementFilterTest {
    private val january = YearMonth.of(2027, 1)
    private val plumber = movement("plumber").copy(
        month = YearMonth.of(2026, 3),
        category = "Hogar y jardín",
        detail = "Cambio de termotanque",
        merchant = "Plomero Núñez",
    )

    private fun MovementFilter.lists(movement: Movement) = accepts(SearchableMovement(movement), january)

    @Test
    fun M18_withoutAFilter_onlyTheImputedMonthCounts() {
        assertTrue(MovementFilter().lists(movement("a")))
        assertFalse(MovementFilter().lists(movement("a").copy(month = january.plusMonths(1))))
        assertFalse("blank is not a search", MovementFilter(text = "  ").lists(plumber))
    }

    @Test
    fun M19_search_looksInEveryMonthIgnoringCaseAndAccents() {
        listOf("TERMOTANQUE", "nunez", "Jardin", "plómero termo").forEach {
            assertTrue(it, MovementFilter(text = it).lists(plumber))
        }
        assertFalse("all the words", MovementFilter(text = "plomero canilla").lists(plumber))
    }

    @Test
    fun M19_filters_combine() {
        val all = MovementFilter(
            category = "Mascotas",
            paymentMethod = "Efectivo",
            movementClass = MovementClass.VARIABLE,
            origin = Origin.MANUAL,
            status = MovementStatus.OK,
        )
        assertTrue(all.lists(movement("a")))
        listOf(
            all.copy(category = "Salidas"),
            all.copy(paymentMethod = "Mercado Pago"),
            all.copy(movementClass = MovementClass.FIXED),
            all.copy(origin = Origin.STATEMENT),
            all.copy(status = MovementStatus.TO_REVIEW),
            all.copy(text = "termotanque"),
        ).forEach { assertFalse(it.toString(), it.lists(movement("a"))) }
    }

    @Test
    fun M19_movementsWithoutACategory_canBeFiltered() {
        val filter = MovementFilter(category = MovementFilter.NO_CATEGORY)
        assertTrue(filter.lists(movement("a").copy(category = null)))
        assertFalse(filter.lists(movement("a")))
    }

    @Test
    fun M19_totals_keepTypesAndCurrenciesApart() {
        val expense = movement("a").copy(cents = 1_000)
        val listed = listOf(
            expense.copy(currency = Currency.USD, cents = 2_500),
            expense.copy(type = MovementType.SAVINGS, cents = 300),
            expense.copy(type = MovementType.INCOME, cents = 9_000),
            expense,
            expense.copy(cents = -400),
        )
        assertEquals(
            listOf(
                Total(MovementType.EXPENSE, Currency.ARS, 600),
                Total(MovementType.INCOME, Currency.ARS, 9_000),
                Total(MovementType.SAVINGS, Currency.ARS, 300),
                Total(MovementType.EXPENSE, Currency.USD, 2_500),
            ),
            totals(listed),
        )
    }
}
