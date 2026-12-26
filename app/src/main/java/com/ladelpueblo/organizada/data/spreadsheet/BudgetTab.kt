package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementType
import java.time.YearMonth

enum class BudgetRowKind { MONTHS, HEADER, GROUP, CATEGORY, UNCATEGORIZED, RESULT, BLANK, USD_TITLE, USD_ROW }

data class BudgetRow(
    val kind: BudgetRowKind,
    val cells: List<CellValue>,
    val note: String? = null,
) {
    /** Zero-based columns of the Budget cells the user is expected to change (A4). */
    val editableColumns: List<Int>
        get() = if (kind == BudgetRowKind.CATEGORY) (1 until cells.size step 2).toList() else emptyList()
}

data class BudgetTab(val rows: List<BudgetRow>) {
    val name: String get() = NAME

    companion object {
        const val NAME = "Presupuesto"
    }
}

const val BUDGET_MONTHS = 12
const val UNCATEGORIZED = "Sin categoría"
const val USD_TITLE = "Movimientos en dólares"
const val USD_RESULT = "Resultado en dólares"
const val RESULT_NOTE = "Si da negativo, es lo que ese mes sale de tus ahorros o inversiones."

/** The condition that leaves out the movements that do not count for the next month. */
internal val NOT_ONE_OFF = "\"<>${MovementClass.ONE_OFF.label}\""

/** What was paid in the category of that [row] in the month of [previousMonth], both as named in the spreadsheet (B2). */
internal fun defaultBudget(row: Int, previousMonth: String, reference: (column: String) -> String) = CellValue.Formula(
    "=MAX(0;SUMIFS(${reference("Monto")};${reference("Categoría")};\$A$row;${reference("Mes")};$previousMonth;" +
        "${reference("Moneda")};\"${Currency.ARS.label}\";${reference("Clase")};$NOT_ONE_OFF))",
)

/** The reading tab: one row per category and a Budget/Real pair of columns per month (B1). */
fun budgetTab(categories: List<Category>, firstMonth: YearMonth, months: Int = BUDGET_MONTHS): BudgetTab =
    BudgetTabBuilder(firstMonth, months).build(categories)

private class BudgetTabBuilder(private val firstMonth: YearMonth, private val months: Int) {
    private val rows = mutableListOf<BudgetRow>()
    private val nextRow get() = rows.size + 1

    fun build(categories: List<Category>): BudgetTab {
        addRow(BudgetRowKind.MONTHS, "", { CellValue.Month(firstMonth.plusMonths(it.toLong())) }, { CellValue.Empty })
        addRow(BudgetRowKind.HEADER, "Categoría", { CellValue.Text("Presupuesto") }, { CellValue.Text("Real") })

        val groupRows = CategoryGroup.entries.associateWith { group ->
            addGroup(group, categories.filter { it.group == group })
        }
        val uncategorizedRow = nextRow
        addRow(BudgetRowKind.UNCATEGORIZED, UNCATEGORIZED, { CellValue.Empty }, { uncategorized(it, Currency.ARS) })
        addResult(groupRows, uncategorizedRow)

        rows += BudgetRow(BudgetRowKind.BLANK, emptyList())
        addUsdBlock(categories.size)
        return BudgetTab(rows)
    }

    private fun addGroup(group: CategoryGroup, categories: List<Category>): Int {
        val groupRow = nextRow
        val first = groupRow + 1
        val last = groupRow + categories.size
        fun subtotal(column: String) =
            if (categories.isEmpty()) CellValue.Number(0) else CellValue.Formula("=SUM($column$first:$column$last)")

        addRow(BudgetRowKind.GROUP, group.label, { subtotal(budgetColumn(it)) }, { subtotal(realColumn(it)) })
        categories.forEach { category ->
            val row = nextRow
            addRow(
                BudgetRowKind.CATEGORY,
                category.name,
                { if (it == 0) CellValue.Number(0) else defaultBudget(row, monthCell(it - 1), movementsTab::columnReference) },
                { categorized(it, row, Currency.ARS) },
            )
        }
        return groupRow
    }

    private fun addResult(groupRows: Map<CategoryGroup, Int>, uncategorizedRow: Int) {
        fun result(column: String) = CellValue.Formula(
            groupRows.entries.joinToString(separator = "", prefix = "=", postfix = "-$column$uncategorizedRow") { (group, row) ->
                (if (group.type == MovementType.INCOME) "" else "-") + "$column$row"
            },
        )
        addRow(BudgetRowKind.RESULT, "Resultado del mes", { result(budgetColumn(it)) }, { result(realColumn(it)) }, RESULT_NOTE)
    }

