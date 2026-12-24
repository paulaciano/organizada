package com.ladelpueblo.organizada.sync

import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.data.local.CategoryRow
import com.ladelpueblo.organizada.data.local.ChangeKind
import com.ladelpueblo.organizada.data.local.LocalDatabase
import com.ladelpueblo.organizada.data.local.PaymentMethodRow
import com.ladelpueblo.organizada.data.local.PendingChange
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SheetContent
import com.ladelpueblo.organizada.data.local.SyncProblem
import com.ladelpueblo.organizada.data.local.SyncStatus
import com.ladelpueblo.organizada.data.spreadsheet.InvalidCellException
import com.ladelpueblo.organizada.data.spreadsheet.MissingPartException
import com.ladelpueblo.organizada.data.spreadsheet.RowChange
import com.ladelpueblo.organizada.data.spreadsheet.SheetRow
import com.ladelpueblo.organizada.data.spreadsheet.SheetTab
import com.ladelpueblo.organizada.data.spreadsheet.SheetTables
import com.ladelpueblo.organizada.data.spreadsheet.categoriesTab
import com.ladelpueblo.organizada.data.spreadsheet.missingCells
import com.ladelpueblo.organizada.data.spreadsheet.movementsTab
import com.ladelpueblo.organizada.data.spreadsheet.paymentMethodsTab
import com.ladelpueblo.organizada.data.spreadsheet.text
import com.ladelpueblo.organizada.data.spreadsheet.toCategory
import com.ladelpueblo.organizada.data.spreadsheet.toCells
import com.ladelpueblo.organizada.data.spreadsheet.toMovement
import com.ladelpueblo.organizada.data.spreadsheet.toPaymentMethod
import com.ladelpueblo.organizada.domain.Movement
import java.io.IOException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncResult { DONE, TRY_LATER }

private val syncedTabs = listOf(movementsTab, categoriesTab(emptyList()), paymentMethodsTab(emptyList()))

/** Uploads the waiting changes and brings what changed in the spreadsheet (02-architecture.md). */
class Synchronizer(
    private val access: GoogleAccess,
    private val sheets: SheetTables,
    private val database: LocalDatabase,
    private val logFailure: (Exception) -> Unit = {},
    private val now: () -> LocalDateTime = { LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS) },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    // Two at once could both miss a row that the other is adding, and add it twice (Y9).
    private val oneAtATime = Mutex()

    suspend fun sync(): SyncResult = oneAtATime.withLock {
        val session = database.session().current() ?: return SyncResult.DONE
        val status = try {
            withToken(session) { token -> sync(token, session) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure(e)
            if (e is IOException || (e is GoogleApiException && e.isTemporary)) return SyncResult.TRY_LATER
            when (e) {
                is AccessLostException -> SyncStatus(SyncProblem.ACCESS_LOST)
                is MissingPartException -> SyncStatus(SyncProblem.SPREADSHEET_CHANGED, e.part)
                else -> SyncStatus(SyncProblem.UNEXPECTED)
            }
        }
        database.sync().saveStatus(session.spreadsheetId, status)
        SyncResult.DONE
    }

    private suspend fun sync(token: String, session: Session): SyncStatus {
        if (!sheets.exists(token, session.spreadsheetId)) return SyncStatus(SyncProblem.SPREADSHEET_MISSING)
        val (movementRows, categoryRows, methodRows) = sheets.read(token, session.spreadsheetId, syncedTabs)
        val invalid = mutableListOf<String>()
        val categories = categoryRows.parse(invalid) { row -> row.toCategory() }
        val methods = methodRows.parse(invalid) { row -> row.toPaymentMethod() }
        val pending = database.movements().pendingChanges()
        val plan = plan(movementRows, pending) { row, id ->
            row.toMovement(id, categories.associateBy { it.name }, methods.map { it.name }.toSet(), now())
        }
        if (plan.changes.isNotEmpty()) sheets.write(token, session.spreadsheetId, movementRows, plan.changes)
        database.sync().merge(
            session.spreadsheetId,
            uploaded = pending,
            SheetContent(
                plan.movements,
                categories.mapIndexed { position, category -> CategoryRow(category, position) },
                methods.mapIndexed { position, method -> PaymentMethodRow(method, position) },
            ),
        )
        invalid += plan.invalid
        return SyncStatus(invalidRows = invalid.size, detail = invalid.firstOrNull())
    }

    private class Plan(val changes: List<RowChange>, val movements: List<Movement>, val invalid: List<String>)

    private suspend fun plan(
        tab: SheetTab,
        pending: List<PendingChange>,
        parse: (SheetRow, id: String) -> Movement,
    ): Plan {
        val waiting = pending.associateBy { it.movementId }
        val changes = mutableListOf<RowChange>()
        val movements = mutableListOf<Movement>()
        val invalid = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (row in tab.rows) {
            // A row copied by hand repeats the ID of the original: it is another movement (Y5).
            val id = row.text("ID")?.takeIf(seen::add) ?: newId().also(seen::add)
            val change = waiting[id]
            if (change != null) {
                // The local change wins (Y4).
                when (change.kind) {
                    ChangeKind.DELETE -> changes += RowChange.Delete(row.index)
                    ChangeKind.SAVE -> local(id)?.let { changes += RowChange.Update(row.index, it.toCells()) }
                }
                continue
            }
            val missing = try {
                val movement = parse(row, id)
                movements += movement
                row.missingCells(movement)
            } catch (e: InvalidCellException) {
                invalid += describe(tab, row, e)
                mapOf("ID" to id).filterValues { it != row.text("ID") }
            }
            if (missing.isNotEmpty()) changes += RowChange.Update(row.index, missing)
        }
        pending.filter { it.kind == ChangeKind.SAVE && it.movementId !in seen }
            .mapNotNull { local(it.movementId) }
            .mapTo(changes) { RowChange.Append(it.toCells()) }
        return Plan(changes, movements, invalid)
    }

    private suspend fun local(id: String) = database.movements().byId(id)?.movement

    private fun <T : Any> SheetTab.parse(invalid: MutableList<String>, read: (SheetRow) -> T?): List<T> = rows
        .sortedBy { (it.cells["Orden"] as? Number)?.toDouble() ?: Double.MAX_VALUE }
        .mapNotNull { row ->
            try {
                read(row)
            } catch (e: InvalidCellException) {
                invalid += describe(this, row, e)
                null
            }
        }

    private fun describe(tab: SheetTab, row: SheetRow, problem: InvalidCellException) =
        "${tab.name}, fila ${row.index + 1}, ${problem.column}"

    private suspend fun <T> withToken(session: Session, block: suspend (String) -> T): T {
        val token = token(session)
        return try {
            block(token)
        } catch (e: GoogleApiException) {
            if (!e.isTokenRejected) throw e
            access.discardToken(token)
            try {
                block(token(session))
            } catch (again: GoogleApiException) {
                throw if (again.isTokenRejected) AccessLostException() else again
            }
        }
    }

    private suspend fun token(session: Session): String =
        (access.authorize(session.email) as? Authorization.Granted)?.token ?: throw AccessLostException()
}

private class AccessLostException : Exception("Access to the spreadsheet is no longer granted")
