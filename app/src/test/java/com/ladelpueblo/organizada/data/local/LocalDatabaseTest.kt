package com.ladelpueblo.organizada.data.local

import android.content.Context
import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.statement.ImportContext
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LocalDatabaseTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var database = openLocalDatabase(context)
    private val movements get() = database.movements()

    @After
    fun tearDown() = database.close()

    @Test
    fun Y1_savedMovement_isStillThereAfterReopening() = runTest {
        val statementLine = movement("a").copy(
            category = null,
            cents = -123_456,
            currency = Currency.USD,
            installment = "3 de 3",
            statementId = "visa",
            importKey = "clave",
        )
        movements.save(MovementRow(statementLine))
        database.close()
        database = openLocalDatabase(context)
        assertEquals(listOf(statementLine), all())
        assertEquals(listOf("a" to ChangeKind.SAVE), pending())
    }

    @Test
    fun Y2_changesWaitInTheOrderTheyWereMade() = runTest {
        listOf("c", "a", "b").forEach { movements.save(MovementRow(movement(it))) }
        movements.delete("a")
        assertEquals(listOf("c" to ChangeKind.SAVE, "b" to ChangeKind.SAVE, "a" to ChangeKind.DELETE), pending())
    }

    @Test
    fun Y9_severalChangesToOneMovement_waitAsOne() = runTest {
        movements.save(MovementRow(movement("a")))
        movements.save(MovementRow(movement("a").copy(cents = 5_200_000)))
        assertEquals(listOf("a" to ChangeKind.SAVE), pending())
        assertEquals(5_200_000L, all().single().cents)
    }

    @Test
    fun M18_all_goFromTheLatestDateToTheEarliest() = runTest {
        val noon = LocalDateTime.of(2027, 1, 5, 12, 0)
        movements.save(MovementRow(movement("noon").copy(created = noon)))
        movements.save(MovementRow(movement("later").copy(created = noon.plusSeconds(1))))
        movements.save(MovementRow(movement("old").copy(date = LocalDate.of(2026, 11, 4), created = noon.plusHours(1))))
        movements.save(MovementRow(movement("line").copy(date = LocalDate.of(2027, 1, 6), origin = Origin.STATEMENT)))
        assertEquals(listOf("line", "later", "noon", "old"), all().map { it.id })
    }

    @Test
    fun session_isReplacedByTheNewOne() = runTest {
        assertNull(database.session().current())
        database.session().save(Session("una@example.com", "una"))
        database.session().save(Session("otra@example.com", "otra"))
        assertEquals(Session("otra@example.com", "otra"), database.session().current())
    }

    @Test
    fun Y8_signingOut_leavesNothing() = runTest {
        database.session().save(Session("persona@example.com", "planilla"))
        movements.save(MovementRow(movement("a")), listOf(RuleRow(Rule("comida mascotas", "Mascotas", null))))
        database.budgets().save(Budget(YearMonth.of(2027, 1), "Auto", 100))
        movements.save(emptyImport(), emptyList())
        assertEquals(1, movements.statements().first().size)
        database.session().deleteEverything()
        assertNull(database.session().current())
        assertEquals(emptyList<Any>(), all())
        assertEquals(emptyList<Any>(), movements.rules().first())
        assertEquals(emptyList<Any>(), movements.statements().first())
        assertEquals(emptyList<Any>(), database.budgets().typed().first())
        assertEquals(emptyList<Any>(), pending())
    }

    private fun emptyImport(): StatementImport {
        val day = LocalDate.of(2027, 1, 5)
        val statement = Statement(StatementFormat.BBVA, "Visa", day, day, null, null, emptyMap(), emptyMap(), emptyList())
        return StatementImport(statement, "Visa", "", ImportContext(), emptyMap(), day.atStartOfDay()) { "id" }
    }

    private suspend fun all() = movements.all().first().map { it.movement }

    private suspend fun pending() = movements.pendingChanges().map { it.key to it.kind }
}
