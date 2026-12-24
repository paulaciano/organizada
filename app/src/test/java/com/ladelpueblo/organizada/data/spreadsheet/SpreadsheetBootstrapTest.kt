package com.ladelpueblo.organizada.data.spreadsheet

import java.io.IOException
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
    fun A2_reopeningWhileCreating_createsOnlyOne() = runTest {
        drive.creation = CompletableDeferred()
        val closedScreen = launch { bootstrap.findOrCreate("token") {} }
        testScheduler.runCurrent()
        closedScreen.cancel()
        val reopened = async { bootstrap.findOrCreate("token") {} }
        testScheduler.runCurrent()
        drive.creation.complete(Unit)

        assertEquals(listOf(reopened.await()), drive.files)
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
    var creation = CompletableDeferred(Unit)
    private val complete = mutableSetOf<Spreadsheet>()

    override suspend fun find(token: String) = files.firstOrNull().also { yield() }

    override suspend fun create(token: String): Spreadsheet {
        // Like a real request: once sent, cancelling does not stop it.
        withContext(NonCancellable) { creation.await() }
        val created = Spreadsheet("file-${files.size}").also { files += it }
        currentCoroutineContext().ensureActive()
        return created
    }

    override suspend fun isComplete(token: String, spreadsheet: Spreadsheet) = spreadsheet in complete

    override suspend fun release(token: String, spreadsheet: Spreadsheet) = error("Not used")

    override suspend fun fill(token: String, spreadsheet: Spreadsheet, layout: SpreadsheetLayout) {
        if (failNextFill) {
            failNextFill = false
            throw IOException()
        }
        fills++
        complete += spreadsheet
    }
}
