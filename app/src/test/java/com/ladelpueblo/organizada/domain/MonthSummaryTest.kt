package com.ladelpueblo.organizada.domain

import com.ladelpueblo.organizada.movement
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthSummaryTest {
    private val january = YearMonth.of(2027, 1)
    private val december = january.minusMonths(1)

    private fun summary(vararg movements: Movement, typed: Map<String, Long> = emptyMap()) =
        monthSummary(january, movements.toList(), defaultCategories, typed)

    private fun paid(category: String?, cents: Long, month: YearMonth = january) =
        movement("$category $cents $month").copy(category = category, cents = cents, month = month)

    @Test
    fun B2_budget_isWhatWasPaidTheMonthBeforeWithoutTheOneOffs() {
        val summary = summary(
            paid("Mascotas", 5_000, december),
            paid("Mascotas", -1_000, december),
            paid("Mascotas", 9_000, december).copy(movementClass = MovementClass.ONE_OFF),
            paid("Mascotas", 7_000, december).copy(currency = Currency.USD),
            paid("Mascotas", 8_000, december.minusMonths(1)),
            paid("Salidas", -2_000, december),
        )
        assertEquals(Progress(4_000, 0), summary.category("Mascotas")?.progress)
        assertEquals("never below zero", Progress(0, 0), summary.category("Salidas")?.progress)
    }

    @Test
    fun B3_typedBudget_replacesTheDefaultOneOnlyInItsMonth() {
        val before = paid("Mascotas", 5_000, december)
        val typed = summary(before, typed = mapOf(budgetKey(january, "Mascotas") to 0)).category("Mascotas")!!
        assertEquals(0L, typed.progress.budget)
        assertEquals("to go back to it", 5_000L, typed.defaultBudget)
        val other = summary(before, typed = mapOf(budgetKey(december, "Mascotas") to 9_000)).category("Mascotas")!!
        assertEquals(5_000L, other.progress.budget)
    }

    @Test
    fun B4_real_countsEveryMovementOfTheMonthInPesos() {
        val summary = summary(
            paid("Mascotas", 5_000),
            paid("Mascotas", 3_000).copy(status = MovementStatus.TO_REVIEW),
            paid("Mascotas", 2_000).copy(movementClass = MovementClass.ONE_OFF),
            paid("Mascotas", -1_000),
            paid("Mascotas", 700).copy(currency = Currency.USD),
            paid(null, 400),
        )
        assertEquals(9_000L, summary.category("Mascotas")?.progress?.real)
        assertEquals(400L, summary.uncategorized)
    }

    @Test
    fun B6_dollars_goApartInTheOrderOfTheCategories() {
        fun usd(category: String?, cents: Long) = paid(category, cents).copy(currency = Currency.USD)
        val summary = summary(usd(null, 100), usd("Salidas", 200), usd("Suscripciones", 1_199), usd("Salidas", 300))
        assertEquals(listOf("Suscripciones" to 1_199L, "Salidas" to 500L, null to 100L), summary.dollars)
        assertEquals(Progress(0, 0), summary.spending)
    }

    @Test
    fun B8_whatIsLeftToSpend_countsEveryExpenseAndNothingElse() {
        val inactive = Category("Gimnasio", CategoryGroup.FIXED, active = false)
        val movements = listOf(
            paid("Sueldo", 900_000),
            paid("Fondo de emergencia", 100_000),
            paid("Alquiler y servicios", 50_000),
            paid("Mascotas", 5_000),
            paid("Gimnasio", 2_000),
            paid(null, 400),
        )
        val typed = mapOf("Sueldo" to 800_000L, "Alquiler y servicios" to 60_000L, "Mascotas" to 4_000L)
            .mapKeys { (name, _) -> budgetKey(january, name) }
        val summary = monthSummary(january, movements, defaultCategories + inactive, typed)
        assertEquals(Progress(64_000, 57_400), summary.spending)
        assertEquals(6_600L, summary.spending.left)
        assertEquals(Progress(800_000, 900_000), summary.groups.first().total)
        assertTrue(summary.category("Gimnasio")!!.isInUse)
        assertFalse(summary.category("Auto")!!.isInUse)
    }

    @Test
    fun B8_withoutAskingForAll_onlyTheOnesInUseAreShown() {
        val inactive = Category("Gimnasio", CategoryGroup.FIXED, active = false)
        fun shown(all: Boolean, vararg movements: Movement) =
            monthSummary(january, movements.toList(), listOf(Category("Auto", CategoryGroup.FIXED), inactive), emptyMap())
                .groups.flatMap { it.shown(all) }.map { it.category.name }
        assertEquals(emptyList<String>(), shown(all = false))
        assertEquals(listOf("Auto"), shown(all = false, paid("Auto", 1)))
        assertEquals("M9", listOf("Auto"), shown(all = true))
        assertEquals("M9", listOf("Auto", "Gimnasio"), shown(all = true, paid("Gimnasio", 1)))
    }

    @Test
    fun B4_categoriesNoLongerInTheSpreadsheet_stillAddUp() {
        val renamed = paid("Michis", 5_000)
        val salary = paid("Salario", 90_000).copy(type = MovementType.INCOME)
        val summary = summary(renamed, salary, paid(null, 400))
        assertEquals(5_400L, summary.uncategorized)
        assertEquals(Progress(0, 5_400), summary.spending)
        assertEquals(90_000L, summary.groups.first { it.group == CategoryGroup.INCOME }.total.real)
        assertTrue(renamed in summary.movementsOf(MovementFilter.NO_CATEGORY))
    }

    @Test
    fun B1_months_haveColumnsUpToAYearAway() {
        assertTrue(hasBudgetColumns(january.minusMonths(12), january) && hasBudgetColumns(january.plusMonths(12), january))
        assertFalse(hasBudgetColumns(january.minusMonths(13), january) || hasBudgetColumns(january.plusMonths(13), january))
    }

    @Test
    fun B9_progress_tellsWhatIsLeftOrOver() {
        assertEquals(-4_000L, Progress(50_000, 54_000).left)
        val used = mapOf(
            Progress(200, 50) to 0.25f,
            Progress(200, 200) to 1f,
            Progress(200, 300) to 1f,
            Progress(0, 100) to 1f,
            Progress(0, 0) to 0f,
            Progress(200, -50) to 0f,
        )
        assertEquals(used, used.mapValues { (progress, _) -> progress.used })
    }

    @Test
    fun movementsOfACategory_areOnlyTheOnesOfTheMonth() {
        val inDollars = paid("Mascotas", 700).copy(currency = Currency.USD)
        val summary = summary(paid("Mascotas", 5_000), inDollars, paid("Mascotas", 1, december), paid(null, 400))
        assertEquals(listOf(5_000L, 700L), summary.movementsOf("Mascotas").map { it.cents })
        assertEquals(listOf(400L), summary.movementsOf(MovementFilter.NO_CATEGORY).map { it.cents })
    }
}
