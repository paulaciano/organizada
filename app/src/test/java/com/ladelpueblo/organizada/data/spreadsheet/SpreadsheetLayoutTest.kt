package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.defaultCategories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class SpreadsheetLayoutTest {
    private val layout = newSpreadsheetLayout(YearMonth.of(2026, 12))
    private val budget = budgetTab(
        listOf(
            Category("Sueldo", CategoryGroup.INCOME),
            Category("Fondo", CategoryGroup.SAVINGS),
            Category("Auto", CategoryGroup.FIXED),
            Category("Salidas", CategoryGroup.VARIABLE),
            Category("Extras", CategoryGroup.VARIABLE),
        ),
        YearMonth.of(2026, 12),
    )

    private fun tab(name: String) = layout.dataTabs.single { it.name == name }
    private fun row(label: String, kind: BudgetRowKind) =
        budget.rows.single { it.kind == kind && it.cells.first() == CellValue.Text(label) }

    private val usdRows = budget.rows.filter { it.kind == BudgetRowKind.USD_ROW }

    private fun formula(value: String) = CellValue.Formula(value)

    @Test
    fun A1_newSpreadsheetHasAllTabsAndDefaultData() {
        assertEquals(
            listOf("Movimientos", "Categorías", "Reglas", "Medios de pago", "Resúmenes"),
            layout.dataTabs.map { it.name },
        )
        assertEquals("Presupuesto", layout.budget.name)
        assertEquals(25, tab("Categorías").rows.size)
        assertEquals(8, tab("Medios de pago").rows.size)
        assertTrue(tab("Movimientos").rows.isEmpty())
        assertTrue(tab("Resúmenes").rows.isEmpty())
    }

    @Test
    fun everyRowHasOneCellPerColumn() {
        layout.dataTabs.forEach { tab -> tab.rows.forEach { assertEquals(tab.name, tab.columns.size, it.size) } }
    }

    @Test
    fun dropDownsPointToExistingTabs() {
        val names = layout.dataTabs.map { it.name }
        layout.dataTabs.flatMap { it.columns }.mapNotNull { it.options as? Options.NamesFrom }
            .forEach { assertTrue(it.tab, it.tab in names) }
    }

    @Test
    fun R8_rulesTabStartsEmptyAndExplainsEachColumn() {
        val rules = tab("Reglas")
        assertTrue(rules.rows.isEmpty())
        assertTrue(rules.columns.all { it.note != null })
        assertEquals(listOf("Categoría", "Clase"), rules.columns.filter { it.options != null }.map { it.name })
    }

    @Test
    fun A4_onlyRulesAndBudgetCellsHaveNoEditWarning() {
        assertEquals(listOf("Reglas"), layout.dataTabs.filterNot { it.warnsOnEdit }.map { it.name })
        assertEquals((1..23 step 2).toList(), row("Auto", BudgetRowKind.CATEGORY).editableColumns)
        assertTrue(budget.rows.filter { it.kind != BudgetRowKind.CATEGORY }.all { it.editableColumns.isEmpty() })
    }

    @Test
    fun B1_hasTwelveMonthsStartingWithTheCurrentOne() {
        val months = budget.rows.first().cells.filterIsInstance<CellValue.Month>().map { it.value }
        assertEquals(12, months.size)
        assertEquals(YearMonth.of(2026, 12), months.first())
        assertEquals(YearMonth.of(2027, 11), months.last())
    }

    @Test
    fun B2_budgetIsWhatWasPaidTheMonthBefore_withoutOneOffs() {
        val cells = row("Auto", BudgetRowKind.CATEGORY).cells
        assertEquals(CellValue.Number(0), cells[1])
        fun paidIn(month: String) = formula(
            "=MAX(0;SUMIFS(Movimientos!\$I:\$I;Movimientos!\$E:\$E;\$A8;Movimientos!\$C:\$C;$month;" +
                "Movimientos!\$J:\$J;\"ARS\";Movimientos!\$F:\$F;\"<>Puntual\"))",
        )
        assertEquals(paidIn("B$1"), cells[3])
        assertEquals(paidIn("D$1"), cells[5])
    }

    @Test
    fun B4_realAddsArsMovementsOfTheCategoryAndMonth() {
        assertEquals(
            formula("=SUMIFS(Movimientos!\$I:\$I;Movimientos!\$E:\$E;\$A8;Movimientos!\$C:\$C;B$1;Movimientos!\$J:\$J;\"ARS\")"),
            row("Auto", BudgetRowKind.CATEGORY).cells[2],
        )
    }

    @Test
    fun B4_movementsWithoutCategoryHaveTheirOwnRow() {
        val cells = row(UNCATEGORIZED, BudgetRowKind.UNCATEGORIZED).cells
        assertEquals(CellValue.Empty, cells[1])
        assertEquals(
            formula("=IFNA(SUM(FILTER(Movimientos!\$I:\$I;Movimientos!\$E:\$E=\"\";Movimientos!\$C:\$C=B$1;Movimientos!\$J:\$J=\"ARS\"));0)"),
            cells[2],
        )
    }

    @Test
    fun groupsShowTheirSubtotal() {
        assertEquals(formula("=SUM(C10:C11)"), row("Variables", BudgetRowKind.GROUP).cells[2])
        val empty = budgetTab(emptyList(), YearMonth.of(2026, 12))
        assertTrue(empty.rows.filter { it.kind == BudgetRowKind.GROUP }.all { it.cells[1] == CellValue.Number(0) })
    }

    @Test
    fun B5_resultIsIncomeMinusSavingsAndExpenses() {
        val result = row("Resultado del mes", BudgetRowKind.RESULT)
        assertEquals(formula("=C3-C5-C7-C9-C12"), result.cells[2])
        assertEquals(RESULT_NOTE, result.note)
    }

    @Test
    fun B6_usdBlockIsBlankUntilThereAreUsdMovements() {
        val title = budget.rows.single { it.kind == BudgetRowKind.USD_TITLE }
        assertEquals(
            listOf(formula("=IF(COUNTIF(Movimientos!\$J:\$J;\"USD\")=0;\"\";\"Movimientos en dólares\")")),
            title.cells,
        )
        val labels = usdRows.first().cells.first() as CellValue.Formula
        assertTrue(labels.value.startsWith("=IF(\$A$15=\"\";\"\";"))
    }

    @Test
    fun B6_usdBlockListsOnlyCategoriesWithUsdMovements() {
        assertEquals(
            formula(
                "=IF(\$A$15=\"\";\"\";LET(todas;VSTACK(" +
                    "IFNA(FILTER('Categorías'!\$A$2:\$A;'Categorías'!\$A$2:\$A<>\"\";" +
                    "COUNTIFS(Movimientos!\$E:\$E;'Categorías'!\$A$2:\$A;Movimientos!\$J:\$J;\"USD\")>0);\"\");" +
                    "IF(SUMPRODUCT((Movimientos!\$E:\$E=\"\")*(Movimientos!\$J:\$J=\"USD\"))>0;\"Sin categoría\";\"\");" +
                    "\"Resultado en dólares\");FILTER(todas;todas<>\"\")))",
            ),
            usdRows.first().cells.first(),
        )
        assertTrue(usdRows.drop(1).all { it.cells.first() == CellValue.Empty })
        assertEquals("room for the 5 categories, the uncategorized row and the result", 7, usdRows.size)
    }

    @Test
    fun B6_usdBlockHasNoBudgetAndItsResultIsIncomeMinusTheRest() {
        assertTrue(usdRows.all { it.cells[1] == CellValue.Empty })
        assertEquals(
            formula(
                "=SWITCH(\$A16;\"\";\"\";\"Resultado en dólares\";" +
                    "SUMIFS(Movimientos!\$I:\$I;Movimientos!\$D:\$D;\"Ingreso\";Movimientos!\$C:\$C;B$1;Movimientos!\$J:\$J;\"USD\")-" +
                    "SUMIFS(Movimientos!\$I:\$I;Movimientos!\$D:\$D;\"<>Ingreso\";Movimientos!\$C:\$C;B$1;Movimientos!\$J:\$J;\"USD\");" +
                    "\"Sin categoría\";IFNA(SUM(FILTER(Movimientos!\$I:\$I;Movimientos!\$E:\$E=\"\";Movimientos!\$C:\$C=B$1;Movimientos!\$J:\$J=\"USD\"));0);" +
                    "SUMIFS(Movimientos!\$I:\$I;Movimientos!\$E:\$E;\$A16;Movimientos!\$C:\$C;B$1;Movimientos!\$J:\$J;\"USD\"))",
            ),
            usdRows.first().cells[2],
        )
    }

    @Test
    fun S6_taxesCategoryExists() {
        assertTrue(defaultCategories.any { it.name == "Impuestos y comisiones" && it.group == CategoryGroup.FIXED })
    }

    @Test
    fun columnLettersContinueAfterZ() {
        assertEquals(listOf("A", "Z", "AA", "AZ", "BA"), listOf(0, 25, 26, 51, 52).map(::columnLetter))
    }
}
