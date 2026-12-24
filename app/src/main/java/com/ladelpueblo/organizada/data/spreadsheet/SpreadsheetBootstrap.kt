package com.ladelpueblo.organizada.data.spreadsheet

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val SPREADSHEET_NAME = "Organizada - Finanzas"

/** Each variant keeps its own folder and spreadsheet (A3). */
enum class Variant(val marker: String, val folder: String) {
    REAL("real", "Organizada"),
    DEVELOPMENT("dev", "Organizada (dev)"),
}

data class Spreadsheet(val id: String) {
    val url get() = "https://docs.google.com/spreadsheets/d/$id/edit"
}

interface SpreadsheetGateway {
    suspend fun find(token: String): Spreadsheet?

    /** Creates it empty but already marked, so an interrupted attempt is found by the next one. */
    suspend fun create(token: String): Spreadsheet

    suspend fun isComplete(token: String, spreadsheet: Spreadsheet): Boolean

    /** From now on [find] ignores it, even if it is taken out of the trash. */
    suspend fun release(token: String, spreadsheet: Spreadsheet)

    /** All or nothing: it either applies the whole layout or leaves the spreadsheet as it was. */
    suspend fun fill(token: String, spreadsheet: Spreadsheet, layout: SpreadsheetLayout)
}

class SpreadsheetBootstrap(
    private val gateway: SpreadsheetGateway,
    private val newLayout: () -> SpreadsheetLayout,
) {
    // Two attempts at once would both find nothing and create two spreadsheets (A2).
    private val oneAtATime = Mutex()

    suspend fun findOrCreate(token: String, onCreating: () -> Unit): Spreadsheet = oneAtATime.withLock {
        val found = gateway.find(token)
        if (found != null && gateway.isComplete(token, found)) return found
        onCreating()
        val spreadsheet = found ?: gateway.create(token)
        gateway.fill(token, spreadsheet, newLayout())
        spreadsheet
    }

    suspend fun release(token: String, spreadsheet: Spreadsheet) = oneAtATime.withLock { gateway.release(token, spreadsheet) }
}
