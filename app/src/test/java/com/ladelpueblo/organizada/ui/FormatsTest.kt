package com.ladelpueblo.organizada.ui

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.movement
import com.ladelpueblo.organizada.ui.home.byDay
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatsTest {
    @Test
    fun M4_amounts_showTheirDirection() {
        val expense = movement("a").copy(cents = 1_250_000)
        val examples = mapOf(
            expense to "$ 12.500",
            expense.copy(cents = 123_456_789) to "$ 1.234.567,89",
            expense.copy(cents = 5) to "$ 0,05",
            expense.copy(cents = -1_500_000) to "−$ 15.000",
            expense.copy(cents = 2_500, currency = Currency.USD) to "US$ 25,00",
            expense.copy(type = MovementType.INCOME) to "+$ 12.500",
            expense.copy(type = MovementType.INCOME, cents = -100) to "−$ 1",
            expense.copy(type = MovementType.SAVINGS) to "$ 12.500",
        )
        assertEquals(examples, examples.mapValues { formatAmount(it.key) })
    }

    @Test
    fun lastEntered_areGroupedByTheirDate() {
        val yesterday = LocalDate.of(2027, 1, 4)
        val entered = listOf(movement("c").copy(date = yesterday), movement("b"), movement("a").copy(date = yesterday))
        assertEquals(
            listOf(LocalDate.of(2027, 1, 5) to listOf("b"), yesterday to listOf("c", "a")),
            byDay(entered).map { (date, movements) -> date to movements.map { it.id } },
        )
    }
}
