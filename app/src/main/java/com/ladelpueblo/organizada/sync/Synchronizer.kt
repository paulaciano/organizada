package com.ladelpueblo.organizada.sync

import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.data.local.CategoryRow
import com.ladelpueblo.organizada.data.local.ChangeKind
import com.ladelpueblo.organizada.data.local.ChangeTarget
import com.ladelpueblo.organizada.data.local.LocalDatabase
import com.ladelpueblo.organizada.data.local.PaymentMethodRow
import com.ladelpueblo.organizada.data.local.PendingChange
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SheetContent
import com.ladelpueblo.organizada.data.local.SyncProblem
import com.ladelpueblo.organizada.data.local.SyncStatus
import com.ladelpueblo.organizada.data.spreadsheet.Cells
import com.ladelpueblo.organizada.data.spreadsheet.InvalidCellException
import com.ladelpueblo.organizada.data.spreadsheet.MissingPartException
import com.ladelpueblo.organizada.data.spreadsheet.RowChange
import com.ladelpueblo.organizada.data.spreadsheet.SheetRow
import com.ladelpueblo.organizada.data.spreadsheet.SheetTab
import com.ladelpueblo.organizada.data.spreadsheet.SheetTables
import com.ladelpueblo.organizada.data.spreadsheet.TabChanges
import com.ladelpueblo.organizada.data.spreadsheet.categoriesTab
import com.ladelpueblo.organizada.data.spreadsheet.missingCells
import com.ladelpueblo.organizada.data.spreadsheet.movementsTab
import com.ladelpueblo.organizada.data.spreadsheet.paymentMethodsTab
import com.ladelpueblo.organizada.data.spreadsheet.planBudget
import com.ladelpueblo.organizada.data.spreadsheet.rulesTab
import com.ladelpueblo.organizada.data.spreadsheet.statementsTab
import com.ladelpueblo.organizada.data.spreadsheet.text
import com.ladelpueblo.organizada.data.spreadsheet.toCategory
import com.ladelpueblo.organizada.data.spreadsheet.toCells
import com.ladelpueblo.organizada.data.spreadsheet.toMovement
import com.ladelpueblo.organizada.data.spreadsheet.toPaymentMethod
import com.ladelpueblo.organizada.data.spreadsheet.toRule
import com.ladelpueblo.organizada.data.spreadsheet.toStatement
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.hasBudgetColumns
import com.ladelpueblo.organizada.domain.monthOf
import com.ladelpueblo.organizada.domain.normalize
import java.io.IOException
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncResult { DONE, TRY_LATER }

private const val ATTEMPTS = 3
private const val MAX_VALUE = 40
private val LINE_BREAKS = Regex("\\s+")

