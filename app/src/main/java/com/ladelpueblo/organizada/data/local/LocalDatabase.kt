package com.ladelpueblo.organizada.data.local

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.domain.statement.ImportedStatement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        MovementRow::class,
        RuleRow::class,
        StatementRow::class,
        TypedBudgetRow::class,
        PendingChange::class,
        Session::class,
        CategoryRow::class,
        PaymentMethodRow::class,
        SyncStatus::class,
    ],
    version = 6,
    autoMigrations = [AutoMigration(from = 5, to = 6)],
)
@ColumnTypeConverters(DateConverters::class)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun movements(): MovementDao
    abstract fun budgets(): BudgetDao
    abstract fun session(): SessionDao
    abstract fun sync(): SyncDao
}

fun openLocalDatabase(context: Context): LocalDatabase =
    Room.databaseBuilder(context, LocalDatabase::class.java, "organizada.db")
        .setDriver(AndroidSQLiteDriver())
        // Versions before 0.3.0. From there on every change needs a migration: this loses what was not uploaded.
        .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4)
        .build()

/** Every write also leaves its [PendingChange], in the same transaction (Y1). */
@Dao
abstract class MovementDao {
    /** From the latest date to the earliest, and the last ones entered first (M18). */
    @Query("SELECT * FROM movements ORDER BY date DESC, created DESC")
    abstract fun all(): Flow<List<MovementRow>>

    /** The newest first. */
    @Query("SELECT * FROM movements WHERE date >= :from ORDER BY created DESC")
    abstract fun since(from: LocalDate): Flow<List<MovementRow>>

    /** The ones to review with no category (V3). */
    @Query("SELECT * FROM movements WHERE status = 'TO_REVIEW' AND category IS NULL")
    abstract fun uncategorized(): Flow<List<MovementRow>>

    /** In the order they have to be uploaded (Y2). */
    @Query("SELECT * FROM pending_changes ORDER BY sequence")
    abstract suspend fun pendingChanges(): List<PendingChange>

    /** Rules and statements are not counted: they change together with movements. */
    @Query("SELECT COUNT(*) FROM pending_changes WHERE target NOT IN ('RULE', 'STATEMENT')")
    abstract fun pendingCount(): Flow<Int>

    @Query("SELECT * FROM movements WHERE id = :id")
    abstract suspend fun byId(id: String): MovementRow?

    @Query("SELECT * FROM rules")
    abstract fun rules(): Flow<List<RuleRow>>

    @Query("SELECT * FROM rules WHERE `key` = :key")
    abstract suspend fun ruleByKey(key: String): RuleRow?

    @Transaction
    open suspend fun save(row: MovementRow) {
        upsert(row)
        enqueue(PendingChange(ChangeTarget.MOVEMENT, row.movement.id, ChangeKind.SAVE))
    }

    @Transaction
    open suspend fun save(rows: List<MovementRow>) = rows.forEach { save(it) }

    /**
     * With the rules that the movement used, created or changed, and the [others] that change with it.
     * Those stay as they are if a sync has just brought another version from the spreadsheet.
     */
    @Transaction
    open suspend fun save(row: MovementRow, rules: List<RuleRow>, others: Map<Movement, Movement> = emptyMap()) {
        save(row)
        others.forEach { (before, after) -> if (byId(before.id)?.movement == before) save(MovementRow(after)) }
        rules.forEach { save(it) }
    }

    @Query("SELECT * FROM statements")
    abstract fun statements(): Flow<List<StatementRow>>

    @Query("SELECT * FROM statements WHERE id = :id")
    abstract suspend fun statementById(id: String): StatementRow?

    @Query("SELECT * FROM movements WHERE statementId = :id")
    protected abstract suspend fun ofStatement(id: String): List<MovementRow>

    /** @throws IllegalStateException if a sync has just changed the movements that [import] was based on. */
    @Transaction
    open suspend fun save(import: StatementImport, rules: List<RuleRow>) {
        check(ofStatement(import.id).map { it.movement }.toSet() == import.previous.toSet())
        check(import.replaced.all { byId(it.id)?.movement == it })
        import.deletedIds.forEach { delete(it) }
        import.changed.forEach { save(MovementRow(it)) }
        rules.forEach { save(it) }
        upsert(StatementRow(import.record))
        enqueue(PendingChange(ChangeTarget.STATEMENT, import.id, ChangeKind.SAVE))
    }

