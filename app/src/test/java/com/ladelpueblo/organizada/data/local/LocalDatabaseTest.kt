package com.ladelpueblo.organizada.data.local

import android.content.Context
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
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
        assertEquals(listOf(statementLine), recent())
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
        assertEquals(5_200_000L, recent().single().cents)
    }

    @Test
    fun Y2_changeMadeDuringAnUpload_keepsWaiting() = runTest {
        movements.save(MovementRow(movement("a")))
        val uploading = movements.pendingChanges().single()
        movements.save(MovementRow(movement("a").copy(cents = 5_200_000)))
        movements.markUploaded(uploading.sequence)
        assertEquals(listOf("a" to ChangeKind.SAVE), pending())

        movements.markUploaded(movements.pendingChanges().single().sequence)
        assertEquals(emptyList<Any>(), pending())
    }

    @Test
    fun recent_isNewestFirstAndLimited() = runTest {
        val noon = LocalDateTime.of(2027, 1, 5, 12, 0)
        movements.save(MovementRow(movement("noon").copy(created = noon)))
        movements.save(MovementRow(movement("later").copy(created = noon.plusSeconds(1))))
        movements.save(MovementRow(movement("before").copy(created = noon.minusSeconds(1))))
        assertEquals(listOf("later", "noon"), movements.recent(2).first().map { it.movement.id })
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
        movements.save(MovementRow(movement("a")))
        database.session().deleteEverything()
        assertNull(database.session().current())
        assertEquals(emptyList<Any>(), recent())
        assertEquals(emptyList<Any>(), pending())
    }

    private suspend fun recent() = movements.recent(10).first().map { it.movement }

    private suspend fun pending() = movements.pendingChanges().map { it.movementId to it.kind }
}

private fun movement(id: String) = Movement(
    id = id,
    date = LocalDate.of(2027, 1, 5),
    month = YearMonth.of(2027, 1),
    type = MovementType.EXPENSE,
    category = "Mascotas",
    movementClass = MovementClass.VARIABLE,
    detail = "Comida mascotas",
    merchant = "",
    cents = 520_000,
    currency = Currency.ARS,
    paymentMethod = "Efectivo",
    origin = Origin.MANUAL,
    status = MovementStatus.OK,
    created = LocalDateTime.of(2027, 1, 5, 12, 30, 15),
    modified = LocalDateTime.of(2027, 1, 5, 12, 30, 15),
)
