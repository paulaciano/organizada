package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.asRead
import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.with
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test


@Suppress("UNCHECKED_CAST")
class BudgetSheetTest {
    private val january = YearMonth.of(2027, 1)
    private val categories = listOf(Category("Auto", CategoryGroup.FIXED), Category("Salidas", CategoryGroup.VARIABLE))
    private val columns = movementsTab.columns.withIndex().associate { (index, column) -> column.name to index }

    // Rows: months, header, Ingresos, Ahorro, Fijos, Auto, Variables, Salidas.
    private val auto = 5
    private val salidas = 7
    private val sheet = budgetTab(categories, january, months = 3).asRead()

    private fun plan(
        sheet: BudgetSheet = this.sheet,
        waiting: Map<String, Long?> = emptyMap(),
        needed: List<YearMonth> = emptyList(),
        columns: Map<String, Int> = this.columns,
    ) = planBudget(sheet, columns, categories.map { it.name }, waiting, needed)

    private fun BudgetPlan.at(row: Int, column: Int) = changes.cells[BudgetPosition(row, column)]

    @Test
    fun newSpreadsheet_needsNoChanges() {
        val plan = plan()
        assertTrue(plan.changes.isEmpty)
        assertTrue(plan.invalid.isEmpty())
        assertEquals(listOf(Budget(january, "Auto", 0), Budget(january, "Salidas", 0)), plan.typed)
    }

    @Test
    fun B3_typedBudgets_areTheOnesThatAreNotTheDefaultFormula() {
        val edited = sheet
            .with(auto, 3, BudgetCell(650_000.5, 650_000.5))
            .with(salidas, 5, BudgetCell(2_000.0, "=1000*2"))
        assertEquals(
            listOf(Budget(january.plusMonths(1), "Auto", 65_000_050), Budget(january.plusMonths(2), "Salidas", 200_000)),
            plan(edited).typed.filter { it.cents != 0L },
        )
    }

    @Test
    fun B2_clearedCell_getsTheDefaultBudgetAgain() {
        val plan = plan(sheet.with(auto, 1, BudgetCell()).with(auto, 3, BudgetCell()))
        assertEquals("the first month has none before", CellValue.Number(0), plan.at(auto, 1))
        assertEquals(sheet.cell(auto, 3).formula, (plan.at(auto, 3) as CellValue.Formula).value)
        assertEquals(2, plan.changes.cells.size)
    }

    @Test
    fun B2_formula_followsTheColumnsOfMovimientos() {
        val moved = columns + mapOf("Monto" to 20, "Clase" to 8)
        val formula = plan(sheet.with(auto, 3, BudgetCell()), columns = moved).at(auto, 3) as CellValue.Formula
        assertTrue(formula.value.startsWith("=MAX(0;SUMIFS(Movimientos!\$U:\$U;"))
        assertTrue(formula.value.endsWith("Movimientos!\$I:\$I;\"<>Puntual\"))"))
    }

    @Test
    fun B10_budgetChangedInTheApp_winsOverTheSpreadsheet() {
        val february = january.plusMonths(1)
        val edited = sheet.with(auto, 3, BudgetCell(1.0, 1.0)).with(salidas, 3, BudgetCell(1.0, 1.0))
        val plan = plan(edited, waiting = mapOf(budgetKey(february, "Auto") to 65_000_050L, budgetKey(february, "Salidas") to null))
        assertEquals(CellValue.Number(650_000.5), plan.at(auto, 3))
        assertEquals(CellValue.Formula(checkNotNull(sheet.cell(salidas, 3).formula)), plan.at(salidas, 3))
        assertTrue(plan.typed.none { it.month == february })
    }

    @Test
    fun Y6_budgetThatIsNotANumber_isReported() {
        val plan = plan(sheet.with(auto, 3, BudgetCell("mucho", "mucho")).with(auto, 5, BudgetCell(null, "=1/0")))
        assertEquals(
            mapOf("2027-02|Auto" to "Presupuesto, fila 6, Auto", "2027-03|Auto" to "Presupuesto, fila 6, Auto"),
            plan.invalid,
        )
        assertTrue(plan.changes.isEmpty)
    }

