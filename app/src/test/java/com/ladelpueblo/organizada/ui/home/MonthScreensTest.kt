package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.monthSummary
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MonthScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2027, 1, 5)
    private val january = YearMonth.from(today)
    private val lastMonth = movement("before").copy(month = january.minusMonths(1), cents = 100_000)
    private val changes = mutableListOf<Long?>()

    private fun view(month: YearMonth = january, budget: Long? = null, vararg movements: Movement) = MonthView(
        monthSummary(
            month,
            movements.toList() + lastMonth,
            defaultCategories,
            budget?.let { mapOf(budgetKey(month, "Mascotas") to it) }.orEmpty(),
        ),
        setOf("Mascotas"),
    )

    private var shown by mutableStateOf(view(budget = 23_000_000))

    private fun openCategory(failed: Boolean = false) = compose.setContent {
        CategoryScreen(
            "Mascotas", shown, today, rememberLazyListState(), failed, { _, _, cents -> changes += cents }, {}, {}, {},
        )
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun B3_typingABudget_replacesTheOneItHad() {
        openCategory()
        tap("Cambiar presupuesto")
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("5")
        tap("Guardar")
        assertEquals(listOf<Long?>(500), changes)
    }

    @Test
    fun B3_usingTheDefaultBudget_followsTheMonthBeforeAgain() {
        openCategory()
        tap("Cambiar presupuesto")
        compose.onNodeWithText("En diciembre gastaste $ 1.000, sin contar los puntuales.").assertIsDisplayed()
        tap("Usar ese valor")
        tap("Guardar")
        assertEquals(listOf<Long?>(null), changes)
    }

    @Test
    fun B3_savingWithoutTyping_changesNothingEvenIfASyncDid() {
        openCategory()
        tap("Cambiar presupuesto")
        shown = view(budget = 50_000)
        tap("Guardar")
        assertEquals(emptyList<Long?>(), changes)
    }

    @Test
    fun B3_budgetsWithoutAPlaceInTheSpreadsheet_cannotBeChanged() {
        assertNull(view().whyBudgetIsFixed("Mascotas", today))
        assertEquals(R.string.budget_no_row, view().whyBudgetIsFixed("Viajes", today))
        assertEquals(R.string.budget_far_month, view(january.plusMonths(13)).whyBudgetIsFixed("Mascotas", today))
    }

    @Test
    fun budgetThatCouldNotBeSaved_isTold() {
        openCategory(failed = true)
        compose.onNodeWithText("No se pudo guardar el presupuesto. Probá de nuevo.").assertIsDisplayed()
    }

    // Tall enough for the whole list. The dialogs never settle at this size.
    @Config(qualifiers = "w411dp-h2000dp")
    @Test
    fun B8_B9_month_showsWhatIsLeftWhatWentOverAndTheDollars() {
        val month = view(
            budget = 200_000,
            movements = arrayOf(
                movement("a").copy(cents = 50_000),
                movement("b").copy(category = "Salidas", cents = 30_000),
                movement("c").copy(category = "Suscripciones", cents = 1_199, currency = Currency.USD),
            ),
        )
        compose.setContent {
            MonthContent(month, Selection(january), rememberLazyListState(), Modifier, {}, {})
        }
        compose.onNodeWithText("Gastaste $ 800 de $ 2.000 presupuestados", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Queda $ 1.500").assertIsDisplayed()
        compose.onNodeWithText("Te pasaste $ 300").assertIsDisplayed()
        compose.onNodeWithText("US$ 11,99").assertIsDisplayed()
        compose.onAllNodesWithText("Auto").assertCountEquals(0)
    }
}
