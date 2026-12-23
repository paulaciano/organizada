package com.ladelpueblo.organizada.data.spreadsheet

import java.time.LocalDate
import java.time.temporal.ChronoUnit

typealias Json = Map<String, Any>

const val COMPLETE_MARKER = "organizada-completa"

private const val PLUM = "7A2F63"
private const val PINK = "F0DDE8"
private const val PEACH = "FFDCBC"
private const val YELLOW = "FFF2CC"
private const val WHITE = "FFFFFF"
private const val COLUMN_WIDTH = 140
private const val LABEL_WIDTH = 240
private const val AMOUNT_WIDTH = 110
private const val PESOS = "\"\$\" #,##0;-\"\$\" #,##0"
private const val DOLLARS = "\"US\$\" #,##0.00;-\"US\$\" #,##0.00"

/** The Sheets API requests that turn an empty spreadsheet into the given layout. They are sent in a single batch. */
fun layoutRequests(layout: SpreadsheetLayout, defaultSheetIds: List<Int>): List<Json> {
    val firstId = (defaultSheetIds.maxOrNull() ?: 0) + 1
    val dataTabs = layout.dataTabs.mapIndexed { index, tab -> DataTabRequests(firstId + index, tab) }
    val budget = BudgetRequests(firstId + layout.dataTabs.size, layout.budget)
    return buildList {
        // First, so formulas and dates are read with the right locale (A5).
        add(
            request(
                "updateSpreadsheetProperties",
                "properties" to mapOf("locale" to "es_AR", "timeZone" to "America/Argentina/Buenos_Aires"),
                "fields" to "locale,timeZone",
            ),
        )
        // Every tab exists before anything refers to it.
        dataTabs.forEachIndexed { index, tab -> add(tab.addSheet(index)) }
        add(budget.addSheet(dataTabs.size))
        dataTabs.forEach { addAll(it.content()) }
        addAll(budget.content())
        defaultSheetIds.forEach { add(request("deleteSheet", "sheetId" to it)) }
        add(
            request(
                "createDeveloperMetadata",
                "developerMetadata" to mapOf(
                    "metadataKey" to COMPLETE_MARKER,
                    "metadataValue" to "1",
                    "location" to mapOf("spreadsheet" to true),
                    "visibility" to "DOCUMENT",
                ),
            ),
        )
    }
}

private class DataTabRequests(private val sheetId: Int, private val tab: DataTab) {
    fun addSheet(index: Int) = addSheet(sheetId, tab.name, index, tab.capacity, tab.columns.size, frozenRows = 1, frozenColumns = 0)

    fun content(): List<Json> = buildList {
        val header = tab.columns.map { cell(CellValue.Text(it.name), HEADER_STYLE, it.note) }
        add(writeRows(sheetId, listOf(header) + tab.rows.map { row -> row.map { cell(it) } }, "userEnteredValue,userEnteredFormat,note"))
        tab.columns.forEachIndexed { index, column ->
            val cells = range(sheetId, firstRow = 1, firstColumn = index, endColumn = index + 1)
            add(formatCells(cells, mapOf("numberFormat" to column.format.numberFormat), "userEnteredFormat.numberFormat"))
            column.options?.let { add(dropDown(cells, it)) }
        }
        add(columnWidth(sheetId, 0, tab.columns.size, COLUMN_WIDTH))
        if (tab.warnsOnEdit) add(warnOnEdit(sheetId))
    }
}

private class BudgetRequests(private val sheetId: Int, private val tab: BudgetTab) {
    private val columns = tab.rows.maxOf { it.cells.size }

    fun addSheet(index: Int) = addSheet(sheetId, tab.name, index, tab.rows.size, columns, frozenRows = 2, frozenColumns = 1)

