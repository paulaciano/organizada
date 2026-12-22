package com.ladelpueblo.organizada.data.spreadsheet

import java.io.IOException
import java.time.YearMonth
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpreadsheetBootstrapTest {
    private val drive = FakeDrive()
    private val bootstrap = SpreadsheetBootstrap(drive) { newSpreadsheetLayout(YearMonth.of(2027, 1)) }

    @Test
    fun A1_firstTime_createsAndFillsTheSpreadsheet() = runTest {
        var creating = false
        val spreadsheet = bootstrap.findOrCreate("token") { creating = true }
        assertEquals(listOf(spreadsheet), drive.files)
        assertTrue(drive.isComplete("token", spreadsheet))
        assertTrue(creating)
    }

    @Test
    fun A2_existingSpreadsheet_isUsedAsItIs() = runTest {
        val first = bootstrap.findOrCreate("token") {}
        var creating = false
        assertEquals(first, bootstrap.findOrCreate("token") { creating = true })
        assertEquals(1, drive.fills)
        assertFalse(creating)
    }

    @Test
    fun A2_twoAttemptsAtOnce_createOnlyOne() = runTest {
        repeat(2) { launch { bootstrap.findOrCreate("token") {} } }
        testScheduler.advanceUntilIdle()
        assertEquals(1, drive.files.size)
        assertEquals(1, drive.fills)
    }

    @Test
    fun A6_interruptedCreation_isCompletedOnTheNextTry() = runTest {
        drive.failNextFill = true
        assertTrue(runCatching { bootstrap.findOrCreate("token") {} }.exceptionOrNull() is IOException)

        val spreadsheet = bootstrap.findOrCreate("token") {}
        assertEquals(listOf(spreadsheet), drive.files)
        assertTrue(drive.isComplete("token", spreadsheet))
    }
}

private class FakeDrive : SpreadsheetGateway {
    val files = mutableListOf<Spreadsheet>()
    var fills = 0
    var failNextFill = false
    private val complete = mutableSetOf<Spreadsheet>()

    override suspend fun find(token: String) = files.firstOrNull().also { yield() }

    override suspend fun create(token: String): Spreadsheet {
        yield()
        return Spreadsheet("file-${files.size}").also { files += it }
    }

    override suspend fun isComplete(token: String, spreadsheet: Spreadsheet) = spreadsheet in complete

    override suspend fun fill(token: String, spreadsheet: Spreadsheet, layout: SpreadsheetLayout) {
        if (failNextFill) {
            failNextFill = false
            throw IOException()
        }
        fills++
        complete += spreadsheet
    }
}
