package com.ladelpueblo.organizada.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.ladelpueblo.organizada.movement
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** An empty database as that version of the app created it. */
    private fun create(version: Int): SQLiteDatabase {
        val schema = JSONObject(File("schemas/${LocalDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath("organizada.db").also { it.parentFile?.mkdirs() }
        return SQLiteDatabase.openOrCreateDatabase(file, null).apply {
            schema.getJSONArray("entities").let { entities ->
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                    val indices = entity.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) {
                        execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            schema.getJSONArray("setupQueries").let { queries -> for (i in 0 until queries.length()) execSQL(queries.getString(i)) }
            this.version = version
        }
    }

    @Test
    fun Y1_changesNotUploaded_surviveTheUpdateFromVersion5() = runBlocking {
        create(5).use {
            it.execSQL(
                "INSERT INTO movements VALUES ('a', '2027-01-05', '2027-01', 'EXPENSE', 'Mascotas', 'VARIABLE', 'Comida mascotas', '', " +
                    "520000, 'ARS', 'Efectivo', 'MANUAL', 'OK', '2027-01-05T12:30:15.000', '2027-01-05T12:30:15.000', NULL, NULL, NULL)",
            )
            it.execSQL("INSERT INTO pending_changes (target, `key`, kind) VALUES ('MOVEMENT', 'a', 'SAVE')")
        }
        val database = openLocalDatabase(context)
        try {
            assertEquals(listOf(movement("a")), database.movements().all().first().map { it.movement })
            assertEquals(listOf("a"), database.movements().pendingChanges().map { it.key })
            assertEquals(emptyList<Any>(), database.movements().statements().first())
        } finally {
            database.close()
        }
    }
}
