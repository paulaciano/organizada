package com.ladelpueblo.organizada.data.spreadsheet

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/** Reads and writes the rows of the data tabs. Cells are text, numbers or null when blank; dates are serial numbers. */
interface SheetTables {
    /** False when the spreadsheet was deleted or is in the trash. */
    suspend fun exists(token: String, spreadsheetId: String): Boolean

    /** @throws MissingPartException if a tab or a column was removed or renamed. */
    suspend fun read(token: String, spreadsheetId: String, tabs: List<DataTab>): List<SheetTab>

    /** @throws MissingPartException if the tab or its months were removed. */
    suspend fun readBudget(token: String, spreadsheetId: String): BudgetSheet

    /** All or nothing, for all the tabs. */
    suspend fun write(token: String, spreadsheetId: String, changes: List<TabChanges>, budget: BudgetChanges)
}

class MissingPartException(val part: String) : Exception("Missing in the spreadsheet: $part")

typealias Cells = Map<String, Any?>

/** [index] is the position in the tab when it was read, from zero. It is only valid for the write that follows. */
data class SheetRow(val index: Int, val cells: Cells)

data class SheetTab(val name: String, val sheetId: Int, val columns: Map<String, Int>, val rows: List<SheetRow>)

class TabChanges(val tab: SheetTab, val rows: List<RowChange>)

sealed interface RowChange {
    /** Only touches the given columns. */
    data class Update(val index: Int, val cells: Cells) : RowChange
    data class Append(val cells: Cells) : RowChange
    data class Delete(val index: Int) : RowChange
}

/** Finds the columns by their header, so the user can move them or add their own (04-spreadsheet.md). */
fun sheetTab(tab: DataTab, sheetId: Int, values: List<List<Any?>>): SheetTab {
    val header = values.firstOrNull().orEmpty().map { it?.toString()?.trim() }
    val columns = tab.columns.associate { column ->
        val index = header.indexOf(column.name)
        if (index < 0) throw MissingPartException("${tab.name}, ${column.name}")
        column.name to index
    }
    val rows = values.withIndex().drop(1)
        .map { (index, cells) -> SheetRow(index, columns.mapValues { (_, at) -> cells.getOrNull(at).takeUnless { it == "" } }) }
        .filter { row -> row.cells.values.any { it != null } }
    return SheetTab(tab.name, sheetId, columns, rows)
}

private val EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
private const val SECONDS_PER_DAY = 86_400

/** Spreadsheets store dates as days since 30 December 1899, and the time as a fraction of a day. */
internal fun serialDate(date: LocalDate): Long = ChronoUnit.DAYS.between(EPOCH, date)

internal fun serialDateTime(value: LocalDateTime): Double =
    serialDate(value.toLocalDate()) + value.toLocalTime().toSecondOfDay() / SECONDS_PER_DAY.toDouble()

internal fun dateTimeOf(serial: Double): LocalDateTime =
    EPOCH.atStartOfDay().plusSeconds((serial * SECONDS_PER_DAY).roundToLong())
