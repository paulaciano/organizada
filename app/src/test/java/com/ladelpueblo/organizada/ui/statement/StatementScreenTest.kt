package com.ladelpueblo.organizada.ui.statement

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.statement.BBVA_SAMPLE
import com.ladelpueblo.organizada.domain.statement.ImportContext
import com.ladelpueblo.organizada.domain.statement.ImportedStatement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.domain.statement.linesOf
import com.ladelpueblo.organizada.domain.statement.readStatement
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatementScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2027, 1, 15, 10, 0)
    private val saved = mutableListOf<StatementImport>()
    private val answers = mutableListOf<Pair<String, Boolean>>()
    private var ids = 0

    private fun import(
        sample: String = BBVA_SAMPLE,
        movements: List<Movement> = emptyList(),
        statements: List<ImportedStatement> = emptyList(),
    ): StatementImport {
        val statement = readStatement(linesOf(sample), now.toLocalDate())!!
        val context = ImportContext(defaultCategories, movements = movements, statements = statements)
        return StatementImport(statement, "Visa", "", context, emptyMap(), now) { "id-${++ids}" }
    }

    private fun show(import: StatementImport) = show(ImportState.Preview(import.statement, listOf("Visa"), import))

    private fun show(state: ImportState) = compose.setContent {
        StatementScreen(state, false, {}, { id, isSame -> answers += id to isSame }, { saved += it }, {}, {})
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text, substring = true))
        compose.onNodeWithText(text, substring = true).assertIsDisplayed()
    }

    @Test
    fun S17_preview_showsWhatWillBeSaved() {
        val import = import()
        show(import)
        listOf(
            "Cerró el 30/12/2026 · Vence el 08/01/2027",
            "Se cuenta en enero 2027",
            "$ 151.000 y US$ 10,00",
            "Coincide con lo que leyó la app",
            "9 movimientos",
            "Sin categoría · Cuota 3 de 3 · A revisar",
            "IMPUESTO DE SELLOS",
            "SU PAGO EN PESOS",
        ).forEach(::scrollTo)
        compose.onNodeWithText("Guardar").performClick()
        assertEquals(listOf(import), saved)
    }

    @Test
    fun S4_difference_isToldAndCanBeSaved() {
        show(import(BBVA_SAMPLE.replace("20-Dic-26 113", "20-???-26 113")))
        scrollTo("Hay $ 62.300 que la app no pudo reconocer")
        compose.onNodeWithText("Guardar").assertIsEnabled()
    }

    @Test
    fun S18_sameExpense_isAskedBeforeSaving() {
        show(import(movements = listOf(movement("a-mano").copy(date = LocalDate.of(2026, 12, 5), cents = 2_000_000))))
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        scrollTo("Sí, es el mismo")
        compose.onNodeWithText("Sí, es el mismo").performClick()
        assertEquals(listOf("a-mano" to true), answers)
    }

    @Test
    fun S1_replacing_asksFirst() {
        show(import(statements = listOf(import().record)))
        compose.onNodeWithText("Guardar").performClick()
        assertEquals(0, saved.size)
        compose.onNodeWithText("Ya importaste este resumen. ¿Lo reemplazo?").assertIsDisplayed()
        compose.onNodeWithText("Reemplazar").performClick()
        assertEquals(1, saved.size)
    }

    @Test
    fun problem_offersAnotherFile() {
        show(ImportState.Failed(ImportProblem.PROTECTED))
        compose.onNodeWithText("El PDF tiene contraseña", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Elegir otro archivo").assertIsDisplayed()
    }
}
