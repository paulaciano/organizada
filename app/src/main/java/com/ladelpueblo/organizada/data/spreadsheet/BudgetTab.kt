package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.MovementType
import java.time.YearMonth

enum class BudgetRowKind { MONTHS, HEADER, GROUP, CATEGORY, UNCATEGORIZED, RESULT, BLANK, USD_TITLE, USD_CATEGORY, USD_UNCATEGORIZED, USD_RESULT }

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
const val RESULT_NOTE = "Si da negativo, es lo que ese mes sale de tus ahorros o inversiones."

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
        addUsdBlock(categories)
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
                { if (it == 0) CellValue.Number(0) else CellValue.Formula("=${budgetColumn(it - 1)}$row") },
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

    private fun addUsdBlock(categories: List<Category>) {
        rows += BudgetRow(BudgetRowKind.USD_TITLE, listOf(CellValue.Text("Movimientos en dólares")))
        val (income, others) = categories.partition { it.group.type == MovementType.INCOME }
        val first = nextRow
        val firstOther = first + income.size
        (income + others).forEach { category ->
            val row = nextRow
            addRow(BudgetRowKind.USD_CATEGORY, category.name, { CellValue.Empty }, { categorized(it, row, Currency.USD) })
        }
        val last = nextRow
        addRow(BudgetRowKind.USD_UNCATEGORIZED, UNCATEGORIZED, { CellValue.Empty }, { uncategorized(it, Currency.USD) })
        addRow(BudgetRowKind.USD_RESULT, "Resultado en dólares", { CellValue.Empty }, {
            val column = realColumn(it)
            val incomeSum = if (income.isEmpty()) "" else "SUM($column$first:$column${firstOther - 1})"
            CellValue.Formula("=$incomeSum-SUM($column$firstOther:$column$last)")
        })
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

    private fun categorized(month: Int, row: Int, currency: Currency) = CellValue.Formula(
        "=SUMIFS($amounts;$categoryNames;\$A$row;$movementMonths;${monthCell(month)};$currencies;\"${currency.label}\")",
    )

    // FILTER instead of SUMIFS because it compares blank cells reliably; it gives #N/A when nothing matches.
    private fun uncategorized(month: Int, currency: Currency) = CellValue.Formula(
        "=IFNA(SUM(FILTER($amounts;$categoryNames=\"\";$movementMonths=${monthCell(month)};$currencies=\"${currency.label}\"));0)",
    )

    private fun budgetColumn(month: Int) = columnLetter(1 + month * 2)
    private fun realColumn(month: Int) = columnLetter(2 + month * 2)
    private fun monthCell(month: Int) = "${budgetColumn(month)}$1"

    private companion object {
        val amounts = movementsTab.columnReference("Monto")
        val categoryNames = movementsTab.columnReference("Categoría")
        val movementMonths = movementsTab.columnReference("Mes")
        val currencies = movementsTab.columnReference("Moneda")
    }
}
