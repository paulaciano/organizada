package com.ladelpueblo.organizada.data.local

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.ColumnTypeConverters
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ladelpueblo.organizada.domain.Movement
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        MovementRow::class,
        PendingChange::class,
        Session::class,
        CategoryRow::class,
        PaymentMethodRow::class,
        SyncStatus::class,
    ],
    version = 2,
    exportSchema = false,
)
@ColumnTypeConverters(DateConverters::class)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun movements(): MovementDao
    abstract fun session(): SessionDao
    abstract fun sync(): SyncDao
}

fun openLocalDatabase(context: Context): LocalDatabase =
    Room.databaseBuilder(context, LocalDatabase::class.java, "organizada.db")
        .setDriver(AndroidSQLiteDriver())
        // Only until the first release: afterwards it would lose the changes that were not uploaded.
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

/** Every write also leaves its [PendingChange], in the same transaction (Y1). */
@Dao
abstract class MovementDao {
    @Query("SELECT * FROM movements ORDER BY created DESC LIMIT :limit")
    abstract fun recent(limit: Int): Flow<List<MovementRow>>

    /** In the order they have to be uploaded (Y2). */
    @Query("SELECT * FROM pending_changes ORDER BY sequence")
    abstract suspend fun pendingChanges(): List<PendingChange>

    @Query("SELECT COUNT(*) FROM pending_changes")
    abstract fun pendingCount(): Flow<Int>

    @Query("SELECT * FROM movements WHERE id = :id")
    abstract suspend fun byId(id: String): MovementRow?

    @Transaction
    open suspend fun save(row: MovementRow) {
        upsert(row)
        enqueue(PendingChange(row.movement.id, ChangeKind.SAVE))
    }

    @Transaction
    open suspend fun delete(id: String) {
        remove(id)
        enqueue(PendingChange(id, ChangeKind.DELETE))
    }

    @Upsert
    protected abstract suspend fun upsert(row: MovementRow)

    @Query("DELETE FROM movements WHERE id = :id")
    protected abstract suspend fun remove(id: String)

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
        deletePendingChanges()
        deleteCategories()
        deletePaymentMethods()
        deleteSyncStatus()
        deleteSession()
    }

    @Query("DELETE FROM movements")
    protected abstract suspend fun deleteMovements()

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
        val newerHere = uploaded.map { it.movementId }.toSet() + pendingIds()
        val inSheet = content.movements.map { it.id }.toSet()
        (movementIds() - inSheet - newerHere).forEach { removeMovement(it) }
        upsert(content.movements.filter { it.id !in newerHere }.map(::MovementRow))
        clearCategories()
        insertCategories(content.categories)
        clearPaymentMethods()
        insertPaymentMethods(content.paymentMethods)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM session WHERE spreadsheetId = :spreadsheetId)")
    protected abstract suspend fun isCurrent(spreadsheetId: String): Boolean

    @Query("SELECT id FROM movements")
    protected abstract suspend fun movementIds(): List<String>

    @Query("SELECT movementId FROM pending_changes")
    protected abstract suspend fun pendingIds(): List<String>

    @Query("DELETE FROM pending_changes WHERE sequence = :sequence")
    protected abstract suspend fun removePending(sequence: Long)

    @Query("DELETE FROM movements WHERE id = :id")
    protected abstract suspend fun removeMovement(id: String)

    @Upsert
    protected abstract suspend fun upsert(rows: List<MovementRow>)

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
