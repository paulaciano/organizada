package com.ladelpueblo.organizada.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.ladelpueblo.organizada.data.local.CategoryRow
import com.ladelpueblo.organizada.data.local.ChangeKind
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.PaymentMethodRow
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SheetContent
import com.ladelpueblo.organizada.data.local.openLocalDatabase
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.movement
import com.ladelpueblo.organizada.stop
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EntryViewModelTest {
    private val database = openLocalDatabase(RuntimeEnvironment.getApplication())
    private val now = LocalDateTime.of(2027, 1, 5, 10, 0)
    private val market = Rule("super centro", "Supermercado", MovementClass.VARIABLE, timesUsed = 3)
    private val opened = mutableListOf<ViewModel>()
    private var syncs = 0

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        opened.stop()
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun Y1_saving_leavesTheMovementWaitingAndAsksForASync() = test { viewModel ->
        viewModel.fill(EntryForm(amount = Amount("5200"), category = "Mascotas"), addAnother = false)
        assertFalse(viewModel.isOpen)
        assertEquals(listOf(520_000L), movements().map { it.cents })
        assertEquals(1, database.movements().pendingCount().first())
        assertEquals(1, syncs)
    }

    @Test
    fun tappingTwice_savesOnce() = test { viewModel ->
        val catalog = viewModel.catalog.filterNotNull().first()
        viewModel.change(EntryForm(amount = Amount("5200"), category = "Mascotas"))
        val shown = viewModel.entry(catalog)
        viewModel.save(shown, addAnother = true)
        viewModel.save(shown, addAnother = true)
        viewModel.awaitResult()
        assertEquals(1, movements().size)
    }

    @Test
    fun tappingAgainBeforeTheScreenChanges_savesOnce() = test { viewModel ->
        val catalog = viewModel.catalog.filterNotNull().first()
        viewModel.change(EntryForm(amount = Amount("5200"), category = "Mascotas"))
        val shown = viewModel.entry(catalog)
        for (addAnother in listOf(true, false)) {
            viewModel.save(shown, addAnother)
            viewModel.awaitResult()
            // The first save is over, with nothing left running that could stop the second one.
            withTimeout(5_000) { while (syncs == 0) delay(5) }
        }
        delay(200)
        assertEquals(1, movements().size)
    }

    @Test
    fun R6_usingARule_countsIt() = test { viewModel ->
        viewModel.fill(EntryForm(amount = Amount("1"), merchant = "Super Centro"))
        assertEquals(listOf(market.copy(timesUsed = 4, lastUsed = LocalDate.of(2027, 1, 5))), rules())
    }

    @Test
    fun R7_rememberingWhatItIs_createsItsRule() = test { viewModel ->
        viewModel.fill(EntryForm(amount = Amount("1"), detail = "Regalo", merchant = "Super Centro", category = "Regalos"))
        assertEquals(setOf(market, Rule("Regalo", "Regalos", MovementClass.VARIABLE)), rules().toSet())
    }

    @Test
    fun M12_choosingAnotherCategory_changesTheRuleOnlyIfTicked() = test { viewModel ->
        val form = EntryForm(amount = Amount("1"), merchant = "Super Centro", category = "Regalos")
        viewModel.fill(form)
        assertEquals(listOf(market), rules())
        viewModel.fill(form.copy(remember = true))
        assertEquals(listOf(market.copy(category = "Regalos")), rules())
    }

    @Test
    fun R7_anotherClass_countsTheRuleAndRemembersTheDetail() = test { viewModel ->
        val form = EntryForm(
            amount = Amount("1"),
            detail = "Yerba",
            merchant = "Super Centro",
            movementClass = MovementClass.FIXED,
        )
        viewModel.fill(form)
        assertEquals(
            setOf("super centro" to 4, "Yerba" to 0),
            rules().map { it.pattern to it.timesUsed }.toSet(),
        )
    }

    @Test
    fun Y1_correcting_replacesTheMovement() = test { viewModel ->
        database.movements().save(MovementRow(movement("a")))
        viewModel.open(movements().single())
        viewModel.fill(viewModel.form.copy(amount = Amount("52000")), addAnother = false)
        assertEquals(listOf(movement("a").copy(cents = 5_200_000, modified = now)), movements())
        assertEquals(1, database.movements().pendingCount().first())
        assertEquals(1, syncs)
    }

    @Test
    fun V3_completingALine_savesTheOthersAndTheRule() = test { viewModel ->
        val lines = listOf("a", "b").map {
            movement(it).copy(
                category = null, detail = "", merchant = "Librería Sur", origin = Origin.STATEMENT,
                status = MovementStatus.TO_REVIEW, paymentMethod = "Visa",
            )
        }
        lines.forEach { database.movements().save(MovementRow(it)) }
        viewModel.catalog.first { it?.uncategorized?.size == 2 }
        viewModel.open(lines[0])
        viewModel.fill(viewModel.form.withCategory("Regalos"), addAnother = false)
        val expected = lines.map { it.copy(category = "Regalos", status = MovementStatus.OK, modified = now) }
        assertEquals(expected.toSet(), movements().toSet())
        assertTrue(Rule("libreria sur", "Regalos", MovementClass.VARIABLE) in rules())
        assertEquals(2, database.movements().pendingCount().first())
    }

    @Test
    fun V3_movementThatASyncJustChanged_isLeftAsItCame() = runBlocking<Unit> {
        val shown = movement("b").copy(category = null)
        val corrected = shown.copy(category = "Salidas")
        database.movements().save(MovementRow(corrected))
        val completed = shown.copy(category = "Regalos")
        database.movements().save(MovementRow(movement("a")), emptyList(), mapOf(shown to completed))
        assertEquals(corrected, database.movements().byId("b")?.movement)
    }

    @Test
    fun M12_M13_splitting_savesThePartsAndTouchesNoRule() = test { viewModel ->
        val whole = movement("a").copy(merchant = "Super Centro", category = "Supermercado")
        database.movements().save(MovementRow(whole))
        viewModel.open(whole)
        val entry = viewModel.entry(viewModel.catalog.filterNotNull().first())
        val parts = listOf(SplitPart("Supermercado", Amount("5000")), SplitPart("Regalos", Amount("200")))
        viewModel.changeSplit(SplitForm(parts))
        viewModel.save(Split(checkNotNull(viewModel.split), entry))
        viewModel.awaitResult()
        assertFalse(viewModel.isOpen)
        assertEquals(setOf("Supermercado" to 500_000L, "Regalos" to 20_000L), movements().map { it.category to it.cents }.toSet())
        assertEquals(500_000L, movements().single { it.id == "a" }.cents)
        assertEquals(listOf(market), rules())
        assertEquals(2, database.movements().pendingCount().first())
        assertEquals(1, syncs)
    }

    @Test
    fun M11_deleting_leavesTheDeletionWaiting() = test { viewModel ->
        database.movements().save(MovementRow(movement("a")))
        viewModel.open(movement("a"))
        viewModel.delete()
        viewModel.awaitResult()
        assertFalse(viewModel.isOpen)
        assertEquals(emptyList<Any>(), movements())
        assertEquals(listOf("a" to ChangeKind.DELETE), database.movements().pendingChanges().map { it.key to it.kind })
        assertEquals(1, syncs)
    }

    @Test
    fun formLeftHalfway_isThereIfAndroidClosesTheApp() = test {
        val state = SavedStateHandle()
        val closed = viewModel(state)
        closed.open(movement("a"))
        closed.change(closed.form.copy(amount = Amount("52", negative = true)).withDetail("Otra cosa"))
        closed.changeSplit(SplitForm(listOf(SplitPart("Mascotas", Amount("50")), SplitPart())))

        val saved = state.savedStateProvider().saveState()
        val reopened = viewModel(SavedStateHandle.createHandle(saved, null))
        assertTrue(reopened.isOpen)
        assertEquals(closed.form, reopened.form)
        assertEquals(closed.split, reopened.split)
        assertEquals(movement("a"), reopened.entry(reopened.catalog.filterNotNull().first()).original)

        closed.close()
        assertFalse(viewModel(SavedStateHandle.createHandle(state.savedStateProvider().saveState(), null)).isOpen)
    }

    @Test
    fun draftOfAnotherVersion_isIgnored() = assertNull(Draft.from(byteArrayOf(1, 2, 3)))

    private suspend fun EntryViewModel.fill(form: EntryForm, addAnother: Boolean = true) {
        val catalog = catalog.filterNotNull().first()
        change(form)
        resultHandled()
        save(entry(catalog), addAnother)
        awaitResult()
    }

    private suspend fun EntryViewModel.awaitResult() = withTimeout(5_000) { while (isOpen && result == null) delay(5) }

    private suspend fun movements() = database.movements().all().first().map { it.movement }

    private suspend fun rules() = database.movements().rules().first().map { it.rule }

    private fun viewModel(savedState: SavedStateHandle) =
        EntryViewModel(database, { syncs++ }, savedState, { now }, { throw AssertionError(it) }).also { opened += it }

    private fun test(block: suspend (EntryViewModel) -> Unit) = runBlocking {
        database.session().save(Session("persona@example.com", "planilla"))
        val content = SheetContent(
            emptyList(),
            emptySet(),
            listOf(market),
            emptyList(),
            emptySet(),
            emptyList(),
            defaultCategories.mapIndexed { index, it -> CategoryRow(it, index) },
            defaultPaymentMethods.mapIndexed { index, it -> PaymentMethodRow(it, index) },
        )
        database.sync().merge("planilla", emptyList(), content)
        val viewModel = viewModel(SavedStateHandle())
        viewModel.open()
        block(viewModel)
    }
}
