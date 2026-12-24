package com.ladelpueblo.organizada.data.google

import com.ladelpueblo.organizada.data.spreadsheet.COMPLETE_MARKER
import com.ladelpueblo.organizada.data.spreadsheet.Spreadsheet
import com.ladelpueblo.organizada.data.spreadsheet.Variant
import com.ladelpueblo.organizada.data.spreadsheet.newSpreadsheetLayout
import java.net.URLDecoder
import java.time.YearMonth
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSpreadsheetGatewayTest {
    private val google = FakeGoogleHttp()
    private val real = GoogleSpreadsheetGateway(google, Variant.REAL)
    private val development = GoogleSpreadsheetGateway(google, Variant.DEVELOPMENT)

    @Test
    fun A1_createsTheSpreadsheetInsideItsFolder() = runTest {
        val spreadsheet = real.create("token")
        val (folder, file) = google.files
        assertEquals("Organizada", folder.name)
        assertEquals(listOf("root"), folder.parents)
        assertEquals("Organizada - Finanzas", file.name)
        assertEquals(listOf(folder.id), file.parents)
        assertEquals(file.id, spreadsheet.id)
    }

    @Test
    fun A2_findsWhatItCreated() = runTest {
        assertNull(real.find("token"))
        assertEquals(real.create("token"), real.find("token"))
    }

    @Test
    fun A2_severalSpreadsheets_findsTheOldest() = runTest {
        val oldest = real.create("token")
        real.create("token")
        assertEquals(oldest, real.find("token"))
    }

    @Test
    fun A2_spreadsheetInTheTrash_isNotFound() = runTest {
        real.create("token")
        google.files.forEach { it.trashed = true }
        assertNull(real.find("token"))
    }

    @Test
    fun A9_replacedSpreadsheet_isNotFoundEvenOutOfTheTrash() = runTest {
        val old = real.create("token")
        real.release("token", old)
        assertNull(real.find("token"))
        val new = real.create("token")
        assertEquals(new, real.find("token"))
        real.release("token", Spreadsheet("deleted for good"))
    }

    @Test
    fun A3_eachVariantUsesItsOwnFolderAndSpreadsheet() = runTest {
        val spreadsheet = real.create("token")
        assertNull(development.find("token"))

        val test = development.create("token")
        assertEquals(listOf("Organizada", "Organizada (dev)"), google.files.map { it.name }.filter { "Finanzas" !in it })
        assertEquals(spreadsheet, real.find("token"))
        assertEquals(test, development.find("token"))
    }

    @Test
    fun A6_reusesTheFolderOfAnInterruptedCreation() = runTest {
        real.create("token")
        google.files.removeAt(1)
        real.create("token")
        assertEquals(1, google.files.count { it.name == "Organizada" })
    }

    @Test
    fun A6_isCompleteOnlyWithTheMark() = runTest {
        val spreadsheet = Spreadsheet("id")
        google.sheetsAnswer = "{}"
        assertFalse(real.isComplete("token", spreadsheet))
        google.sheetsAnswer = """{"developerMetadata":[{"metadataKey":"$COMPLETE_MARKER"}]}"""
        assertTrue(real.isComplete("token", spreadsheet))
    }

    @Test
    fun fill_replacesTheDefaultTab_evenIfGoogleOmitsItsZeroId() = runTest {
        google.sheetsAnswer = """{"sheets":[{"properties":{}}]}"""
        real.fill("token", Spreadsheet("id"), newSpreadsheetLayout(YearMonth.of(2027, 1)))

        val requests = JSONObject(google.batches.single()).getJSONArray("requests")
        val deleted = (0 until requests.length()).mapNotNull { requests.getJSONObject(it).optJSONObject("deleteSheet") }
        assertEquals(listOf(0), deleted.map { it.getInt("sheetId") })
    }
}

private class DriveFile(val id: String, val name: String, val parents: List<*>, var properties: Map<*, *>) {
    var trashed = false
}

/** Keeps files in creation order and answers searches from the query, like Drive does. */
private class FakeGoogleHttp : GoogleHttp {
    val files = mutableListOf<DriveFile>()
    val batches = mutableListOf<Map<String, Any>>()
    var sheetsAnswer = "{}"

    override suspend fun get(token: String, url: String): JSONObject {
        if ("/drive/" !in url) return JSONObject(sheetsAnswer)
        val parameters = url.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
        val query = URLDecoder.decode(parameters.getValue("q"), "UTF-8")
        val wanted = MARKER.findAll(query).associate { it.groupValues[1] to it.groupValues[2] }
        val found = files.filter { it.properties == wanted && !("trashed=false" in query && it.trashed) }
        val sorted = if (parameters["orderBy"] == "createdTime") found else found.reversed()
        return JSONObject(mapOf("files" to sorted.map { mapOf("id" to it.id) }))
    }

    override suspend fun post(token: String, url: String, body: Map<String, Any>): JSONObject {
        if ("/drive/" !in url) {
            batches += body
            return JSONObject()
        }
        val properties = body["appProperties"] as? Map<*, *> ?: emptyMap<String, String>()
        val file = DriveFile("file-${files.size}", body["name"] as String, body["parents"] as List<*>, properties)
        files += file
        return JSONObject(mapOf("id" to file.id))
    }

    override suspend fun patch(token: String, url: String, body: Map<String, Any>): JSONObject {
        val file = files.find { it.id == url.substringAfterLast('/').substringBefore('?') } ?: throw GoogleApiException(404)
        file.properties += body["appProperties"] as Map<*, *>
        return JSONObject()
    }

    private companion object {
        val MARKER = Regex("key='([^']*)' and value='([^']*)'")
    }
}
