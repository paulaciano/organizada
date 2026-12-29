package com.ladelpueblo.organizada.ui.home

import androidx.lifecycle.ViewModel
import com.ladelpueblo.organizada.data.local.CategoryRow
import com.ladelpueblo.organizada.data.local.ChangeKind
import com.ladelpueblo.organizada.data.local.ChangeTarget
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SheetContent
import com.ladelpueblo.organizada.data.local.openLocalDatabase
import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementFilter
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.movement
import com.ladelpueblo.organizada.stop
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    private val database = openLocalDatabase(RuntimeEnvironment.getApplication())
    private val today = LocalDate.of(2027, 1, 31)
    private val opened = mutableListOf<ViewModel>()
    private var syncs = 0
    private val january = YearMonth.from(today)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        opened.stop()
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun M18_list_startsOnTheCurrentMonthWithEveryOrigin() = runBlocking<Unit> {
        val purchase = LocalDate.of(2026, 11, 4)
        save(movement("a"), movement("line").copy(date = purchase, origin = Origin.STATEMENT), december("b"))
        val list = viewModel().listWith("a", "line")
        assertEquals(listOf(LocalDate.of(2027, 1, 5), purchase), list.days.map { it.first })
        assertFalse(list.isFiltered)
    }

    @Test
    fun V1_movementsToReview_areListedWhateverTheirMonth() = runBlocking<Unit> {
        save(movement("a"), movement("b").copy(status = MovementStatus.TO_REVIEW), december("c").copy(status = MovementStatus.TO_REVIEW))
        val viewModel = viewModel()
        val days = withTimeout(5_000) { viewModel.toReview.first { it?.size == 2 } }!!
        assertEquals(listOf("b", "c"), days.flatMap { it.second }.map { it.id })
    }

    @Test
    fun M18_anotherMonth_showsItsMovements() = runBlocking<Unit> {
        save(movement("a"), december("b"))
        val viewModel = viewModel()
        viewModel.select { it.copy(month = it.month.minusMonths(1)) }
        viewModel.listWith("b")
        viewModel.select { it.copy(month = it.month.minusMonths(1)) }
        assertTrue(viewModel.listWith().hasMovements)
    }

    @Test
    fun M18_whenTheMonthChanges_theListFollowsOnlyIfItWasOnTheCurrentOne() {
        val viewModel = viewModel()
        viewModel.dayChanged(today.plusDays(1))
        assertEquals(january.plusMonths(1), viewModel.selection.value.month)
        viewModel.select { it.copy(month = january) }
        viewModel.dayChanged(today.plusMonths(2))
        assertEquals(january, viewModel.selection.value.month)
    }

    @Test
    fun M19_searchAndFilters_offerWhatIsUsedAndAddUpWhatIsListed() = runBlocking<Unit> {
        save(movement("a"), december("b").copy(paymentMethod = "Mercado Pago"), december("c").copy(category = null))
        val viewModel = viewModel()
        viewModel.select { it.copy(filter = MovementFilter(text = "comida"), isSearching = true) }
        val found = viewModel.listWith("a", "b", "c")
        assertTrue(found.isFiltered)
        assertEquals(listOf(3 * 520_000L), found.totals.map { it.cents })
        assertEquals(listOf(MovementFilter.NO_CATEGORY, "Mascotas"), found.categories)
        assertEquals(listOf("Efectivo", "Mercado Pago"), found.paymentMethods)

        viewModel.select { it.copy(filter = it.filter.copy(paymentMethod = "Mercado Pago")) }
        viewModel.listWith("b")
    }

    @Test
    fun M18_month_showsTheSameMonthAsTheList() = runBlocking<Unit> {
        val viewModel = viewModel()
        viewModel.select { it.copy(month = january.minusMonths(1)) }
        viewModel.monthWhen { it.summary.month == january.minusMonths(1) }
    }

    @Test
    fun B10_changingABudget_worksOfflineAndCanGoBackToTheDefaultOne() = runBlocking<Unit> {
        save(december("b"))
        database.session().save(Session("persona@example.com", "planilla"))
        val categories = listOf(CategoryRow(pets, 0), CategoryRow(byHand, 1, hasBudgetRow = false))
        val content = SheetContent(emptyList(), setOf("b"), emptyList(), emptyList(), emptySet(), emptyList(), categories, emptyList())
        database.sync().merge("planilla", emptyList(), content)
        val viewModel = viewModel()
        val month = viewModel.monthWhen { it.budget == 520_000L }
        assertEquals(setOf("Mascotas"), month.withBudgetRow)

        viewModel.changeBudget(january, "Mascotas", 600_000)
        viewModel.monthWhen { it.budget == 600_000L }
        viewModel.changeBudget(january, "Mascotas", null)
        viewModel.monthWhen { it.budget == 520_000L }
        val waiting = database.movements().pendingChanges().filter { it.target == ChangeTarget.BUDGET }
        assertEquals(listOf("2027-01|Mascotas" to ChangeKind.DELETE), waiting.map { it.key to it.kind })
        withTimeout(5_000) { while (syncs < 2) delay(5) }
    }

    @Test
    fun closingTheSearch_keepsTheFiltersInSight() {
        val searching = Selection(january, filter = MovementFilter("comida", category = "Mascotas"), isSearching = true)
        val closed = searching.closeSearch()
        assertEquals(Selection(january, filter = MovementFilter(category = "Mascotas"), isFiltering = true), closed)
        assertEquals(Selection(january), closed.clearFilters())
    }

    private fun viewModel() = HomeViewModel(database, { syncs++ }, today) { throw AssertionError(it) }.also { opened += it }

    private val pets = Category("Mascotas", CategoryGroup.VARIABLE)
    private val byHand = Category("Viajes", CategoryGroup.VARIABLE)

    private val MonthView.budget get() = summary.category("Mascotas")?.progress?.budget

    private suspend fun HomeViewModel.monthWhen(condition: (MonthView) -> Boolean): MonthView = withTimeout(5_000) {
        month.first { it != null && condition(it) }!!
    }

    private fun december(id: String) =
        movement(id).copy(date = LocalDate.of(2026, 12, 20), month = YearMonth.of(2026, 12))

    private suspend fun save(vararg movements: Movement) =
        movements.forEach { database.movements().save(MovementRow(it)) }

    /** Waits until exactly these are listed. */
    private suspend fun HomeViewModel.listWith(vararg ids: String): MovementList = withTimeout(5_000) {
        list.first { list -> list?.days?.flatMap { it.second }?.map { it.id }?.toSet() == ids.toSet() }!!
    }
}
