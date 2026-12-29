package com.ladelpueblo.organizada.ui.entry

import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTest {
    private val today = LocalDate.of(2027, 1, 5)
    private val now = LocalDateTime.of(2027, 1, 5, 18, 0)

    /** $ 62.300, to review. */
    private val line = movement("a").copy(
        date = LocalDate.of(2026, 12, 20),
        category = null,
        detail = "",
        merchant = "Súper del barrio",
        cents = 6_230_000,
        paymentMethod = "Visa",
        origin = Origin.STATEMENT,
        status = MovementStatus.TO_REVIEW,
        statementId = "Visa 2026-12-30",
        importKey = "clave",
    )

    private fun entry(original: Movement, change: (EntryForm) -> EntryForm = { it }) =
        Entry(change(original.toForm()), Catalog(defaultCategories, defaultPaymentMethods), today, original)

    private fun split(entry: Entry, vararg parts: Pair<String?, String>): Split {
        val empty = Split(entry.toSplitForm(), entry)
        return Split(SplitForm(parts.map { (category, amount) -> empty.amountTyped(SplitPart(category), amount) }), entry)
    }

    private fun Split.movements(): List<Movement> {
        var ids = 0
        return toMovements({ "nuevo-${++ids}" }, now)
    }

    @Test
    fun M13_parts_shareEverythingButCategoryAmountAndDetail() {
        val split = split(entry(line), "Supermercado" to "47.300", "Mascotas" to "15.000")
        val form = split.form.change(1, split.form.parts[1].withDetail(" Alimento\n"))
        val parts = Split(form, split.entry).movements()
        val first = line.copy(category = "Supermercado", cents = 4_730_000, status = MovementStatus.OK, modified = now)
        val second = first.copy(id = parts[1].id, category = "Mascotas", cents = 1_500_000, detail = "Alimento")
        assertEquals(listOf(first, second), parts)
        assertEquals(YearMonth.of(2027, 1), second.month)
        assertEquals(2, parts.map { it.id }.toSet().size)
    }

    @Test
    fun M13_parts_mustAddUpToTheTotal() {
        fun missing(vararg amounts: String) = split(entry(line), *amounts.map { "Mascotas" to it }.toTypedArray())
            .let { it.missing to it.canSave }
        assertEquals(1_500_000L to false, missing("47.300", ""))
        assertEquals(1L to false, missing("47.300", "14.999,99"))
        assertEquals(-1L to false, missing("47.300", "15.000,01"))
        assertEquals(0L to true, missing("47.300", "14.999,99", "0,01"))
    }

    @Test
    fun M13_everyPart_needsACategoryAndAnAmount() {
        assertFalse(split(entry(line), "Supermercado" to "47.300", null to "15.000").canSave)
        assertFalse(split(entry(line), "Supermercado" to "47.300", "Una que no existe" to "15.000").canSave)
        assertFalse(split(entry(line), "Supermercado" to "62.300", "Mascotas" to "").canSave)
        assertFalse(split(entry(line), "Supermercado" to "62.300").canSave)
    }

    @Test
    fun M13_M4_partsOfARefund_areRefunds() {
        val split = split(entry(line.copy(cents = -6_230_000)), "Supermercado" to "47.300", "Mascotas" to "-15.000")
        assertTrue(split.canSave)
        assertEquals(listOf(-4_730_000L, -1_500_000L), split.movements().map { it.cents })
        val halfway = split(entry(line.copy(cents = -6_230_000)), "Supermercado" to "47.300", "Mascotas" to "")
        assertEquals(1_500_000L, halfway.missing)
    }

    @Test
    fun M13_M15_class_isTheOneOfThePurchaseOrOfTheCategory() {
        fun classes(original: Movement) =
            split(entry(original), "Mascotas" to "47.300", "Salud" to "15.000").movements().map { it.movementClass }
        val pets = line.copy(category = "Mascotas")
        assertEquals(listOf(MovementClass.VARIABLE, MovementClass.FIXED), classes(pets))
        assertEquals(listOf(MovementClass.FIXED, MovementClass.FIXED), classes(pets.copy(movementClass = MovementClass.FIXED)))
        for (whole in listOf(MovementClass.ONE_OFF, MovementClass.INSTALLMENT)) {
            assertEquals(listOf(whole, whole), classes(pets.copy(movementClass = whole)))
        }
    }

    @Test
    fun M13_correctionsMadeBeforeSplitting_areKept() {
        val entry = entry(movement("a")) { it.withMerchant("Veterinaria").copy(amount = Amount("100")) }
        assertEquals(SplitPart("Mascotas", detail = "Comida mascotas"), entry.toSplitForm().parts.first())
        val split = split(entry, "Mascotas" to "60", "Regalos" to "40")
        assertTrue(split.canSave)
        assertEquals(listOf("Veterinaria", "Veterinaria"), split.movements().map { it.merchant })
    }

    @Test
    fun M13_onlySavedMovementsWithAnAmount_canBeSplit() {
        assertTrue(entry(line).canSplit)
        assertFalse(entry(line) { it.copy(amount = Amount()) }.canSplit)
        val new = EntryForm(amount = Amount("100"), category = "Mascotas")
        assertFalse(Entry(new, Catalog(defaultCategories, defaultPaymentMethods), today).canSplit)
    }
}