    @Transaction
    protected open suspend fun save(rule: RuleRow) {
        upsert(rule)
        enqueue(PendingChange(ChangeTarget.RULE, rule.key, ChangeKind.SAVE))
    }

    @Transaction
    open suspend fun delete(id: String) {
        remove(id)
        enqueue(PendingChange(ChangeTarget.MOVEMENT, id, ChangeKind.DELETE))
    }

    @Upsert
    protected abstract suspend fun upsert(row: MovementRow)

    @Upsert
    protected abstract suspend fun upsert(rule: RuleRow)

    @Upsert
    protected abstract suspend fun upsert(statement: StatementRow)

    @Query("DELETE FROM movements WHERE id = :id")
    protected abstract suspend fun remove(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun enqueue(change: PendingChange)
}

@Dao
abstract class BudgetDao {
    @Query("SELECT * FROM budgets")
    abstract fun typed(): Flow<List<TypedBudgetRow>>

    @Query("SELECT * FROM budgets WHERE `key` = :key")
    abstract suspend fun byKey(key: String): TypedBudgetRow?

    @Transaction
    open suspend fun save(budget: Budget) {
        upsert(TypedBudgetRow(budget))
        enqueue(PendingChange(ChangeTarget.BUDGET, budget.key, ChangeKind.SAVE))
    }

    /** Back to the default one (B3). */
    @Transaction
    open suspend fun reset(month: YearMonth, category: String) {
        val key = budgetKey(month, category)
        remove(key)
        enqueue(PendingChange(ChangeTarget.BUDGET, key, ChangeKind.DELETE))
    }

    @Upsert
    protected abstract suspend fun upsert(row: TypedBudgetRow)

    @Query("DELETE FROM budgets WHERE `key` = :key")
    protected abstract suspend fun remove(key: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun enqueue(change: PendingChange)
}

@Dao
abstract class SessionDao {
    @Query("SELECT * FROM session")
    abstract suspend fun current(): Session?

    @Upsert
    abstract suspend fun save(session: Session)

    /** Signing out leaves nothing on the phone (Y8). */
    @Transaction
    open suspend fun deleteEverything() {
        deleteMovements()
        deleteRules()
        deleteStatements()
        deleteBudgets()
        deletePendingChanges()
        deleteCategories()
        deletePaymentMethods()
        deleteSyncStatus()
        deleteSession()
    }

    @Query("DELETE FROM movements")
    protected abstract suspend fun deleteMovements()

    @Query("DELETE FROM rules")
    protected abstract suspend fun deleteRules()

    @Query("DELETE FROM statements")
    protected abstract suspend fun deleteStatements()

    @Query("DELETE FROM budgets")
    protected abstract suspend fun deleteBudgets()

    @Query("DELETE FROM pending_changes")
    protected abstract suspend fun deletePendingChanges()

    @Query("DELETE FROM categories")
    protected abstract suspend fun deleteCategories()

    @Query("DELETE FROM payment_methods")
    protected abstract suspend fun deletePaymentMethods()

    @Query("DELETE FROM sync_status")
    protected abstract suspend fun deleteSyncStatus()

    @Query("DELETE FROM session")
    protected abstract suspend fun deleteSession()
}

/** What a sync read from the spreadsheet, without the rows that had a change waiting. */
class SheetContent(
    val movements: List<Movement>,
    /** Rows with a value the app cannot use: the phone keeps the last version it understood (Y6). */
    val invalidIds: Set<String>,
    val rules: List<Rule>,
    val budgets: List<Budget>,
    /** Like [invalidIds], by key. */
    val invalidBudgets: Set<String>,
    val statements: List<ImportedStatement>,
    val categories: List<CategoryRow>,
    val paymentMethods: List<PaymentMethodRow>,
)

/**
 * What a sync leaves on the phone. Nothing is saved if meanwhile the user signed out or started another spreadsheet.
 */
@Dao
abstract class SyncDao {
    @Query("SELECT * FROM sync_status")
    abstract fun status(): Flow<SyncStatus?>

    @Query("SELECT * FROM categories ORDER BY position")
    abstract fun categories(): Flow<List<CategoryRow>>

    @Query("SELECT * FROM payment_methods ORDER BY position")
    abstract fun paymentMethods(): Flow<List<PaymentMethodRow>>

