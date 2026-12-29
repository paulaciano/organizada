package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReviewContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val edited = mutableListOf<Movement>()
    private var opened = 0
    private var imports = 0

    private fun show(movements: List<Movement>, invalidRows: List<String>) = compose.setContent {
        ReviewContent(
            movements.groupBy { it.date }.toList(), invalidRows, LocalDate.of(2027, 1, 5), rememberLazyListState(),
            Modifier, { edited += it }, { opened++ }, { imports++ }, {},
        )
    }

    @Test
    fun V1_movementsAndInvalidRows_areBothListed() {
        val line = movement("a").copy(category = null, detail = "", merchant = "Librería Sur", paymentMethod = "Visa")
        show(listOf(line), listOf("Movimientos, fila 3: Categoría “Mascota”"))
        compose.onNodeWithText("Sin categoría · Visa").assertIsDisplayed()
        compose.onNodeWithText("Librería Sur").performClick()
        assertEquals(listOf(line), edited)
        compose.onNodeWithText("Movimientos, fila 3: Categoría “Mascota”").assertIsDisplayed()
        compose.onNodeWithText("Abrir la planilla").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun V1_nothingToReview_isTold() {
        show(emptyList(), emptyList())
        compose.onNodeWithText("No hay nada para revisar.").assertIsDisplayed()
        compose.onNodeWithText("Importar resumen").performClick()
        assertEquals(1, imports)
    }
}