private val syncedTabs = listOf(movementsTab, rulesTab, statementsTab, categoriesTab(emptyList()), paymentMethodsTab(emptyList()))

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
        repeat(ATTEMPTS) { trySync(token, session)?.let { return it } }
        throw IOException("The spreadsheet did not stop changing")
    }

    /** Null, with nothing written, if the spreadsheet changed since it was read. */
    private suspend fun trySync(token: String, session: Session): SyncStatus? {
        if (!sheets.exists(token, session.spreadsheetId)) return SyncStatus(SyncProblem.SPREADSHEET_MISSING)
        val (movementRows, ruleRows, statementRows, categoryRows, methodRows) = sheets.read(token, session.spreadsheetId, syncedTabs)
        val invalid = mutableListOf<String>()
        val categories = categoryRows.parse(invalid) { row -> row.toCategory() }.associateBy { it.name }
        val methods = methodRows.parse(invalid) { row -> row.toPaymentMethod() }
        val pending = database.movements().pendingChanges()
        val movements = planMovements(movementRows, pending.filter { it.target == ChangeTarget.MOVEMENT }) { row, id ->
            row.toMovement(id, categories, methods, now())
        }
        val rules = planByKey(
            ruleRows,
            waiting = pending.filter { it.target == ChangeTarget.RULE }.associate { it.key to localRule(it.key)?.toCells() },
            keyOf = { normalize(it.text("Patrón").orEmpty()) },
        ) { it.toRule(categories) }
        val statements = planByKey(
            statementRows,
            waiting = pending.filter { it.target == ChangeTarget.STATEMENT }.associate { it.key to localStatement(it.key)?.toCells() },
            keyOf = { it.text("ID").orEmpty() },
        ) { it.toStatement(now()) }
        val changes = listOf(
            TabChanges(movementRows, movements.changes),
            TabChanges(ruleRows, rules.changes),
            TabChanges(statementRows, statements.changes),
        ).filter { it.rows.isNotEmpty() }
        val budgetSheet = sheets.readBudget(token, session.spreadsheetId)
        val waitingBudgets = pending.filter { it.target == ChangeTarget.BUDGET }.associate { change ->
            change.key to database.budgets().byKey(change.key)?.budget?.cents
        }
        val budget = planBudget(
            budgetSheet,
            movementRows.columns,
            categories.keys,
            waitingBudgets,
            needed = monthsInUse(movements.records, pending) + waitingBudgets.keys.map(::monthOf),
        )
        if (changes.isNotEmpty() || !budget.changes.isEmpty) {
            // Changes go by row number: if someone just sorted the rows, they would land on another movement (Y3).
            val latest = sheets.read(token, session.spreadsheetId, listOf(movementsTab, rulesTab, statementsTab))
            if (latest != listOf(movementRows, ruleRows, statementRows)) return null
            if (!budget.changes.isEmpty && sheets.readBudget(token, session.spreadsheetId) != budgetSheet) return null
            // The waiting changes may already be of another account. Nothing of this sync is saved then.
            if (database.session().current() != session) return SyncStatus()
            sheets.write(token, session.spreadsheetId, changes, budget.changes)
        }
        database.sync().merge(
            session.spreadsheetId,
            uploaded = pending,
            SheetContent(
                movements.records,
                movements.invalidIds,
                rules.records,
                budget.typed,
                budget.invalid.keys,
                statements.records,
                categories.values.mapIndexed { position, category ->
                    CategoryRow(category, position, hasBudgetRow = budgetSheet.rowOf(category.name) != null)
                },
                methods.mapIndexed { position, method -> PaymentMethodRow(method, position) },
            ),
        )
        invalid += movements.invalid + rules.invalid + statements.invalid + budget.invalid.values
        return SyncStatus(invalidRows = invalid.size, detail = invalid.joinToString("\n").ifEmpty { null })
    }

    /** Without the ones far away, which are usually a mistyped date (B1). */
    private suspend fun monthsInUse(read: List<Movement>, pending: List<PendingChange>): List<YearMonth> {
        val waiting = pending.filter { it.target == ChangeTarget.MOVEMENT && it.kind == ChangeKind.SAVE }.mapNotNull { local(it.key) }
        val current = YearMonth.from(now())
        return (read + waiting).map { it.month }.distinct()
            .filter { hasBudgetColumns(it, current) }
    }

    private class Plan<T>(
        val changes: List<RowChange>,
        val records: List<T>,
        val invalid: List<String>,
        val invalidIds: Set<String> = emptySet(),
    )

    private suspend fun planMovements(
        tab: SheetTab,
        pending: List<PendingChange>,
        parse: (SheetRow, id: String) -> Movement,
    ): Plan<Movement> {
        val waiting = pending.associateBy { it.key }
        val changes = mutableListOf<RowChange>()
        val movements = mutableListOf<Movement>()
        val invalid = mutableListOf<String>()
        val invalidIds = mutableSetOf<String>()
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
                invalidIds += id
                mapOf("ID" to id).filterValues { it != row.text("ID") }
            }
            if (missing.isNotEmpty()) changes += RowChange.Update(row.index, missing)
        }
        pending.filter { it.kind == ChangeKind.SAVE && it.key !in seen }
            .mapNotNull { local(it.key) }
            .mapTo(changes) { RowChange.Append(it.toCells()) }
        return Plan(changes, movements, invalid, invalidIds)
    }

    /** Rules and statements, which the phone never deletes. [waiting] has the cells of the ones to upload. */
    private fun <T> planByKey(
        tab: SheetTab,
        waiting: Map<String, Cells?>,
        keyOf: (SheetRow) -> String,
        parse: (SheetRow) -> T,
    ): Plan<T> {
        val changes = mutableListOf<RowChange>()
        val records = mutableListOf<T>()
        val invalid = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (row in tab.rows) {
            val key = keyOf(row)
            // Of two rows with the same key, the first one counts (R9).
            if (key.isNotEmpty() && !seen.add(key)) continue
            if (key in waiting) {
                waiting[key]?.let { changes += RowChange.Update(row.index, it) }
                continue
            }
            try {
                records += parse(row)
            } catch (e: InvalidCellException) {
                invalid += describe(tab, row, e)
            }
        }
        (waiting - seen).values.filterNotNull().mapTo(changes) { RowChange.Append(it) }
        return Plan(changes, records, invalid)
    }

    private suspend fun localStatement(id: String) = database.movements().statementById(id)?.statement

    private suspend fun localRule(key: String) = database.movements().ruleByKey(key)?.rule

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

    private fun describe(tab: SheetTab, row: SheetRow, problem: InvalidCellException): String {
        val value = row.text(problem.column)?.replace(LINE_BREAKS, " ")?.take(MAX_VALUE)
        val reason = if (value == null) "falta ${problem.column}" else "${problem.column} “$value”"
        return "${tab.name}, fila ${row.index + 1}: $reason"
    }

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
