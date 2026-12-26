package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.domain.categoryOf
import com.ladelpueblo.organizada.domain.monthOf
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

/** [entered] is the text, number or formula in the cell. It is null if blank or filled by the formula of another cell. */
data class BudgetCell(val value: Any? = null, val entered: Any? = null) {
    val formula: String? get() = (entered as? String)?.takeIf { it.startsWith("=") }

    // By a part of it: Sheets rewrites the formula when the columns of Movimientos are moved.
    val hasDefaultBudget: Boolean get() = formula?.contains(NOT_ONE_OFF) == true
}

/** The Presupuesto tab as it was read. */
data class BudgetSheet(val sheetId: Int, val protectionId: Int?, val rows: List<List<BudgetCell>>) {
    /** The Budget column of each month. The Real is in the next one. */
    val months: Map<YearMonth, Int> = rows.firstOrNull().orEmpty().withIndex().drop(1)
        .mapNotNull { (column, cell) -> monthOf(cell)?.let { it to column } }
        .toMap()
        .toSortedMap()
        .ifEmpty { throw MissingPartException("${BudgetTab.NAME}, meses") }

    private val rowsByLabel: Map<String, Int> = buildMap {
        val groups = CategoryGroup.entries.map { it.label }
        rows.forEachIndexed { index, row ->
            val label = row.firstOrNull()?.takeIf { it.formula == null }?.entered?.toString()?.trim()
            // The USD block repeats names, but below and written by a formula.
            if (label != null && label !in groups) putIfAbsent(label, index)
        }
    }

    fun rowOf(category: String): Int? = rowsByLabel[category]

    fun cell(row: Int, column: Int): BudgetCell = rows[row].getOrElse(column) { BudgetCell() }
}

// Only what the app writes there: any other number is a column added by the user.
private fun monthOf(header: BudgetCell): YearMonth? = (header.value as? Number)?.toDouble()
    ?.takeIf { it in MONTH_SERIALS }
    ?.let { dateTimeOf(it) }
    ?.takeIf { it.dayOfMonth == 1 }
    ?.let { YearMonth.from(it) }

/** From 2000 to 2173. */
private val MONTH_SERIALS = 36_526.0..100_000.0

/** Positions are the ones after adding the [earlier] and [later] months. */
class BudgetChanges(
    val sheet: BudgetSheet,
    val earlier: List<YearMonth>,
    val later: List<YearMonth>,
    val cells: Map<BudgetPosition, CellValue>,
    val categoryRows: List<Int>,
) {
    val addsMonths: Boolean get() = earlier.isNotEmpty() || later.isNotEmpty()
    val isEmpty: Boolean get() = cells.isEmpty() && !addsMonths
}

data class BudgetPosition(val row: Int, val column: Int)

class BudgetPlan(val changes: BudgetChanges, val typed: List<Budget>, val invalid: Map<String, String>)

/**
 * What to write in Presupuesto and what the user typed there.
 *
 * @param movementColumns where each column of Movimientos is now.
 * @param waiting by key, the Budgets changed in the app; null goes back to the default one (B3).
 * @param needed months that must have columns (B1).
 */
