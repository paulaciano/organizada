package com.ladelpueblo.organizada.data.google

import com.ladelpueblo.organizada.data.spreadsheet.MissingPartException
import com.ladelpueblo.organizada.data.spreadsheet.RowChange
import com.ladelpueblo.organizada.data.spreadsheet.SheetTab
import com.ladelpueblo.organizada.data.spreadsheet.TabChanges
import com.ladelpueblo.organizada.data.spreadsheet.paymentMethodsTab
import java.net.URLDecoder
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSheetTablesTest {
    private val answers = mutableMapOf<String, () -> String>()
    private val posted = mutableListOf<JSONObject>()
    private val tables = GoogleSheetTables(object : GoogleHttp {
        override suspend fun get(token: String, url: String) = JSONObject(
            answers.entries.first { it.key in URLDecoder.decode(url, "UTF-8") }.value(),
        )

        override suspend fun post(token: String, url: String, body: Map<String, Any>): JSONObject {
            posted += JSONObject(body)
            return JSONObject()
        }

        override suspend fun patch(token: String, url: String, body: Map<String, Any>) = error("Not used")
    })
    private val methods = paymentMethodsTab(emptyList())

    @Test
    fun A9_deletedOrInTheTrash_doesNotExist() = runTest {
        answers["/files/id"] = { """{"trashed":false}""" }
        assertTrue(tables.exists("token", "id"))
        answers["/files/id"] = { """{"trashed":true}""" }
        assertFalse(tables.exists("token", "id"))
        answers["/files/id"] = { throw GoogleApiException(404) }
        assertFalse(tables.exists("token", "id"))
    }

    @Test
    fun reads_rowsByHeader_withTheirPosition() = runTest {
        answers["fields=sheets"] = { """{"sheets":[{"properties":{"title":"Medios de pago","sheetId":4}}]}""" }
        answers["ranges='Medios de pago'"] = {
            """{"valueRanges":[{"values":[["Activo","Tipo","Nombre","Formato de resumen"],[],["Sí","","Visa"]]}]}"""
        }
        val tab = tables.read("token", "id", listOf(methods)).single()
        assertEquals(4, tab.sheetId)
        val row = tab.rows.single()
        assertEquals("the blank row above still counts", 2, row.index)
        assertEquals(mapOf("Nombre" to "Visa", "Tipo" to null, "Formato de resumen" to null, "Activo" to "Sí"), row.cells)
    }

    @Test
    fun missingTab_isNamed() {
        answers["fields=sheets"] = { """{"sheets":[]}""" }
        val missing = assertThrows(MissingPartException::class.java) {
            runTest { tables.read("token", "id", listOf(methods)) }
        }
        assertEquals("Medios de pago", missing.part)
    }

    @Test
    fun Y3_writes_onlyTheGivenColumns_andDeletesFromTheBottom() = runTest {
        // The user's own column is between B and D.
        val tab = SheetTab("Prueba", 7, mapOf("ID" to 0, "Monto" to 1, "Detalle" to 3), emptyList())
        tables.write(
            "token",
            "id",
            listOf(TabChanges(tab, listOf(
                RowChange.Delete(2),
                RowChange.Update(5, mapOf("ID" to "a", "Monto" to 12.5, "Detalle" to "=1+1")),
                RowChange.Delete(9),
                RowChange.Append(mapOf("ID" to "b", "Monto" to 1, "Detalle" to null)),
            ))),
        )
        val expected = """{"requests":[
            {"updateCells":{"start":{"sheetId":7,"rowIndex":5,"columnIndex":0},"fields":"userEnteredValue",
              "rows":[{"values":[{"userEnteredValue":{"stringValue":"a"}},{"userEnteredValue":{"numberValue":12.5}}]}]}},
            {"updateCells":{"start":{"sheetId":7,"rowIndex":5,"columnIndex":3},"fields":"userEnteredValue",
              "rows":[{"values":[{"userEnteredValue":{"stringValue":"=1+1"}}]}]}},
            {"appendCells":{"sheetId":7,"fields":"userEnteredValue",
              "rows":[{"values":[{"userEnteredValue":{"stringValue":"b"}},{"userEnteredValue":{"numberValue":1}},{},{}]}]}},
            {"deleteDimension":{"range":{"sheetId":7,"dimension":"ROWS","startIndex":9,"endIndex":10}}},
            {"deleteDimension":{"range":{"sheetId":7,"dimension":"ROWS","startIndex":2,"endIndex":3}}}]}"""
        assertEquals(plain(JSONObject(expected)), plain(posted.single()))
    }
}

/** Maps, lists and doubles, which can be compared. */
private fun plain(value: Any?): Any? = when (value) {
    is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
    is JSONArray -> List(value.length()) { plain(value.get(it)) }
    is Number -> value.toDouble()
    else -> value
}