    @Transaction
    open suspend fun saveStatus(spreadsheetId: String, status: SyncStatus) {
        if (isCurrent(spreadsheetId)) upsert(status)
    }

    @Transaction
    open suspend fun merge(spreadsheetId: String, uploaded: List<PendingChange>, content: SheetContent) {
        if (!isCurrent(spreadsheetId)) return
        uploaded.forEach { removePending(it.sequence) }
        // The reading is older than what was just uploaded and than what changed since (Y4).
        val newerMovements = uploaded.keys(ChangeTarget.MOVEMENT) + pendingKeys(ChangeTarget.MOVEMENT)
        val movements = content.movements.filter { it.id !in newerMovements }
        (movementIds() - movements.map { it.id }.toSet() - content.invalidIds - newerMovements).forEach { removeMovement(it) }
        upsert(movements.map(::MovementRow))
        val newerRules = uploaded.keys(ChangeTarget.RULE) + pendingKeys(ChangeTarget.RULE)
        val rules = content.rules.map { RuleRow(it) }.filter { it.key !in newerRules }
        (ruleKeys() - rules.map { it.key }.toSet() - newerRules).forEach { removeRule(it) }
        upsertRules(rules)
        val newerBudgets = uploaded.keys(ChangeTarget.BUDGET) + pendingKeys(ChangeTarget.BUDGET)
        val budgets = content.budgets.map { TypedBudgetRow(it) }.filter { it.key !in newerBudgets }
        (budgetKeys() - budgets.map { it.key }.toSet() - content.invalidBudgets - newerBudgets).forEach { removeBudget(it) }
        upsertBudgets(budgets)
        val newerStatements = uploaded.keys(ChangeTarget.STATEMENT) + pendingKeys(ChangeTarget.STATEMENT)
        val statements = content.statements.filter { it.id !in newerStatements }
        (statementIds() - statements.map { it.id }.toSet() - newerStatements).forEach { removeStatement(it) }
        upsertStatements(statements.map(::StatementRow))
        clearCategories()
        insertCategories(content.categories)
        clearPaymentMethods()
        insertPaymentMethods(content.paymentMethods)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM session WHERE spreadsheetId = :spreadsheetId)")
    protected abstract suspend fun isCurrent(spreadsheetId: String): Boolean

    @Query("SELECT id FROM movements")
    protected abstract suspend fun movementIds(): List<String>

    @Query("SELECT `key` FROM rules")
    protected abstract suspend fun ruleKeys(): List<String>

    @Query("SELECT id FROM statements")
    protected abstract suspend fun statementIds(): List<String>

    @Query("SELECT `key` FROM budgets")
    protected abstract suspend fun budgetKeys(): List<String>

    @Query("SELECT `key` FROM pending_changes WHERE target = :target")
    protected abstract suspend fun pendingKeys(target: ChangeTarget): List<String>

    @Query("DELETE FROM pending_changes WHERE sequence = :sequence")
    protected abstract suspend fun removePending(sequence: Long)

    @Query("DELETE FROM movements WHERE id = :id")
    protected abstract suspend fun removeMovement(id: String)

    @Query("DELETE FROM rules WHERE `key` = :key")
    protected abstract suspend fun removeRule(key: String)

    @Query("DELETE FROM budgets WHERE `key` = :key")
    protected abstract suspend fun removeBudget(key: String)

    @Query("DELETE FROM statements WHERE id = :id")
    protected abstract suspend fun removeStatement(id: String)

    @Upsert
    protected abstract suspend fun upsertStatements(rows: List<StatementRow>)

    @Upsert
    protected abstract suspend fun upsertBudgets(rows: List<TypedBudgetRow>)

    @Upsert
    protected abstract suspend fun upsert(rows: List<MovementRow>)

    @Upsert
    protected abstract suspend fun upsertRules(rows: List<RuleRow>)

    @Upsert
    protected abstract suspend fun upsert(status: SyncStatus)

    @Query("DELETE FROM categories")
    protected abstract suspend fun clearCategories()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertCategories(rows: List<CategoryRow>)

    @Query("DELETE FROM payment_methods")
    protected abstract suspend fun clearPaymentMethods()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertPaymentMethods(rows: List<PaymentMethodRow>)
}

private fun List<PendingChange>.keys(target: ChangeTarget) = filter { it.target == target }.map { it.key }.toSet()