    fun content(): List<Json> = buildList {
        val rows = tab.rows.map { row ->
            (0 until columns).map { column ->
                val note = row.note.takeIf { column == 0 }
                cell(row.cells.getOrElse(column) { CellValue.Empty }, style(row, column), note)
            }
        }
        add(writeRows(sheetId, rows, "userEnteredValue,userEnteredFormat,note"))
        for (column in 1 until columns step 2) {
            val month = range(sheetId, firstRow = 0, endRow = 1, firstColumn = column, endColumn = column + 2)
            add(request("mergeCells", "range" to month, "mergeType" to "MERGE_ALL"))
        }
        add(columnWidth(sheetId, 0, 1, LABEL_WIDTH))
        add(columnWidth(sheetId, 1, columns, AMOUNT_WIDTH))
        addAll(usdColors())
        add(warnOnEdit(sheetId, editableRanges()))
    }

    private fun style(row: BudgetRow, column: Int): Json = when (row.kind) {
        BudgetRowKind.MONTHS -> HEADER_STYLE + mapOf("numberFormat" to ColumnFormat.MONTH.numberFormat, "horizontalAlignment" to "CENTER")
        BudgetRowKind.HEADER -> HEADER_STYLE + if (column == 0) emptyMap() else mapOf("horizontalAlignment" to "RIGHT")
        BudgetRowKind.GROUP -> filled(PINK) + BOLD + number(PESOS)
        BudgetRowKind.CATEGORY -> (if (column in row.editableColumns) filled(YELLOW) else emptyMap()) + number(PESOS)
        BudgetRowKind.UNCATEGORIZED -> number(PESOS)
        BudgetRowKind.RESULT -> filled(PEACH) + BOLD + number(PESOS)
        BudgetRowKind.BLANK -> emptyMap()
        BudgetRowKind.USD_TITLE -> emptyMap()
        BudgetRowKind.USD_ROW -> number(DOLLARS)
    }

    // The USD rows change with the movements, so their colors depend on what they show.
    private fun usdColors(): List<Json> {
        val title = tab.rows.indexOfFirst { it.kind == BudgetRowKind.USD_TITLE }
        val first = title + 1
        return listOf(
            colorWhen("=\$A${title + 1}<>\"\"", range(sheetId, title, first, 0, columns), PINK),
            colorWhen("=\$A${first + 1}=\"$USD_RESULT\"", range(sheetId, first, tab.rows.size, 0, columns), PEACH),
        )
    }

    /** One range per month and run of consecutive editable rows. */
    private fun editableRanges(): List<Json> = (1 until columns step 2).flatMap { column ->
        val editable = tab.rows.indices.filter { column in tab.rows[it].editableColumns }
        val firstRows = editable.filter { it - 1 !in editable }
        val lastRows = editable.filter { it + 1 !in editable }
        firstRows.zip(lastRows) { first, last -> range(sheetId, first, last + 1, column, column + 1) }
    }
}

private val BOLD: Json = mapOf("textFormat" to mapOf("bold" to true))
private val HEADER_STYLE: Json = filled(PLUM) + mapOf(
    "textFormat" to mapOf("bold" to true, "foregroundColorStyle" to mapOf("rgbColor" to rgb(WHITE))),
)

private val ColumnFormat.numberFormat: Json
    get() = when (this) {
        ColumnFormat.TEXT -> mapOf("type" to "TEXT")
        ColumnFormat.INTEGER -> mapOf("type" to "NUMBER", "pattern" to "0")
        // Without a symbol: the currency has its own column.
        ColumnFormat.AMOUNT -> mapOf("type" to "NUMBER", "pattern" to "#,##0.00")
        ColumnFormat.DATE -> mapOf("type" to "DATE", "pattern" to "dd/mm/yyyy")
        ColumnFormat.MONTH -> mapOf("type" to "DATE", "pattern" to "mmm yyyy")
        ColumnFormat.DATE_TIME -> mapOf("type" to "DATE_TIME", "pattern" to "dd/mm/yyyy hh:mm")
    }

private fun number(pattern: String): Json = mapOf("numberFormat" to mapOf("type" to "NUMBER", "pattern" to pattern))

private fun filled(color: String): Json = mapOf("backgroundColorStyle" to mapOf("rgbColor" to rgb(color)))

