package com.ladelpueblo.organizada.data.spreadsheet

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("UNCHECKED_CAST")
class LayoutRequestsTest {
    private val layout = newSpreadsheetLayout(YearMonth.of(2027, 1))
    private val requests = layoutRequests(layout, defaultSheetIds = listOf(0))
    private val sheets = all("addSheet").map { it["properties"] as Json }
    private val ids = sheets.associate { it["title"] as String to it["sheetId"] as Int }

    @Test
    fun A1_createsEveryTabInOrderAndRemovesTheDefaultOne() {
        assertEquals(
            listOf("Movimientos", "Categorías", "Reglas", "Medios de pago", "Resúmenes", "Presupuesto"),
            sheets.sortedBy { it["index"] as Int }.map { it["title"] },
        )
        assertEquals(listOf(0), all("deleteSheet").map { it["sheetId"] })
        assertTrue(0 !in ids.values)
    }

    @Test
    fun A1_tabsExistBeforeAnythingRefersToThem() {
        val names = requests.map { it.keys.single() }
        assertTrue(names.lastIndexOf("addSheet") < names.indexOf("updateCells"))
        assertTrue(names.lastIndexOf("addSheet") < names.indexOf("setDataValidation"))
    }

    @Test
    fun A4_warnsOnEveryTabExceptReglas() {
        val protections = all("addProtectedRange").map { it["protectedRange"] as Json }
        assertTrue(protections.all { it["warningOnly"] == true })
        assertEquals(ids.filterKeys { it != "Reglas" }.values.toSet(), protections.map { sheetId(it["range"]) }.toSet())
    }

    @Test
    fun A4_onlyBudgetCellsAreFreeInPresupuesto() {
        val budgetId = ids.getValue("Presupuesto")
        val free = all("addProtectedRange").map { it["protectedRange"] as Json }
            .single { sheetId(it["range"]) == budgetId }["unprotectedRanges"] as List<Json>
        val cells = free.flatMap { range ->
            (range["startRowIndex"] as Int until range["endRowIndex"] as Int).map { it to range["startColumnIndex"] as Int }
        }
        val expected = layout.budget.rows.flatMapIndexed { row, content -> content.editableColumns.map { row to it } }
        assertEquals(expected.toSet(), cells.toSet())
        assertEquals(expected.size, cells.size)
    }

    @Test
    fun A5_setsLocaleAndTimeZoneFirst() {
        val properties = (requests.first()["updateSpreadsheetProperties"] as Json)["properties"]
        assertEquals(mapOf("locale" to "es_AR", "timeZone" to "America/Argentina/Buenos_Aires"), properties)
    }

    @Test
    fun B6_usdRowsAreColoredOnlyWhenTheyShowSomething() {
        val rules = all("addConditionalFormatRule").map { it["rule"] as Json }
        val formulas = rules.map { rule ->
            val condition = (rule["booleanRule"] as Json)["condition"] as Json
            (condition["values"] as List<Json>).single()["userEnteredValue"]
        }
        assertEquals(listOf("=\$A35<>\"\"", "=\$A36=\"Resultado en dólares\""), formulas)
    }

    @Test
    fun A6_marksTheSpreadsheetAsCompleteInTheSameBatch() {
        val metadata = all("createDeveloperMetadata").single()["developerMetadata"] as Json
        assertEquals(COMPLETE_MARKER, metadata["metadataKey"])
    }

    @Test
    fun dates_areDaysSinceTheSpreadsheetEpoch() {
        assertEquals(1L, serialDate(LocalDate.of(1899, 12, 31)))
        assertEquals(45658L, serialDate(LocalDate.of(2025, 1, 1)))
    }

    private fun all(name: String) = requests.mapNotNull { it[name] as Json? }
    private fun sheetId(range: Any?) = (range as Json)["sheetId"] as Int
}
