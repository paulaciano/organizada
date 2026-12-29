package com.ladelpueblo.organizada.ui.entry

import androidx.compose.ui.text.AnnotatedString
import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.domain.statement.DIFFERENCE_MERCHANT
import com.ladelpueblo.organizada.movement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryFormTest {
    private val today = LocalDate.of(2027, 1, 5)
    private val pets = Rule("comida mascotas", "Mascotas", MovementClass.VARIABLE, timesUsed = 3)
    private val market = Rule("súper centro", "Supermercado", MovementClass.FIXED, "Compra de la semana", timesUsed = 9)

    @Test
    fun amount_isReadAsItIsTyped() {
        val examples = mapOf(
            "" to 0L,
            "12500" to 1_250_000L,
            "12500,5" to 1_250_050L,
            "12.500" to 1_250_000L,
            "1.250.000" to 125_000_000L,
            "$ 12.500,50" to 1_250_050L,
            "12.5" to 1_250L,
            "12,509" to 1_250L,
            "," to 0L,
            ",5" to 50L,
            "007" to 700L,
            "0.500" to 50_000L,
            "9999999999999999999" to 99_999_999_999_900L,
        )
        assertEquals(examples, examples.mapValues { Amount().typed(it.key).cents })
    }

    @Test
    fun amount_typedKeyByKey_endsTheSame() {
        val typed = "1.250.000,75".fold(Amount()) { amount, key -> amount.typed(amount.digits + key) }
        assertEquals(125_000_075L, typed.cents)
    }

    @Test
    fun M4_minusSignOrButton_makeARefund() {
        assertEquals(-1_500_000L, Amount().typed("-15.000").cents)
        assertEquals(-1_500_000L, Amount().flipped().typed("15000").cents)
        assertEquals(1_500_000L, Amount().typed("-15000").flipped().cents)
    }

    @Test
    fun amount_isShownWithThousands_andTheCursorFollows() {
        fun shown(text: String) = ThousandsTransformation.filter(AnnotatedString(text)).text.text
        assertEquals(listOf("", "500", "12.500", "1.250.000,5"), listOf("", "500", "12500", "1250000.5").map(::shown))
        val mapping = ThousandsTransformation.filter(AnnotatedString("12500.5")).offsetMapping
        (0..7).forEach { assertEquals(it, mapping.transformedToOriginal(mapping.originalToTransformed(it))) }
        (0..8).forEach { assertTrue(mapping.transformedToOriginal(it) in 0..7) }
    }

    @Test
    fun M14_amountAndCategoryAreRequired() {
        val amount = Amount("100")
        assertFalse(entry(EntryForm()).canSave)
        assertFalse(entry(EntryForm(amount = amount)).canSave)
        assertFalse(entry(EntryForm(category = "Mascotas")).canSave)
        assertFalse(entry(EntryForm(amount = Amount("0,00"), category = "Mascotas")).canSave)
        assertTrue(entry(EntryForm(amount = amount, category = "Mascotas")).canSave)
    }

    @Test
    fun M5_M6_movementHasWhatTheFormShows() {
        val form = EntryForm(
            amount = Amount("25"),
            detail = " Curso ",
            merchant = " Escuela ejemplo ",
            category = "Educación y libros",
            date = LocalDate.of(2026, 12, 31),
            currency = Currency.USD,
        )
        val now = LocalDateTime.of(2027, 1, 5, 10, 0)
        val expected = movement("a").copy(
            date = LocalDate.of(2026, 12, 31),
            month = YearMonth.of(2026, 12),
            category = "Educación y libros",
            detail = "Curso",
            merchant = "Escuela ejemplo",
            cents = 2_500,
            currency = Currency.USD,
            created = now,
            modified = now,
        )
        assertEquals(expected, entry(form).toMovement("a", now))
    }

    @Test
    fun M15_classFollowsTheCategoryUntilChosen() {
        val fixed = EntryForm(category = "Salud")
        assertEquals(MovementClass.FIXED, entry(fixed).movementClass)
        assertEquals(MovementClass.VARIABLE, entry(fixed.withCategory("Mascotas")).movementClass)
        assertEquals(MovementClass.ONE_OFF, entry(fixed.withClass(MovementClass.ONE_OFF)).movementClass)
    }

    @Test
    fun M16_proposesTodayPesosAndTheLastPaymentMethodOfThatType() {
        val history = listOf(
            movement("d").copy(paymentMethod = "Visa"),
            movement("c").copy(paymentMethod = "Mercado Pago", type = MovementType.INCOME),
            movement("b").copy(paymentMethod = "Débito del banco"),
            movement("a"),
        )
        val catalog = catalog(history = history)
        assertEquals("Débito del banco", entry(EntryForm(), catalog).paymentMethod)
        assertEquals("Mercado Pago", entry(EntryForm(type = MovementType.INCOME), catalog).paymentMethod)
        assertEquals("without any, the first one", "Efectivo", entry(EntryForm(type = MovementType.SAVINGS), catalog).paymentMethod)
        assertEquals(today to Currency.ARS, entry(EntryForm()).let { it.date to it.form.currency })
    }

    @Test
    fun M10_creditCardsAreNotOffered() {
        assertEquals(
            listOf("Efectivo", "Mercado Pago", "Transferencia del banco", "Transferencia de Ualá", "Débito del banco"),
            catalog().paymentMethods,
        )
    }

    @Test
    fun M9_inactiveCategories_areNeitherOfferedNorProposed() {
        val catalog = Catalog(
            defaultCategories.map { it.copy(active = it.name != "Mascotas") },
            defaultPaymentMethods,
            listOf(pets),
        )
        val entry = entry(EntryForm(detail = "Comida mascotas"), catalog)
        assertNull(entry.category)
        assertFalse(catalog.categoriesOf(MovementType.EXPENSE).any { it.name == "Mascotas" })
        assertEquals(emptyList<Suggestion>(), catalog.suggestions(TextField.DETAIL, "com", MovementType.EXPENSE))
    }

    @Test
    fun visibleCategories_areTheMostUsedByHandLately() {
        val history = listOf("Regalos", "Regalos", "Familia").map { movement("a").copy(category = it) } +
            List(4) { movement("b").copy(category = "Extras", date = today.minusMonths(4)) } +
            List(4) { movement("c").copy(category = "Salidas", origin = Origin.STATEMENT) }
        val catalog = catalog(history = history)
        val expected = listOf("Regalos", "Familia", "Alquiler y servicios", "Telecomunicaciones", "Auto")
        assertEquals(expected, entry(EntryForm(), catalog).visibleCategories)
        assertEquals(listOf("Mascotas") + expected, entry(EntryForm(category = "Mascotas"), catalog).visibleCategories)
    }

    @Test
    fun M2_changingTheType_leavesTheCategoryBehind() {
        val form = EntryForm(amount = Amount("5"), detail = "Algo", category = "Mascotas", paymentMethod = "Mercado Pago")
        val income = form.withType(MovementType.INCOME)
        assertEquals(EntryForm(MovementType.INCOME, Amount("5"), "Algo"), income)
        assertNull(entry(EntryForm(MovementType.INCOME, detail = "Comida mascotas")).category)
    }

    @Test
    fun R10_ruleProposesCategoryAndClass_withoutChoosingASuggestion() {
        val atTheMarket = EntryForm(merchant = "Super Centro 387")
        assertEquals("Supermercado" to MovementClass.FIXED, entry(atTheMarket).let { it.category to it.movementClass })
        assertEquals("Mascotas", entry(atTheMarket.withDetail("Comida mascotas")).category)
        val other = entry(atTheMarket.withCategory("Regalos"))
        assertEquals("the class was for the rule's category", MovementClass.VARIABLE, other.movementClass)
    }

    @Test
    fun R11_suggestsRulesInBothFields_andDetailsOnlyInWhatItIs() {
        val history = listOf(
            movement("a").copy(detail = "Comida oficina", merchant = "Comedor ejemplo", category = "Comer afuera y delivery"),
            movement("b").copy(detail = "comida OFICINA", category = "Extras"),
            movement("c").copy(detail = "Aguinaldo", category = "Sueldo", type = MovementType.INCOME),
        )
        val catalog = catalog(history = history)
        fun texts(field: TextField, typed: String) =
            catalog.suggestions(field, typed, MovementType.EXPENSE).map { it.text to it.category }

        val rule = "comida mascotas" to "Mascotas"
        assertEquals(listOf(rule, "Comida oficina" to "Comer afuera y delivery"), texts(TextField.DETAIL, "com"))
        assertEquals(listOf(rule), texts(TextField.MERCHANT, "com"))
        assertEquals("from the start of any word", listOf(rule), texts(TextField.DETAIL, "masc"))
        assertEquals(emptyList<Any>(), texts(TextField.DETAIL, "ida"))
        assertEquals("already typed", emptyList<Any>(), texts(TextField.DETAIL, "Comida mascotas"))
        assertEquals("of another type", emptyList<Any>(), texts(TextField.DETAIL, "agui"))
        assertEquals(emptyList<Any>(), texts(TextField.DETAIL, " "))
    }

    @Test
    fun R11_choosingAMerchant_fillsCategoryAndUsualDetail() {
        val suggestion = catalog().suggestions(TextField.MERCHANT, "sup", MovementType.EXPENSE).single()
        val chosen = EntryForm(category = "Regalos").choose(TextField.MERCHANT, suggestion)
        assertEquals("Compra de la semana", chosen.detail)
        val entry = entry(chosen)
        assertEquals("Supermercado" to MovementClass.FIXED, entry.category to entry.movementClass)
        assertNull("nobody typed that detail", entry.offer)
        assertEquals("súper centro", entry(chosen.withCategory("Regalos")).offer?.rule?.pattern)

        assertEquals("goes away with its merchant", "", chosen.withMerchant("Otro").detail)
        assertEquals("Yerba", EntryForm(detail = "Yerba").choose(TextField.MERCHANT, suggestion).detail)
    }

    @Test
    fun R11_choosingADetailUsedBefore_goesBeforeTheMerchantsRule() {
        val history = listOf(movement("a").copy(detail = "Regalo", category = "Regalos", movementClass = MovementClass.ONE_OFF))
        val catalog = catalog(history = history)
        val suggestion = catalog.suggestions(TextField.DETAIL, "reg", MovementType.EXPENSE).single()
        val chosen = EntryForm(merchant = "Súper centro").choose(TextField.DETAIL, suggestion)
        assertEquals("Regalos" to MovementClass.ONE_OFF, entry(chosen, catalog).let { it.category to it.movementClass })
        assertEquals("until it is edited", "Supermercado", entry(chosen.withDetail("Reg"), catalog).category)
    }

    @Test
    fun R7_tickingTheBox_lastsUntilTheChoiceChanges() {
        val form = EntryForm(merchant = "Súper centro", category = "Regalos")
        assertFalse(entry(form).remembers)
        val ticked = form.copy(remember = true)
        assertTrue(entry(ticked).remembers)
        assertFalse(entry(ticked.withCategory("Extras")).remembers)
        assertTrue("new ones come ticked", entry(EntryForm(detail = "Regalo", category = "Regalos")).remembers)
    }

    @Test
    fun saveAndAddAnother_keepsTypeAndDate() {
        val form = EntryForm(MovementType.INCOME, Amount("5", negative = true), "Algo", date = today, currency = Currency.USD)
        assertEquals(EntryForm(MovementType.INCOME, date = today), form.next())
        assertTrue(form.next().isBlank)
    }

    @Test
    fun withoutCategories_nothingBreaks() {
        val entry = entry(EntryForm(amount = Amount("5"), detail = "Comida mascotas"), Catalog(rules = listOf(pets)))
        assertFalse(entry.canSave)
        assertEquals(emptyList<String>(), entry.visibleCategories)
        assertEquals(listOf<Category>(), entry.categories)
    }

    @Test
    fun M1_correcting_changesOnlyWhatTheFormShows() {
        val original = movement("a").copy(
            month = YearMonth.of(2027, 2),
            cents = -123_450,
            merchant = "Forrajería ejemplo",
            installment = "3 de 3",
            statementId = "visa",
            importKey = "clave",
            origin = Origin.STATEMENT,
        )
        val now = LocalDateTime.of(2027, 1, 6, 10, 0)
        val untouched = entry(original.toForm(), original = original)
        assertFalse(untouched.hasChanges)
        assertEquals(original.copy(modified = now), untouched.toMovement("otro", now))

        val newDate = LocalDate.of(2026, 12, 31)
        val moved = entry(original.toForm().copy(date = newDate), original = original)
        assertTrue(moved.hasChanges)
        assertEquals("M7: the statement's month", YearMonth.of(2027, 2), moved.toMovement("otro", now).month)

        val manual = movement("a")
        val movedManual = entry(manual.toForm().copy(date = newDate), original = manual)
        assertEquals("M6", YearMonth.of(2026, 12), movedManual.toMovement("otro", now).month)
    }

    @Test
    fun M17_datesMoreThanAYearAway_askFirst() {
        fun asks(date: LocalDate, original: Movement? = null) = entry(EntryForm(date = date), original = original).hasUnlikelyDate
        assertFalse(asks(today.minusYears(1)))
        assertFalse(asks(today.plusYears(1)))
        assertTrue(asks(today.minusYears(1).minusDays(1)))
        assertTrue(asks(today.plusYears(1).plusDays(1)))
        val old = movement("a").copy(date = today.minusYears(3))
        assertFalse("not changed", asks(old.date, old))
        assertTrue(asks(old.date.minusDays(1), old))
    }

    @Test
    fun M11_correctingWhatWasToReview_leavesItOk_andPaidInCash() {
        val original = movement("a").copy(status = MovementStatus.TO_REVIEW, paymentMethod = "")
        val history = listOf(movement("b").copy(paymentMethod = "Mercado Pago"))
        val entry = entry(original.toForm(), catalog(history = history), original)
        assertEquals("Efectivo", entry.paymentMethod)
        assertEquals(MovementStatus.OK, entry.toMovement("otro", LocalDateTime.of(2027, 1, 6, 10, 0)).status)
    }

    @Test
    fun R4_ruleWithoutCategory_leavesItToTheUser() {
        val catalog = Catalog(defaultCategories, defaultPaymentMethods, listOf(Rule("transferencia", null, null)))
        val form = EntryForm(amount = Amount("5"), merchant = "Transferencia")
        assertNull(entry(form, catalog).category)
        assertFalse(entry(form, catalog).canSave)
        assertEquals("transferencia", entry(form.withCategory("Extras"), catalog).offer?.rule?.pattern)
    }

    @Test
    fun R11_detailFilledInByARule_isNotOfferedWhenCorrecting() {
        val original = movement("a").copy(
            detail = "Compra de la semana",
            merchant = "Súper centro",
            category = "Regalos",
        )
        assertEquals("súper centro", entry(original.toForm(), original = original).offer?.rule?.pattern)
    }

    @Test
    fun correcting_readsTheAmountBack() {
        listOf(1_250_000L, -2_505L, 5L, 0L, 99_999_999_999_999L).forEach { assertEquals(it, Amount.of(it).cents) }
    }

    @Test
    fun M9_M10_correcting_keepsWhatIsNoLongerOffered() {
        val original = movement("a").copy(paymentMethod = "Visa")
        val catalog = Catalog(defaultCategories.map { it.copy(active = it.name != "Mascotas") }, defaultPaymentMethods)
        val entry = entry(original.toForm(), catalog, original)
        assertEquals("Mascotas" to "Visa", entry.category to entry.paymentMethod)
        assertTrue(entry.canSave)
    }

    @Test
    fun R6_R7_correcting_neitherCountsTheRuleNorTicksTheBox() {
        val original = movement("a")
        assertNull(entry(original.toForm(), original = original).usedRule)
        val toRemember = original.copy(detail = "Regalo", category = "Regalos")
        val entry = entry(toRemember.toForm(), original = toRemember)
        assertEquals("Regalo", entry.offer?.text)
        assertFalse(entry.remembers)
    }

    @Test
    fun correcting_isNotChangedByARuleOnItsOwn() {
        val original = movement("a").copy(category = "Extras", movementClass = MovementClass.ONE_OFF)
        val entry = entry(original.toForm(), original = original)
        assertEquals("Extras" to MovementClass.ONE_OFF, entry.category to entry.movementClass)
    }

    private fun catalog(history: List<Movement> = emptyList()) =
        Catalog(defaultCategories, defaultPaymentMethods, listOf(pets, market), history)

    private fun line(id: String, merchant: String = "Librería Sur") = movement(id).copy(
        category = null, detail = "", merchant = merchant, origin = Origin.STATEMENT, status = MovementStatus.TO_REVIEW,
        paymentMethod = "Visa",
    )

    /** [line] being completed with [category], among [others] to review. */
    private fun completing(
        line: Movement,
        category: String,
        others: List<Movement> = emptyList(),
        rules: List<Rule> = emptyList(),
        change: (EntryForm) -> EntryForm = { it },
    ) = Entry(
        change(line.toForm().withCategory(category)),
        Catalog(defaultCategories, defaultPaymentMethods, rules, uncategorized = others + line),
        today,
        line,
    )

    @Test
    fun V3_completingALine_alsoCompletesTheOthersOfItsMerchant() {
        val others = listOf(line("b", "MERPAGO*LIBRERIA SUR"), line("c", "Otra librería"), line("d", "LIBRERIA SUR 387"))
        val entry = completing(line("a"), "Educación y libros", others)
        assertTrue(entry.remembers)
        assertEquals(listOf("b", "d"), entry.alsoCompleted.map { it.id })
        val now = LocalDateTime.of(2027, 1, 5, 10, 0)
        val expected = others[0].copy(category = "Educación y libros", status = MovementStatus.OK, modified = now)
        assertEquals(expected, entry.complete(others[0], now))
    }

    @Test
    fun V3_untickingTheBox_completesOnlyThatLine() {
        val entry = completing(line("a"), "Educación y libros", listOf(line("b"))) { it.copy(remember = false) }
        assertEquals(emptyList<Movement>(), entry.alsoCompleted)
    }

    @Test
    fun V3_lineWithAMoreSpecificRule_isLeftToReview() {
        val rules = listOf(Rule("librería sur centro", null, null))
        val others = listOf(line("b", "Librería Sur Centro"), line("c"))
        assertEquals(listOf("c"), completing(line("a"), "Regalos", others, rules).alsoCompleted.map { it.id })
    }

    @Test
    fun V3_merchantWithARuleThatAlwaysAsks_isNotRememberedByItself() {
        val entry = completing(line("a"), "Regalos", listOf(line("b")), listOf(Rule("librería sur", null, null)))
        assertFalse(entry.remembers)
        assertEquals(emptyList<Movement>(), entry.alsoCompleted)
    }

    @Test
    fun V3_S10_installments_keepTheirClassAndDoNotPassItOn() {
        fun installment(id: String) = line(id).copy(movementClass = MovementClass.INSTALLMENT, installment = "1 de 3")
        val entry = completing(installment("a"), "Salud", listOf(line("b"), installment("c")))
        assertEquals(MovementClass.INSTALLMENT, entry.movementClass)
        assertEquals(MovementClass.FIXED, entry.classToRemember)
        val classes = entry.alsoCompleted.map { entry.complete(it, LocalDateTime.MIN).movementClass }
        assertEquals(listOf(MovementClass.FIXED, MovementClass.INSTALLMENT), classes)
    }

    @Test
    fun R7_statementLine_isRememberedByItsMerchant() {
        val line = line("a", "MERPAGO*LIBRERIA SUR 387")
        val entry = completing(line, "Regalos") { it.withDetail("Cuaderno").withCategory("Regalos") }
        assertEquals("libreria sur", entry.offer?.text)
    }

    @Test
    fun S4_differenceWithTheStatement_isNeverRemembered() =
        assertNull(completing(line("a", DIFFERENCE_MERCHANT), "Regalos").offer)

    @Test
    fun R7_correctingALineAlreadyCategorized_doesNotTickTheBox() {
        val categorized = line("a").copy(category = "Regalos", status = MovementStatus.OK)
        assertFalse(completing(categorized, "Salidas", listOf(line("b"))).remembers)
    }

    @Test
    fun M15_movementWithoutACategory_takesTheClassOfTheOneChosen() {
        assertEquals(MovementClass.FIXED, completing(line("a"), "Salud").movementClass)
        val oneOff = line("a").copy(movementClass = MovementClass.ONE_OFF)
        assertEquals(MovementClass.ONE_OFF, completing(oneOff, "Salud").movementClass)
    }

    private fun entry(form: EntryForm, catalog: Catalog = catalog(), original: Movement? = null) =
        Entry(form, catalog, today, original)
}
