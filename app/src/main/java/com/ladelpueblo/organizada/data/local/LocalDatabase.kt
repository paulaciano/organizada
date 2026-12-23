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
import kotlinx.coroutines.flow.Flow

@Database(entities = [MovementRow::class, PendingChange::class, Session::class], version = 1, exportSchema = false)
@ColumnTypeConverters(DateConverters::class)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun movements(): MovementDao
    abstract fun session(): SessionDao
}

fun openLocalDatabase(context: Context): LocalDatabase =
    Room.databaseBuilder(context, LocalDatabase::class.java, "organizada.db")
        .setDriver(AndroidSQLiteDriver())
        .build()

/** Every write also leaves its [PendingChange], in the same transaction (Y1). */
@Dao
abstract class MovementDao {
    @Query("SELECT * FROM movements ORDER BY created DESC LIMIT :limit")
    abstract fun recent(limit: Int): Flow<List<MovementRow>>

    /** In the order they have to be uploaded (Y2). */
    @Query("SELECT * FROM pending_changes ORDER BY sequence")
    abstract suspend fun pendingChanges(): List<PendingChange>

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

    @Query("DELETE FROM pending_changes WHERE sequence = :sequence")
    abstract suspend fun markUploaded(sequence: Long)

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
        deleteSession()
    }

    @Query("DELETE FROM movements")
    protected abstract suspend fun deleteMovements()

    @Query("DELETE FROM pending_changes")
    protected abstract suspend fun deletePendingChanges()

    @Query("DELETE FROM session")
    protected abstract suspend fun deleteSession()
}