    /** Blank until there are USD movements; then it lists only the categories that have any (B6). */
    private fun addUsdBlock(categoryCount: Int) {
        val titleRow = nextRow
        rows += BudgetRow(
            BudgetRowKind.USD_TITLE,
            listOf(CellValue.Formula("=IF(COUNTIF($currencies;\"$USD\")=0;\"\";\"$USD_TITLE\")")),
        )
        // The first cell fills the ones below, so there is room for every category, the uncategorized row and the result.
        repeat(categoryCount + 2) { index ->
            val label = if (index == 0) usdLabels(titleRow) else CellValue.Empty
            val row = nextRow
            val cells = (0 until months).flatMap { listOf(CellValue.Empty, usdReal(it, row)) }
            rows += BudgetRow(BudgetRowKind.USD_ROW, listOf(label) + cells)
        }
    }

    private fun usdLabels(titleRow: Int): CellValue {
        val withMovements = "FILTER($listedCategories;$listedCategories<>\"\";" +
            "COUNTIFS($categoryNames;$listedCategories;$currencies;\"$USD\")>0)"
        val uncategorized = "IF(SUMPRODUCT(($categoryNames=\"\")*($currencies=\"$USD\"))>0;\"$UNCATEGORIZED\";\"\")"
        return CellValue.Formula(
            "=IF(\$A\$$titleRow=\"\";\"\";LET(todas;VSTACK(IFNA($withMovements;\"\");$uncategorized;\"$USD_RESULT\");" +
                "FILTER(todas;todas<>\"\")))",
        )
    }

    private fun usdReal(month: Int, row: Int): CellValue {
        val inMonth = "$movementMonths;${monthCell(month)};$currencies;\"$USD\""
        val income = MovementType.INCOME.label
        val result = "SUMIFS($amounts;$types;\"$income\";$inMonth)-SUMIFS($amounts;$types;\"<>$income\";$inMonth)"
        return CellValue.Formula(
            "=SWITCH(\$A$row;\"\";\"\";\"$USD_RESULT\";$result;" +
                "\"$UNCATEGORIZED\";${uncategorizedSum(month, Currency.USD)};${categorySum(month, row, Currency.USD)})",
        )
    }

    private fun addRow(
        kind: BudgetRowKind,
        label: String,
        budget: (month: Int) -> CellValue,
        real: (month: Int) -> CellValue,
        note: String? = null,
    ) {
        val cells = (0 until months).flatMap { listOf(budget(it), real(it)) }
        rows += BudgetRow(kind, listOf(if (label.isEmpty()) CellValue.Empty else CellValue.Text(label)) + cells, note)
    }

    private fun categorized(month: Int, row: Int, currency: Currency) = CellValue.Formula("=" + categorySum(month, row, currency))

    private fun uncategorized(month: Int, currency: Currency) = CellValue.Formula("=" + uncategorizedSum(month, currency))

    private fun categorySum(month: Int, row: Int, currency: Currency) =
        "SUMIFS($amounts;$categoryNames;\$A$row;$movementMonths;${monthCell(month)};$currencies;\"${currency.label}\")"

    // FILTER instead of SUMIFS because it compares blank cells reliably; it gives #N/A when nothing matches.
    private fun uncategorizedSum(month: Int, currency: Currency) =
        "IFNA(SUM(FILTER($amounts;$categoryNames=\"\";$movementMonths=${monthCell(month)};$currencies=\"${currency.label}\"));0)"

    private fun budgetColumn(month: Int) = columnLetter(1 + month * 2)
    private fun realColumn(month: Int) = columnLetter(2 + month * 2)
    private fun monthCell(month: Int) = "${budgetColumn(month)}$1"

    private companion object {
        val amounts = movementsTab.columnReference("Monto")
        val categoryNames = movementsTab.columnReference("Categoría")
        val movementMonths = movementsTab.columnReference("Mes")
        val currencies = movementsTab.columnReference("Moneda")
        val types = movementsTab.columnReference("Tipo")
        val listedCategories = "'$CATEGORIES'!\$A\$2:\$A"
        val USD = Currency.USD.label
    }
}