    @Test
    fun B1_laterMonths_areAddedWithoutGaps_andGetTheDefaultBudget() {
        val plan = plan(needed = listOf(january, january.plusMonths(4)))
        assertEquals(listOf(YearMonth.of(2027, 4), YearMonth.of(2027, 5)), plan.changes.later)
        assertTrue(plan.changes.earlier.isEmpty())
        val formula = (plan.at(salidas, 9) as CellValue.Formula).value
        assertTrue(formula, ";\$A8;" in formula && ";H$1;" in formula)
        assertEquals("two categories in two months", 4, plan.changes.cells.size)
    }

    @Test
    fun B1_earlierMonths_startAtZero_andMoveTheOthers() {
        val key = budgetKey(january, "Auto")
        val plan = plan(needed = listOf(january.minusMonths(2)), waiting = mapOf(key to 100L))
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), plan.changes.earlier)
        assertEquals(listOf(1, 3).map { CellValue.Number(0) }, listOf(1, 3).map { plan.at(auto, it) })
        assertEquals(CellValue.Number(1.0), plan.at(auto, 5))
    }

    @Test
    fun B1_newMonths_copyTheOnesNextToThem() {
        val requests = budgetRequests(plan(needed = listOf(january.minusMonths(1), january.plusMonths(3))).changes)
        val inserted = requests.mapNotNull { it["insertDimension"] as Json? }
        assertEquals(listOf(1 to 3, 9 to 11), inserted.map { (it["range"] as Json).let { r -> r["startIndex"] to r["endIndex"] } })
        assertEquals(listOf(false, true), inserted.map { it["inheritFromBefore"] })
        val copies = requests.mapNotNull { it["copyPaste"] as Json? }.filter { it["pasteType"] == "PASTE_NORMAL" }
        assertEquals(listOf(3, 7), copies.map { (it["source"] as Json)["startColumnIndex"] })
        assertEquals(listOf(1, 9), copies.map { (it["destination"] as Json)["startColumnIndex"] })
        val headers = requests.mapNotNull { it["updateCells"] as Json? }.map { it["start"] as Json }.filter { it["rowIndex"] == 0 }
        assertEquals(listOf(1, 9), headers.map { it["columnIndex"] })
    }

    @Test
    fun A4_newMonths_canBeTypedWithoutAWarning() {
        val request = budgetRequests(plan(needed = listOf(january.plusMonths(3))).changes).last()
        val protection = (request.getValue("updateProtectedRange") as Json)["protectedRange"] as Json
        assertEquals(5, protection["protectedRangeId"])
        val free = (protection["unprotectedRanges"] as List<Json>).map { it["startRowIndex"] to it["startColumnIndex"] }
        assertEquals(listOf(1, 3, 5, 7).flatMap { listOf(auto to it, salidas to it) }, free)
    }

    @Test
    fun B1_columnsAddedByTheUser_areNotMonths() {
        val header = listOf(2_027.0, 1e15, 36_526.5 + 10).map { BudgetCell(it, it) }
        val wider = sheet.copy(rows = listOf(sheet.rows.first() + header) + sheet.rows.drop(1))
        assertEquals(sheet.months, wider.months)
    }

    @Test
    fun tabWithoutMonths_isReported() {
        val missing = assertThrows(MissingPartException::class.java) { sheet.copy(rows = sheet.rows.drop(1)) }
        assertEquals("Presupuesto, meses", missing.part)
    }

    @Test
    fun categoryWithoutARow_isReportedIfItsBudgetWasChanged() {
        val plan = planBudget(sheet, columns, listOf("Auto", "Viajes"), mapOf("2027-01|Viajes" to 100L), emptyList())
        assertEquals(mapOf("2027-01|Viajes" to "Presupuesto, Viajes"), plan.invalid)
        assertTrue(plan.changes.isEmpty)
    }
}
