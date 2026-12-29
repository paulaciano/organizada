package com.ladelpueblo.organizada.ui.entry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class SplitScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val original = movement("a")
    private val entry = Entry(
        original.toForm(), Catalog(defaultCategories, defaultPaymentMethods), LocalDate.of(2027, 1, 5), original,
    )
    private var form by mutableStateOf(entry.toSplitForm())
    private var saves = 0
    private var closes = 0

    private fun show() = compose.setContent {
        SplitScreen(Split(form, entry), null, { form = it }, { saves++ }, {}, { closes++ })
    }

    private fun type(part: Int, amount: String) =
        compose.onAllNodesWithText("Monto")[part].performScrollTo().performTextInput(amount)

    @Test
    fun M13_savesOnlyWhenThePartsAddUp() {
        show()
        compose.onNodeWithText("Falta repartir $ 5.200").assertExists()
        type(0, "5000")
        compose.onNodeWithText("Falta repartir $ 200").assertExists()
        type(1, "200")
        compose.onNodeWithText("Completá la categoría y el monto de cada parte.").assertExists()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Elegir").performScrollTo().performClick()
        compose.onNodeWithText("Regalos").performScrollTo().performClick()
        compose.onNodeWithText("✓ Las partes suman el total").assertExists()
        compose.onNodeWithText("Guardar").assertIsEnabled().performClick()
        assertEquals(1, saves)
    }

    @Test
    fun M13_partsCanBeAddedAndRemoved_butNeverLessThanTwo() {
        show()
        compose.onAllNodesWithText("Quitar").assertCountEquals(0)
        compose.onNodeWithText("Agregar otra parte").performScrollTo().performClick()
        compose.onAllNodesWithText("Quitar").assertCountEquals(3)
        compose.onAllNodesWithText("Quitar")[2].performScrollTo().performClick()
        assertEquals(entry.toSplitForm(), form)
    }

    @Test
    fun cancelling_asksOnlyIfSomethingWasTyped() {
        show()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, closes)
        type(0, "1")
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, closes)
        compose.onNodeWithText("Descartar").performClick()
        assertEquals(2, closes)
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp")
    fun lyingDown_theButtonsScrollWithTheParts() {
        form = SplitForm(listOf(SplitPart("Mascotas", Amount("5000")), SplitPart("Regalos", Amount("200"))))
        show()
        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        assertEquals(1, saves)
    }
}