fun planBudget(
    sheet: BudgetSheet,
    movementColumns: Map<String, Int>,
    categories: Collection<String>,
    waiting: Map<String, Long?>,
    needed: Collection<YearMonth>,
): BudgetPlan {
    val first = sheet.months.keys.first()
    val last = sheet.months.keys.last()
    val earlier = monthsBetween(needed.minOrNull() ?: first, first)
    val later = monthsBetween(last.plusMonths(1), (needed.maxOrNull() ?: last).plusMonths(1))
    val shift = earlier.size * 2
    val columns = sheet.months.mapValues { (_, column) -> column + shift } +
        earlier.mapIndexed { index, month -> month to sheet.months.getValue(first) + index * 2 } +
        later.mapIndexed { index, month -> month to sheet.months.getValue(last) + shift + (index + 1) * 2 }
    val rows = categories.mapNotNull { name -> sheet.rowOf(name)?.let { name to it } }.toMap()

    fun default(month: YearMonth, row: Int): CellValue = columns[month.minusMonths(1)].takeIf { month !in earlier }
        ?.let { previous ->
            defaultBudget(row + 1, "${columnLetter(previous)}$1") { name ->
                val letter = columnLetter(movementColumns.getValue(name))
                "${movementsTab.name}!$$letter:$$letter"
            }
        }
        ?: CellValue.Number(0)

    val cells = mutableMapOf<BudgetPosition, CellValue>()
    val typed = mutableListOf<Budget>()
    val invalid = mutableMapOf<String, String>()
    for ((category, row) in rows) {
        for ((month, column) in columns) {
            val key = budgetKey(month, category)
            val cell = sheet.months[month]?.let { sheet.cell(row, it) }
            if (key in waiting) {
                // The change made in the app wins (B10).
                cells[BudgetPosition(row, column)] =
                    waiting[key]?.let { CellValue.Number(it / 100.0) } ?: default(month, row)
                continue
            }
            when {
                // Clearing a cell brings the default Budget back.
                cell?.entered == null -> {
                    val value = default(month, row)
                    cells[BudgetPosition(row, column)] = value
                    // A zero does not follow the month before, so the phone has to know it (B7).
                    if (value is CellValue.Number) typed += Budget(month, category, 0)
                }
                cell.hasDefaultBudget -> Unit
                else -> cents(cell.value)?.let { typed += Budget(month, category, it) }
                    ?: invalid.put(key, "${BudgetTab.NAME}, fila ${row + 1}, $category")
            }
        }
    }
    waiting.keys.filter { categoryOf(it) !in rows }
        .forEach { invalid[it] = "${BudgetTab.NAME}, ${categoryOf(it)}" }
    return BudgetPlan(BudgetChanges(sheet, earlier, later, cells, rows.values.sorted()), typed, invalid)
}

/** Without [end]. */
private fun monthsBetween(start: YearMonth, end: YearMonth): List<YearMonth> =
    generateSequence(start) { it.plusMonths(1) }.takeWhile { it < end }.toList()

private fun cents(value: Any?): Long? = try {
    (value as? Number)?.let { BigDecimal(it.toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact() }
} catch (_: ArithmeticException) {
    null
}

/** New months copy the formulas and looks of the ones next to them. */
internal fun budgetRequests(changes: BudgetChanges): List<Json> = buildList {
    val sheet = changes.sheet
    val id = sheet.sheetId
    val first = sheet.months.values.first()
    val lastPair = sheet.months.values.last() + changes.earlier.size * 2
    if (changes.earlier.isNotEmpty()) {
        val end = first + changes.earlier.size * 2
        addAll(addMonths(id, sheet.rows.size, first, end, source = end, changes.earlier))
    }
    if (changes.later.isNotEmpty()) {
        val start = lastPair + 2
        addAll(addMonths(id, sheet.rows.size, start, start + changes.later.size * 2, source = lastPair, changes.later))
    }
    changes.cells.forEach { (position, value) -> add(writeCell(id, position.row, position.column, value)) }
    if (changes.addsMonths && sheet.protectionId != null) {
        val columns = (sheet.months.size + changes.earlier.size + changes.later.size).let { months ->
            (0 until months).map { first + it * 2 }
        }
        add(
            request(
                "updateProtectedRange",
                "protectedRange" to mapOf(
                    "protectedRangeId" to sheet.protectionId,
                    "unprotectedRanges" to editableRanges(id, changes.categoryRows, columns),
                ),
                "fields" to "unprotectedRanges",
            ),
        )
    }
}

private fun addMonths(sheetId: Int, rows: Int, start: Int, end: Int, source: Int, months: List<YearMonth>): List<Json> {
    val from = range(sheetId, 0, rows, source, source + 2)
    val to = range(sheetId, 0, rows, start, end)
    fun copy(what: String) = request("copyPaste", "source" to from, "destination" to to, "pasteType" to what)
    return listOf(
        request(
            "insertDimension",
            "range" to mapOf("sheetId" to sheetId, "dimension" to "COLUMNS", "startIndex" to start, "endIndex" to end),
            // Google only allows adding after the last column this way.
            "inheritFromBefore" to (source < start),
        ),
        copy("PASTE_NORMAL"),
        copy("PASTE_CONDITIONAL_FORMATTING"),
        columnWidth(sheetId, start, end, AMOUNT_WIDTH),
    ) + months.mapIndexed { index, month -> writeCell(sheetId, 0, start + index * 2, CellValue.Month(month)) }
}

private fun writeCell(sheetId: Int, row: Int, column: Int, value: CellValue) = request(
    "updateCells",
    "start" to mapOf("sheetId" to sheetId, "rowIndex" to row, "columnIndex" to column),
    "rows" to listOf(mapOf("values" to listOf(cell(value)))),
    "fields" to "userEnteredValue",
)
