package com.ladelpueblo.organizada.domain

import com.ladelpueblo.organizada.domain.MovementClass.FIXED
import com.ladelpueblo.organizada.domain.MovementClass.VARIABLE
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test
    fun R1_normalization() {
        val examples = mapOf(
            "MERPAGO*LIBRERIA" to "libreria",
            "GOOGLE *Claude by Anth USD 19,34" to "claude by anth",
            "DLO*Pedidos SA" to "pedidos sa",
            "CP*PELUQUERIA" to "peluqueria",
            "SUPER CENTRO 387" to "super centro",
            "TIENDA C.03/03" to "tienda",
            "TIENDA 11/2" to "tienda",
            "Servicio USD 1.234,56 mensual" to "servicio mensual",
            "Farmacia00012345" to "farmacia",
            "  Súper   del  Ñandú " to "super del nandu",
            "Mc'Donal-S" to "mc donal s",
            "Café*Bar" to "bar",
            "PROMO*" to "promo",
            "1810" to "",
            "" to "",
        )
        assertEquals(examples, examples.mapValues { normalize(it.key) })
    }

    @Test
    fun R2_onlyWholeWords() {
        val rules = book(rule("mate", "Extras"), rule("comida mascotas", "Mascotas"))
        assertEquals("Extras", rules.find("", "merpago*mate")?.category)
        assertNull(rules.find("", "Mateo"))
        assertEquals("Mascotas", rules.find("Comida mascotas, 15 kg", "")?.category)
        assertNull("not the same order", rules.find("mascotas comida", ""))
        assertNull("words, not meanings", rules.find("alimento perros", ""))
    }

    @Test
    fun R3_mostSpecificWins() {
        val rules = book(rule("perez", "Extras"), rule("juan perez garcia", "Mascotas"), rule("garcia", "Familia"))
        assertEquals("Mascotas", rules.find("", "Juan Pérez García")?.category)
        assertEquals("the longer one on a tie", "Familia", rules.find("", "Pérez y García")?.category)
    }

    @Test
    fun R10_whatGoesBeforeWhere() {
        val rules = book(rule("regalo", "Regalos"), rule("super centro", "Supermercado"))
        assertEquals("Regalos", rules.find("Regalo", "Super Centro")?.category)
        assertEquals("Supermercado", rules.find("Yerba", "Super Centro")?.category)
    }

    @Test
    fun rulesWithoutWords_neverApply() {
        assertNull(book(rule("1810", "Extras")).find("", ""))
    }

    @Test
    fun R6_usingARule_countsIt() {
        val day = LocalDate.of(2027, 1, 5)
        val used = rule("mate", "Extras").copy(timesUsed = 2).usedOn(day)
        assertEquals(3 to day, used.timesUsed to used.lastUsed)
    }

    @Test
    fun R7_remembersWhatItIs_andNotTheMerchant() {
        val offer = offer(detail = "Comida mascotas", merchant = "Forrajería del centro", category = "Mascotas")!!
        assertTrue(offer.checked)
        assertEquals(Rule("Comida mascotas", "Mascotas", VARIABLE), offer.accept("Mascotas", VARIABLE))
    }

    @Test
    fun R7_withoutSayingWhatItIs_remembersTheMerchant() {
        assertEquals("Juana Ejemplo", offer(merchant = " Juana Ejemplo ", category = "Mascotas")?.text)
    }

    @Test
    fun R7_editing_isNotCheckedByDefault() {
        assertFalse(offer(detail = "Comida", category = "Mascotas", isNew = false)!!.checked)
    }

    @Test
    fun R7_choosingSomethingElse_offersToChangeTheRule() {
        val rule = rule("super centro", "Supermercado").copy(usualDetail = "Compras", timesUsed = 4)
        val offer = offer(merchant = "Super Centro 387", category = "Regalos", rules = book(rule))!!
        assertFalse(offer.checked)
        assertEquals(rule.copy(category = "Regalos"), offer.accept("Regalos", VARIABLE))
        assertEquals(
            "also for another class",
            rule,
            offer(merchant = "Super Centro", category = "Supermercado", movementClass = FIXED, rules = book(rule))?.rule,
        )
    }

    @Test
    fun R7_newDetailInAKnownPlace_isRememberedApart() {
        val rules = book(rule("super centro", "Supermercado"))
        val offer = offer(detail = "Regalo", merchant = "Super Centro", category = "Regalos", rules = rules)!!
        assertEquals("Regalo", offer.text)
        assertNull(offer.rule)
        assertTrue(offer.checked)
    }

    @Test
    fun R7_nothingToRemember_offersNothing() {
        val rules = book(rule("super centro", "Supermercado"))
        assertNull(offer(merchant = "Super Centro", category = "Supermercado", rules = rules))
        assertNull(offer(detail = "Yerba", merchant = "Super Centro", category = "Supermercado", rules = rules))
        assertNull(offer(category = "Supermercado"))
        assertNull("no words", offer(merchant = "1810", category = "Salidas"))
    }

    private fun rule(pattern: String, category: String) = Rule(pattern, category, VARIABLE)

    private fun book(vararg rules: Rule) = RuleBook(rules.toList())

    private fun offer(
        detail: String = "",
        merchant: String = "",
        category: String,
        movementClass: MovementClass = VARIABLE,
        isNew: Boolean = true,
        rules: RuleBook = book(),
    ) = rules.offerToRemember(detail, merchant, category, movementClass, isNew)
}