private fun rgb(hex: String): Json = listOf("red", "green", "blue")
    .zip(hex.chunked(2)) { name, value -> name to value.toInt(16) / 255.0 }
    .toMap()

private fun request(name: String, vararg fields: Pair<String, Any>): Json = mapOf(name to mapOf(*fields))

private fun addSheet(id: Int, title: String, index: Int, rows: Int, columns: Int, frozenRows: Int, frozenColumns: Int) = request(
    "addSheet",
    "properties" to mapOf(
        "sheetId" to id,
        "title" to title,
        "index" to index,
        "gridProperties" to mapOf(
            "rowCount" to rows,
            "columnCount" to columns,
            "frozenRowCount" to frozenRows,
            "frozenColumnCount" to frozenColumns,
        ),
    ),
)

/** Without an end row, the range reaches the bottom of the tab. */
private fun range(sheetId: Int, firstRow: Int, endRow: Int? = null, firstColumn: Int, endColumn: Int): Json = buildMap {
    put("sheetId", sheetId)
    put("startRowIndex", firstRow)
    endRow?.let { put("endRowIndex", it) }
    put("startColumnIndex", firstColumn)
    put("endColumnIndex", endColumn)
}

private fun writeRows(sheetId: Int, rows: List<List<Json>>, fields: String) = request(
    "updateCells",
    "start" to mapOf("sheetId" to sheetId, "rowIndex" to 0, "columnIndex" to 0),
    "rows" to rows.map { mapOf("values" to it) },
    "fields" to fields,
)

private fun formatCells(range: Json, format: Json, fields: String) =
    request("repeatCell", "range" to range, "cell" to mapOf("userEnteredFormat" to format), "fields" to fields)

private fun dropDown(range: Json, options: Options) = request(
    "setDataValidation",
    "range" to range,
    "rule" to mapOf(
        "condition" to when (options) {
            is Options.Fixed -> condition("ONE_OF_LIST", options.values)
            is Options.NamesFrom -> condition("ONE_OF_RANGE", listOf("='${options.tab}'!\$A\$2:\$A"))
        },
        "strict" to true,
        "showCustomUi" to true,
    ),
)

private fun colorWhen(formula: String, range: Json, color: String) = request(
    "addConditionalFormatRule",
    "rule" to mapOf(
        "ranges" to listOf(range),
        "booleanRule" to mapOf("condition" to condition("CUSTOM_FORMULA", listOf(formula)), "format" to filled(color) + BOLD),
    ),
)

private fun condition(type: String, values: List<String>): Json =
    mapOf("type" to type, "values" to values.map { mapOf("userEnteredValue" to it) })

private fun columnWidth(sheetId: Int, first: Int, end: Int, pixels: Int) = request(
    "updateDimensionProperties",
    "range" to mapOf("sheetId" to sheetId, "dimension" to "COLUMNS", "startIndex" to first, "endIndex" to end),
    "properties" to mapOf("pixelSize" to pixels),
    "fields" to "pixelSize",
)

private fun warnOnEdit(sheetId: Int, except: List<Json> = emptyList()) = request(
    "addProtectedRange",
    "protectedRange" to mapOf(
        "range" to mapOf("sheetId" to sheetId),
        "warningOnly" to true,
        "unprotectedRanges" to except,
    ),
)

private fun cell(value: CellValue, format: Json = emptyMap(), note: String? = null): Json = buildMap {
    when (value) {
        CellValue.Empty -> Unit
        is CellValue.Text -> put("userEnteredValue", mapOf("stringValue" to value.value))
        is CellValue.Number -> put("userEnteredValue", mapOf("numberValue" to value.value))
        is CellValue.Month -> put("userEnteredValue", mapOf("numberValue" to serialDate(value.value.atDay(1))))
        is CellValue.Formula -> put("userEnteredValue", mapOf("formulaValue" to value.value))
    }
    if (format.isNotEmpty()) put("userEnteredFormat", format)
    note?.let { put("note", it) }
}

/** Spreadsheets store dates as days since 30 December 1899. */
internal fun serialDate(date: LocalDate): Long = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date)
