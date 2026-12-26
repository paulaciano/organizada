package com.ladelpueblo.organizada.data.google

import com.ladelpueblo.organizada.data.spreadsheet.BudgetCell
import com.ladelpueblo.organizada.data.spreadsheet.BudgetChanges
import com.ladelpueblo.organizada.data.spreadsheet.BudgetSheet
import com.ladelpueblo.organizada.data.spreadsheet.BudgetTab
import com.ladelpueblo.organizada.data.spreadsheet.DataTab
import com.ladelpueblo.organizada.data.spreadsheet.Json
import com.ladelpueblo.organizada.data.spreadsheet.MissingPartException
import com.ladelpueblo.organizada.data.spreadsheet.RowChange
import com.ladelpueblo.organizada.data.spreadsheet.SheetTab
import com.ladelpueblo.organizada.data.spreadsheet.SheetTables
import com.ladelpueblo.organizada.data.spreadsheet.TabChanges
import com.ladelpueblo.organizada.data.spreadsheet.budgetRequests
import com.ladelpueblo.organizada.data.spreadsheet.sheetTab
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

class GoogleSheetTables(private val http: GoogleHttp) : SheetTables {
    override suspend fun exists(token: String, spreadsheetId: String): Boolean = try {
        !http.get(token, "$FILES_URL/$spreadsheetId?fields=trashed").optBoolean("trashed")
    } catch (e: GoogleApiException) {
        if (e.status == 404) false else throw e
    }

    override suspend fun read(token: String, spreadsheetId: String, tabs: List<DataTab>): List<SheetTab> {
        val url = "$SHEETS_URL/$spreadsheetId"
        val sheetIds = http.get(token, "$url?fields=sheets(properties(sheetId,title))").optJSONArray("sheets").objects()
            .map { it.getJSONObject("properties") }
            .associate { it.getString("title") to it.optInt("sheetId") }
        tabs.forEach { if (it.name !in sheetIds) throw MissingPartException(it.name) }
        val ranges = tabs.joinToString("&") { "ranges=" + URLEncoder.encode("'${it.name}'", "UTF-8") }
        val answer = http.get(token, "$url/values:batchGet?$ranges&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=SERIAL_NUMBER")
            .getJSONArray("valueRanges").objects()
        return tabs.zip(answer) { tab, range ->
            sheetTab(tab, sheetIds.getValue(tab.name), range.optJSONArray("values").rows())
        }
    }

    override suspend fun readBudget(token: String, spreadsheetId: String): BudgetSheet {
        val range = URLEncoder.encode("'${BudgetTab.NAME}'", "UTF-8")
        val fields = "sheets(properties(sheetId),protectedRanges(protectedRangeId,range)," +
            "data(rowData(values(userEnteredValue,effectiveValue))))"
        val sheet = try {
            http.get(token, "$SHEETS_URL/$spreadsheetId?ranges=$range&fields=$fields").getJSONArray("sheets").getJSONObject(0)
        } catch (e: GoogleApiException) {
            // The answer to a range in a tab that does not exist.
            throw if (e.status == 400) MissingPartException(BudgetTab.NAME) else e
        }
        val rows = sheet.optJSONArray("data").objects().firstOrNull()?.optJSONArray("rowData").objects()
        return BudgetSheet(
            sheetId = sheet.getJSONObject("properties").optInt("sheetId"),
            protectionId = sheet.optJSONArray("protectedRanges").objects().firstOrNull { it.coversTheWholeTab }?.getInt("protectedRangeId"),
            rows = rows.map { row ->
                row.optJSONArray("values").objects().map {
                    BudgetCell(it.optJSONObject("effectiveValue").content(), it.optJSONObject("userEnteredValue").content())
                }
            },
        )
    }

    override suspend fun write(token: String, spreadsheetId: String, changes: List<TabChanges>, budget: BudgetChanges) {
        http.post(
            token,
            "$SHEETS_URL/$spreadsheetId:batchUpdate?fields=spreadsheetId",
            mapOf("requests" to changes.flatMap { rowRequests(it.tab, it.rows) } + budgetRequests(budget)),
        )
    }
}

private val JSONObject.coversTheWholeTab: Boolean
    get() = optJSONObject("range").let { it != null && !it.has("startRowIndex") && !it.has("startColumnIndex") }

/** Null when blank or an error. */
private fun JSONObject?.content(): Any? =
    this?.let { listOf("numberValue", "formulaValue", "stringValue", "boolValue").firstNotNullOfOrNull(it::opt) }

private fun JSONArray?.rows(): List<List<Any?>> = if (this == null) emptyList() else List(length()) { row ->
    val cells = getJSONArray(row)
    List(cells.length()) { cells.get(it).takeUnless { value -> value == JSONObject.NULL } }
}

/** Rows are deleted last and from the bottom, so the positions of the others are still right. */
internal fun rowRequests(tab: SheetTab, changes: List<RowChange>): List<Json> =
    changes.filterIsInstance<RowChange.Update>().flatMap { updateRequests(tab, it) } +
        changes.filterIsInstance<RowChange.Append>().map { appendRequest(tab, it) } +
        changes.filterIsInstance<RowChange.Delete>().sortedByDescending { it.index }.map { deleteRequest(tab, it) }

private fun updateRequests(tab: SheetTab, change: RowChange.Update): List<Json> {
    val values = change.cells.mapKeys { (column, _) -> tab.columns.getValue(column) }.toSortedMap()
    // One request per run of neighboring columns: the ones in between may belong to the user.
    val runs = mutableListOf<MutableList<Int>>()
    for (column in values.keys) {
        if (runs.lastOrNull()?.last() == column - 1) runs.last() += column else runs += mutableListOf(column)
    }
    return runs.map { run ->
        mapOf(
            "updateCells" to mapOf(
                "start" to mapOf("sheetId" to tab.sheetId, "rowIndex" to change.index, "columnIndex" to run.first()),
                "rows" to listOf(mapOf("values" to run.map { cell(values[it]) })),
                "fields" to "userEnteredValue",
            ),
        )
    }
}

private fun appendRequest(tab: SheetTab, change: RowChange.Append): Json {
    val values = change.cells.mapKeys { (column, _) -> tab.columns.getValue(column) }
    return mapOf(
        "appendCells" to mapOf(
            "sheetId" to tab.sheetId,
            "rows" to listOf(mapOf("values" to (0..values.keys.max()).map { cell(values[it]) })),
            "fields" to "userEnteredValue",
        ),
    )
}

private fun deleteRequest(tab: SheetTab, change: RowChange.Delete): Json = mapOf(
    "deleteDimension" to mapOf(
        "range" to mapOf(
            "sheetId" to tab.sheetId,
            "dimension" to "ROWS",
            "startIndex" to change.index,
            "endIndex" to change.index + 1,
        ),
    ),
)

/** Text always goes as text, so a name that starts with `=` never becomes a formula (05-security.md). */
private fun cell(value: Any?): Json = when (value) {
    null -> emptyMap()
    is Number -> mapOf("userEnteredValue" to mapOf("numberValue" to value))
    else -> mapOf("userEnteredValue" to mapOf("stringValue" to value.toString()))
}
