package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.TAXES_CATEGORY
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementImportTest {
    private val now = LocalDateTime.of(2027, 1, 15, 10, 0)
    private val bbva = read(BBVA_SAMPLE)
    private val library = Rule("libreria sur", "Educación y libros", null, "Útiles")
    private var ids = 0

    private fun read(sample: String) = readStatement(linesOf(sample), now.toLocalDate())!!

    private fun import(
        statement: Statement = bbva,
        card: String = "Visa",
        rules: List<Rule> = emptyList(),
        movements: List<Movement> = emptyList(),
        statements: List<ImportedStatement> = emptyList(),
        answers: Map<String, Boolean> = emptyMap(),
        now: LocalDateTime = this.now,
    ) = StatementImport(
        statement, card, "resumen.pdf", ImportContext(defaultCategories, rules, movements, statements), answers, now,
    ) { "id-${++ids}" }

    private fun StatementImport.line(merchant: String) = movements.single { it.merchant == merchant }

    private val shoes = "MERPAGO*ZAPATERIAPASO"
    private val books = "LIBRERIA SUR 387"

    @Test
    fun S1_statement_isIdentifiedByCardAndClosing() {
        val first = import()
        assertEquals("Visa 2026-12-30", first.id)
        assertFalse(first.isReplacement)
        assertTrue(import(statements = listOf(first.record)).isReplacement)
        assertFalse(import(card = "Mastercard", statements = listOf(first.record)).isReplacement)
        val renamed = first.record.copy(id = "otro")
        assertEquals("otro", import(statements = listOf(renamed)).id)
    }

    @Test
    fun S1_statementWithoutItsRow_isRecognizedByItsMovements() =
        assertTrue(import(movements = import().movements).isReplacement)

    @Test
    fun S2_everyLine_hasItsOwnKey() {
        val twice = BBVA_SAMPLE.replace(
            "60:20-Dic-26 113:SUPER DEL BARRIO 399:444444 500>:62.300,00",
            "60:20-Dic-26 113:SUPER DEL BARRIO 399:444444 500>:62.300,00\n60:20-Dic-26 113:SUPER DEL BARRIO 399:444444 500>:62.300,00",
        )
        val keys = import(read(twice)).movements.map { it.importKey }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue("Visa 2026-12-30|444444|2026-12-20|6230000|ARS" in keys)
        assertTrue("Visa 2026-12-30|444444|2026-12-20|6230000|ARS|2" in keys)
        assertEquals(keys, import(read(twice)).movements.map { it.importKey })
    }

    @Test
    fun S3_replacing_keepsWhatTheUserHad() {
        val first = import()
        val completed = first.line(books).copy(
            category = "Regalos", movementClass = MovementClass.ONE_OFF, detail = "Cuaderno", status = MovementStatus.OK,
        )
        val saved = first.movements - first.line(books) + completed
        val again = import(movements = saved, statements = listOf(first.record), rules = listOf(library), now = now.plusDays(1))
        assertEquals(completed, again.line(books))
        assertEquals(emptyList<Movement>(), again.changed)
        assertEquals(emptyList<String>(), again.deletedIds)
        assertEquals("only what the app proposes counts as a use", emptyList<Rule>(), again.usedRules)
    }

    @Test
    fun S3_lineThatNobodyCompleted_takesTheRulesCreatedSince() {
        val first = import()
        val later = now.plusDays(1)
        val again = import(movements = first.movements, rules = listOf(library), now = later)
        val expected = first.line(books).copy(
            category = "Educación y libros", detail = "Útiles", status = MovementStatus.OK, modified = later,
        )
        assertEquals(listOf(expected), again.changed)
        assertEquals(listOf(library), again.usedRules)
    }

    @Test
    fun S3_linesNoLongerPresent_areRemovedAndNewOnesAdded() {
        val incomplete = import(read(BBVA_SAMPLE.replace("20-Dic-26 113", "20-???-26 113")))
        val whole = import(movements = incomplete.movements)
        assertEquals(listOf(incomplete.line(DIFFERENCE_MERCHANT).id), whole.deletedIds)
        assertEquals(listOf("SUPER DEL BARRIO"), whole.changed.map { it.merchant })
    }

    @Test
    fun S3_splitMovementsAndRowsAddedByHand_stay() {
        val first = import()
        val half = first.line(books).copy(cents = 1_000_000, category = "Regalos", status = MovementStatus.OK)
        val parts = listOf(half, half.copy(id = "parte", category = "Mascotas"))
        val byHand = first.line(books).copy(id = "agregado", importKey = null)
        val again = import(movements = first.movements - first.line(books) + parts + byHand)
        assertEquals(parts, again.movements.filter { it.merchant == books })
        assertEquals(emptyList<Movement>(), again.changed)
        assertEquals(emptyList<String>(), again.deletedIds)
    }

    @Test
    fun S4_difference_isAddedAsAMovementToReview() {
        val missing = read(BBVA_SAMPLE.replace("20-Dic-26 113", "20-???-26 113").replace("12-Dic-26", "12-???-26"))
        val rule = Rule("resumen", "Regalos", null)
        val added = import(missing, rules = listOf(rule)).movements.filter { it.merchant == DIFFERENCE_MERCHANT }
        assertEquals(listOf(Currency.ARS to 6_230_000L, Currency.USD to 1_000L), added.map { it.currency to it.cents })
        assertTrue(added.all { it.category == null && it.status == MovementStatus.TO_REVIEW && it.date == missing.closing })
        assertEquals(2, added.map { it.importKey }.toSet().size)
    }

    @Test
    fun S4_movements_addUpToWhatIsPaid() {
        for (sample in listOf(BBVA_SAMPLE, BBVA_SAMPLE.replace("20-Dic-26 113", "20-???-26 113"))) {
            // The balance before was paid whole.
            val total = import(read(sample)).movements.filter { it.currency == Currency.ARS }.sumOf { it.cents }
            assertEquals(15_100_000L, total)
        }
    }

    @Test
    fun S5_payments_areNotImported() = assertFalse(import().movements.any { it.merchant.startsWith("SU PAGO") })

    @Test
    fun S6_S7_taxes_haveTheirCategory() {
        val anyRule = Rule("impuesto", "Regalos", null)
        val taxes = import(rules = listOf(anyRule)).movements.filter { it.category == TAXES_CATEGORY }
        assertEquals(listOf(-200_000L, 150_000L, 250_000L), taxes.map { it.cents })
        assertTrue(taxes.all { it.movementClass == MovementClass.VARIABLE && it.status == MovementStatus.OK })
    }

    @Test
    fun S6_withoutTheTaxesCategory_areToReview() {
        val context = ImportContext(defaultCategories.filter { it.name != TAXES_CATEGORY })
        val import = StatementImport(bbva, "Visa", "", context, emptyMap(), now) { "id-${++ids}" }
        assertEquals(MovementStatus.TO_REVIEW, import.line("IMPUESTO DE SELLOS").status)
    }

    @Test
    fun S8_adjustmentWithARule_isSuggestedButToReview() {
        val adjustment = import(rules = listOf(Rule("ajuste", "Extras", null))).line("AJUSTE A FAVOR")
        assertEquals("Extras" to -100_000L, adjustment.category to adjustment.cents)
        assertEquals(MovementStatus.TO_REVIEW, adjustment.status)
    }

    @Test
    fun S9_unknownSection_isToReview() {
        val statement = read(BBVA_SAMPLE.replace("60:Consumos Luz Prueba", "60:Planes especiales"))
        val import = import(statement, rules = listOf(Rule("super del barrio", "Supermercado", null)))
        assertEquals(MovementStatus.TO_REVIEW, import.line("SUPER DEL BARRIO").status)
    }

    @Test
    fun S10_installment_overridesTheClassOfTheRule() {
        val rule = Rule("zapateriapaso", "Indumentaria y cuidado personal", MovementClass.ONE_OFF)
        val installment = import(rules = listOf(rule)).line(shoes)
        assertEquals("3 de 3" to MovementClass.INSTALLMENT, installment.installment to installment.movementClass)
        assertEquals(MovementStatus.OK, installment.status)
    }

    @Test
    fun S16_M7_everyMovement_isOfTheCardAndTheMonthItIsPaid() {
        val import = import()
        assertEquals(YearMonth.of(2027, 1), import.month)
        import.movements.forEach {
            assertEquals("Visa", it.paymentMethod)
            assertEquals(Origin.STATEMENT, it.origin)
            assertEquals(import.id, it.statementId)
            assertEquals(import.month, it.month)
        }
        assertEquals(LocalDate.of(2026, 10, 18), import.line(shoes).date)
    }

    @Test
    fun R4_R5_withoutACategory_linesAreToReview() {
        val asks = Rule("libreria sur", null, MovementClass.FIXED, "Útiles")
        val import = import(rules = listOf(asks))
        val line = import.line(books)
        assertNull(line.category)
        assertEquals("Útiles", line.detail)
        assertEquals(MovementStatus.TO_REVIEW, line.status)
        assertEquals(MovementStatus.TO_REVIEW, import.line("SUPER DEL BARRIO").status)
        assertEquals(emptyList<Rule>(), import.usedRules)
    }

    @Test
    fun M9_ruleForAnInactiveCategory_isNotUsed() {
        val categories = defaultCategories.map { it.copy(active = it.name != library.category) }
        val import = StatementImport(bbva, "Visa", "", ImportContext(categories, listOf(library)), emptyMap(), now) { "id-${++ids}" }
        assertNull(import.line(books).category)
    }

    @Test
    fun M2_typeFollowsTheCategoryOfTheRule() {
        val line = import(rules = listOf(library.copy(category = "Compra USD"))).line(books)
        assertEquals(MovementType.SAVINGS, line.type)
    }

    @Test
    fun R6_rules_countOnceForEachLine() {
        val rules = listOf(Rule("barrio", "Salidas", null))
        assertEquals(2, import(rules = rules).usedRules.size)
    }

    private val byHand = movement("a-mano").copy(
        date = LocalDate.of(2026, 12, 6), month = YearMonth.of(2026, 12), cents = 2_000_000,
        category = "Regalos", movementClass = MovementClass.ONE_OFF, detail = "Cuaderno", merchant = "",
    )

    @Test
    fun S18_sameExpense_isAskedAndBlocksSaving() {
        val import = import(movements = listOf(byHand))
        val question = import.questions.single()
        assertEquals(books to "a-mano", question.line.merchant to question.manual.id)
        assertFalse(import.canSave)
        assertTrue(import(movements = listOf(byHand), answers = mapOf("a-mano" to false)).canSave)
    }

    @Test
    fun S18_ifItIsTheSame_onlyTheLineStaysWithWhatTheUserHad() {
        val import = import(movements = listOf(byHand), rules = listOf(library), answers = mapOf("a-mano" to true))
        val line = import.line(books)
        assertEquals("Regalos" to "Cuaderno", line.category to line.detail)
        assertEquals(MovementClass.ONE_OFF to MovementStatus.OK, line.movementClass to line.status)
        assertEquals(YearMonth.of(2027, 1) to "Visa", line.month to line.paymentMethod)
        assertEquals(listOf("a-mano"), import.deletedIds)
        assertEquals(emptyList<Rule>(), import.usedRules)
    }

    @Test
    fun S18_ifItIsAnother_bothStay() {
        val import = import(movements = listOf(byHand), answers = mapOf("a-mano" to false))
        assertNull(import.line(books).category)
        assertEquals(emptyList<String>(), import.deletedIds)
    }

    @Test
    fun S18_onlySimilarExpenses_areAsked() {
        fun asked(movement: Movement) = import(movements = listOf(movement)).questions.size
        assertEquals(1, asked(byHand.copy(date = LocalDate.of(2026, 12, 7))))
        assertEquals(1, asked(byHand.copy(date = LocalDate.of(2026, 12, 1))))
        assertEquals(0, asked(byHand.copy(date = LocalDate.of(2026, 12, 8))))
        assertEquals(0, asked(byHand.copy(cents = 2_000_001)))
        assertEquals(0, asked(byHand.copy(currency = Currency.USD)))
        assertEquals(0, asked(byHand.copy(type = MovementType.SAVINGS)))
        assertEquals(0, asked(byHand.copy(origin = Origin.STATEMENT)))
        assertEquals("a tax", 0, asked(byHand.copy(cents = 150_000, date = bbva.closing)))
    }

    @Test
    fun S18_eachExpense_matchesTheClosestLineOnly() {
        val near = byHand.copy(id = "cerca", date = LocalDate.of(2026, 12, 4))
        assertEquals(listOf("cerca"), import(movements = listOf(byHand, near)).questions.map { it.manual.id })
        val twice = read(
            BBVA_SAMPLE.replace(
                "60:04-Dic-26 113:LIBRERIA SUR 12345678 387 399:222222 500>:20.000,00",
                "60:04-Dic-26 113:LIBRERIA SUR 399:222222 500>:20.000,00\n60:05-Dic-26 113:OTRA LIBRERIA 399:222223 500>:20.000,00",
            ),
        )
        assertEquals("OTRA LIBRERIA", import(twice, movements = listOf(byHand)).questions.single().line.merchant)
        assertEquals(2, import(twice, movements = listOf(byHand, near)).questions.size)
    }

    @Test
    fun S18_S10_installment_keepsItsClass() {
        val shoesByHand = byHand.copy(cents = 3_000_000, date = LocalDate.of(2026, 10, 18))
        val import = import(movements = listOf(shoesByHand), answers = mapOf("a-mano" to true))
        assertEquals("Regalos" to MovementClass.INSTALLMENT, import.line(shoes).let { it.category to it.movementClass })
    }

    @Test
    fun S18_expenseWithoutACategory_leavesTheOneOfTheRule() {
        val blank = byHand.copy(category = null, status = MovementStatus.TO_REVIEW)
        val line = import(movements = listOf(blank), rules = listOf(library), answers = mapOf("a-mano" to true)).line(books)
        assertEquals("Educación y libros" to "Cuaderno", line.category to line.detail)
    }

    @Test
    fun S18_lineImportedBefore_isNotAskedAgain() {
        val saved = import().movements
        assertEquals(emptyList<SameExpense>(), import(movements = saved + byHand).questions)
    }

    @Test
    fun record_hasTheDatesAndTotals() {
        val record = import().record
        assertEquals(listOf(15_100_000L, 1_000L), listOf(record.centsArs, record.centsUsd))
        assertEquals(listOf(bbva.closing, bbva.due, bbva.nextClosing, bbva.nextDue), with(record) { listOf(closing, due, nextClosing, nextDue) })
        assertEquals("resumen.pdf" to import().movements.size, record.fileName to record.lineCount)
    }
}
