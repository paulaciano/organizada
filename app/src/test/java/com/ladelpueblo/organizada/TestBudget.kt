package com.ladelpueblo.organizada

import com.ladelpueblo.organizada.data.spreadsheet.BudgetCell
import com.ladelpueblo.organizada.data.spreadsheet.BudgetSheet
import com.ladelpueblo.organizada.data.spreadsheet.BudgetTab
import com.ladelpueblo.organizada.data.spreadsheet.CellValue
import com.ladelpueblo.organizada.data.spreadsheet.serialDate

/** The tab as Google would answer it, with every formula giving zero. */
fun BudgetTab.asRead() = BudgetSheet(sheetId = 9, protectionId = 5, rows = rows.map { row -> row.cells.map { it.asRead() } })

fun CellValue.asRead(): BudgetCell = when (this) {
    CellValue.Empty -> BudgetCell()
    is CellValue.Text -> BudgetCell(value, value)
    is CellValue.Number -> BudgetCell(value.toDouble(), value.toDouble())
    is CellValue.Month -> serialDate(value.atDay(1)).toDouble().let { BudgetCell(it, it) }
    is CellValue.Formula -> BudgetCell(0.0, value)
}

fun BudgetSheet.with(row: Int, column: Int, cell: BudgetCell) = copy(
    rows = rows.mapIndexed { r, cells -> if (r != row) cells else cells.mapIndexed { c, old -> if (c == column) cell else old } },
)
