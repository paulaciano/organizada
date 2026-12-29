package com.ladelpueblo.organizada.ui.statement

import android.net.Uri
import com.ladelpueblo.organizada.data.local.CategoryRow
import com.ladelpueblo.organizada.data.local.ChangeKind
import com.ladelpueblo.organizada.data.local.ChangeTarget
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.PaymentMethodRow
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SheetContent
import com.ladelpueblo.organizada.data.local.openLocalDatabase
import com.ladelpueblo.organizada.data.pdf.PickedFile
import com.ladelpueblo.organizada.data.pdf.StatementFile
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.domain.statement.BBVA_SAMPLE
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.domain.statement.linesOf
import com.ladelpueblo.organizada.domain.statement.readStatement
import com.ladelpueblo.organizada.movement
import com.ladelpueblo.organizada.stop
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StatementViewModelTest {
    private val database = openLocalDatabase(RuntimeEnvironment.getApplication())
    private val now = LocalDateTime.of(2027, 1, 15, 10, 0)
    private val statement = readStatement(linesOf(BBVA_SAMPLE), now.toLocalDate())!!
    private val opened = mutableListOf<StatementViewModel>()
    private val failures = mutableListOf<Exception>()
    private var syncs = 0

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        opened.stop()
        Dispatchers.resetMain()
        database.close()
    }

    private fun viewModel(read: suspend (Uri) -> PickedFile = { PickedFile("resumen.pdf", StatementFile.Read(statement)) }) =
        StatementViewModel(database, { syncs++ }, read, { now }, { failures += it }).also { opened += it }

    private fun test(vararg rules: Rule, block: suspend () -> Unit) = runBlocking {
        database.session().save(Session("persona@example.com", "planilla"))
        val content = SheetContent(
            movements = emptyList(), invalidIds = emptySet(), rules = rules.toList(), budgets = emptyList(),
            invalidBudgets = emptySet(), statements = emptyList(),
            categories = defaultCategories.mapIndexed { index, it -> CategoryRow(it, index) },
            paymentMethods = defaultPaymentMethods.mapIndexed { index, it -> PaymentMethodRow(it, index) },
        )
        database.sync().merge("planilla", emptyList(), content)
        block()
    }

    private suspend fun <T : Any> StatementViewModel.stateWhen(pick: (ImportState) -> T?): T =
        withTimeout(5_000) { pick(state.first { pick(it) != null })!! }

    private suspend fun StatementViewModel.import(condition: (StatementImport) -> Boolean = { true }): StatementImport =
        stateWhen { state -> (state as? ImportState.Preview)?.import?.takeIf(condition) }

    private suspend fun StatementViewModel.awaitClosed() { stateWhen { state -> state.takeIf { it == ImportState.Closed } } }

    private suspend fun movements() = database.movements().all().first().map { it.movement }

    @Test
    fun S17_everythingIsSavedTogether() = test(Rule("barrio", "Salidas", null)) {
        val viewModel = viewModel()
        viewModel.open(Uri.EMPTY)
        val import = viewModel.import()
        assertEquals("Visa", import.card)
        assertEquals("nothing is saved before", 0, movements().size)
        viewModel.save(import)
        viewModel.awaitClosed()
        assertEquals(import.movements.toSet(), movements().toSet())
        assertEquals(import.record, database.movements().statements().first().single().statement)
        val waiting = database.movements().pendingChanges().groupBy({ it.target }, { it.key })
        assertEquals(import.movements.map { it.id }.toSet(), waiting.getValue(ChangeTarget.MOVEMENT).toSet())
        assertEquals(listOf("Visa 2026-12-30"), waiting.getValue(ChangeTarget.STATEMENT))
        assertEquals(1, syncs)
        val rule = database.movements().rules().first().single().rule
        assertEquals(2 to now.toLocalDate(), rule.timesUsed to rule.lastUsed)
    }

    @Test
    fun S1_importingItAgain_doesNotDuplicateAnything() = test {
        val viewModel = viewModel()
        viewModel.open(Uri.EMPTY)
        viewModel.save(viewModel.import())
        viewModel.awaitClosed()
        val before = movements()
        viewModel.open(Uri.EMPTY)
        viewModel.save(viewModel.import { it.isReplacement })
        viewModel.awaitClosed()
        assertEquals(before, movements())
        assertEquals(1, database.movements().statements().first().size)
    }

    @Test
    fun S14_anotherCard_canBeChosen() = test {
        val viewModel = viewModel()
        viewModel.open(Uri.EMPTY)
        viewModel.import()
        viewModel.chooseCard("Mastercard")
        assertEquals("Mastercard 2026-12-30", viewModel.import { it.card == "Mastercard" }.id)
    }

    @Test
    fun S14_unknownCard_isLeftToTheUser() = test {
        val other = statement.copy(card = "Otra")
        val viewModel = viewModel { PickedFile("", StatementFile.Read(other)) }
        viewModel.open(Uri.EMPTY)
        val preview = viewModel.stateWhen { it as? ImportState.Preview }
        assertNull(preview.import)
        assertEquals(listOf("Visa", "Mastercard", "Tarjeta de Mercado Pago"), preview.cards)
        viewModel.chooseCard("Visa")
        viewModel.import()
    }

    @Test
    fun S18_sameExpense_isReplacedByTheLine() = test {
        val byHand = movement("a-mano").copy(date = LocalDate.of(2026, 12, 5), cents = 2_000_000)
        database.movements().save(MovementRow(byHand))
        val viewModel = viewModel()
        viewModel.open(Uri.EMPTY)
        val unanswered = viewModel.import()
        viewModel.save(unanswered)
        viewModel.answer("a-mano", isSame = true)
        viewModel.save(viewModel.import { it.canSave })
        viewModel.awaitClosed()
        assertTrue(movements().none { it.id == "a-mano" })
        assertEquals("Comida mascotas", movements().single { it.cents == 2_000_000L }.detail)
        val deletion = database.movements().pendingChanges().single { it.key == "a-mano" }
        assertEquals(ChangeKind.DELETE, deletion.kind)
    }

    @Test
    fun S18_expenseThatASyncJustChanged_isNotLost() = test {
        val byHand = movement("a-mano").copy(date = LocalDate.of(2026, 12, 5), cents = 2_000_000)
        database.movements().save(MovementRow(byHand))
        val viewModel = viewModel()
        viewModel.open(Uri.EMPTY)
        viewModel.import()
        viewModel.answer("a-mano", isSame = true)
        val shown = viewModel.import { it.canSave }
        val corrected = byHand.copy(cents = 9_900_000)
        database.movements().save(MovementRow(corrected))
        viewModel.save(shown)
        withTimeout(5_000) { while (!viewModel.saveFailed) delay(5) }
        assertEquals(listOf(corrected), movements())
        assertEquals(1, failures.size)
        assertTrue(viewModel.import { it.questions.isEmpty() }.canSave)
    }

    @Test
    fun fileThatCannotBeUsed_isExplained() = test {
        val problems = mapOf(
            StatementFile.Protected to ImportProblem.PROTECTED,
            StatementFile.NotSupported to ImportProblem.NOT_SUPPORTED,
            StatementFile.Unreadable to ImportProblem.UNREADABLE,
            StatementFile.NotAPdf to ImportProblem.NOT_A_PDF,
        )
        problems.forEach { (file, problem) ->
            val viewModel = viewModel { PickedFile("", file) }
            viewModel.open(Uri.EMPTY)
            assertEquals(problem, viewModel.stateWhen { it as? ImportState.Failed }.problem)
        }
        val viewModel = viewModel { throw IOException() }
        viewModel.open(Uri.EMPTY)
        assertEquals(ImportProblem.CANNOT_OPEN, viewModel.stateWhen { it as? ImportState.Failed }.problem)
    }

    @Test
    fun closingWhileItReads_cancelsIt() = test {
        val viewModel = viewModel { awaitCancellation() }
        viewModel.open(Uri.EMPTY)
        viewModel.stateWhen { state -> state.takeIf { it == ImportState.Reading } }
        viewModel.close()
        viewModel.awaitClosed()
        assertEquals(0, failures.size)
    }
}
