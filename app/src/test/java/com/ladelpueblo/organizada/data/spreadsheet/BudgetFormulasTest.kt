package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.domain.monthSummary
import com.ladelpueblo.organizada.movement
import java.time.YearMonth
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Calculates the formulas of Presupuesto as Google Sheets would, to compare them with what the app shows. */
class BudgetFormulasTest {
    private val january = YearMonth.of(2027, 1)
    private val tab = budgetTab(defaultCategories, january)

    private val movements: List<Movement> = buildList {
        for ((offset, category) in listOf("Mascotas", "Salidas", "Sueldo", "Compra USD", "Auto").withIndex()) {
            for (month in 0L..2L) {
                val base = movement("$category $month").copy(
                    category = category,
                    month = january.plusMonths(month),
                    cents = 1_000L * (offset + 1) + month,
                )
                add(base)
                add(base.copy(cents = 700, movementClass = MovementClass.ONE_OFF))
                add(base.copy(cents = 90, currency = Currency.USD))
                // Refunds larger than what was paid in Auto.
                add(base.copy(cents = if (category == "Auto") -50_000 else -30))
            }
        }
    }

    @Test
    fun B7_theAppAndTheSpreadsheet_giveTheSameNumbers() {
        // The first month starts with zeros that count as typed.
        val typed = defaultCategories.associate { budgetKey(january, it.name) to 0L }
        var compared = 0
        for (offset in 0..3) {
            val summary = monthSummary(january.plusMonths(offset.toLong()), movements, defaultCategories, typed)
            for (row in tab.rows.filter { it.kind == BudgetRowKind.CATEGORY }) {
                val name = (row.cells.first() as CellValue.Text).value
                val shown = checkNotNull(summary.category(name)).progress
                assertEquals("Budget of $name", cents(row.cells[1 + offset * 2], name), shown.budget)
                assertEquals("Real of $name", cents(row.cells[2 + offset * 2], name), shown.real)
                compared++
            }
        }
        assertTrue(compared > 0)
    }

    private fun cents(cell: CellValue, category: String): Long {
        if (cell is CellValue.Number) return (cell.value.toDouble() * 100).roundToLong()
        val formula = (cell as CellValue.Formula).value
        val arguments = checkNotNull(Regex("SUMIFS\\((.*?)\\)").find(formula)) { formula }.groupValues[1].split(';')
        val rows = movements.map { it.toCells() }.filter { cells ->
            arguments.drop(1).chunked(2).all { (column, condition) -> matches(cells[named(column)], condition, category) }
        }
        val sum = rows.sumOf { ((it[named(arguments[0])] as Double) * 100).roundToLong() }
        return if (formula.startsWith("=MAX(0;")) maxOf(0, sum) else sum
    }

    private fun matches(value: Any?, condition: String, category: String): Boolean = when {
        condition.startsWith("\"<>") -> value != condition.removeSurrounding("\"").drop(2)
        condition.startsWith("\"") -> value == condition.removeSurrounding("\"")
        condition.startsWith("\$A") -> value == category
        else -> value == serialDate(monthAt(condition.substringBefore('$')).atDay(1))
    }

    private fun named(reference: String): String =
        movementsTab.columns.first { movementsTab.columnReference(it.name) == reference }.name

    private fun monthAt(letter: String): YearMonth =
        (tab.rows.first().cells[tab.rows.first().cells.indices.first { columnLetter(it) == letter }] as CellValue.Month).value
}
