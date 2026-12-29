package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Currency.ARS
import com.ladelpueblo.organizada.domain.Currency.USD
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.domain.statement.StatementSection.ADJUSTMENTS
import com.ladelpueblo.organizada.domain.statement.StatementSection.PURCHASES
import com.ladelpueblo.organizada.domain.statement.StatementSection.TAXES
import com.ladelpueblo.organizada.domain.statement.StatementSection.UNKNOWN
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class StatementTest {
    private val today = LocalDate.of(2027, 1, 15)
    private val bbva = read(BBVA_SAMPLE)
    private val mercadoPago = read(MERCADO_PAGO_SAMPLE)

    private fun read(sample: String, today: LocalDate = this.today) = readStatement(linesOf(sample), today)!!
    private fun Statement.line(merchant: String) = lines.single { it.merchant == merchant }

    @Test
    fun bbva_hasItsCardAndDates() {
        assertEquals(StatementFormat.BBVA, bbva.format)
        assertEquals("Visa Signature", bbva.card)
        assertEquals(LocalDate.of(2026, 12, 30), bbva.closing)
        assertEquals(LocalDate.of(2027, 1, 8), bbva.due)
        assertEquals(LocalDate.of(2027, 1, 28), bbva.nextClosing)
        assertEquals(LocalDate.of(2027, 2, 8), bbva.nextDue)
        assertEquals(mapOf(ARS to 15_100_000L, USD to 1_000L), bbva.balance)
    }

    @Test
    fun bbva_readsEveryBlockOfPurchases_evenAcrossPages() {
        assertEquals(
            listOf("MERPAGO*ZAPATERIAPASO", "LIBRERIA SUR 387", "GOOGLE *Curso", "SUPER DEL BARRIO", "CLUB DEL BARRIO 11/2"),
            bbva.lines.filter { it.section == PURCHASES }.map { it.merchant },
        )
        assertEquals("222222", bbva.line("LIBRERIA SUR 387").coupon)
    }

    @Test
    fun S4_statementThatWasReadWhole_hasNoDifference() {
        assertEquals(emptyMap<Any, Any>(), bbva.differences)
        assertEquals(emptyMap<Any, Any>(), mercadoPago.differences)
    }

    @Test
    fun S4_whatCouldNotBeRead_isTheDifference() {
        val statement = read(BBVA_SAMPLE.replace("20-Dic-26 113", "20-???-26 113").replace("12-Dic-26", "12-???-26"))
        assertEquals(mapOf(ARS to 6_230_000L, USD to 1_000L), statement.differences)
    }

    @Test
    fun S5_paymentsOfTheStatementBefore_areNotMovements() {
        assertEquals(listOf("SU PAGO EN USD", "SU PAGO EN PESOS"), bbva.ignored.map { it.merchant })
        assertEquals(listOf("Pago desde la app"), mercadoPago.ignored.map { it.merchant })
        assertFalse(mercadoPago.lines.any { "periodo anterior" in it.merchant || "Débito" in it.merchant })
    }

    @Test
    fun S6_S7_taxesAndTheirCredit_goTogether() {
        assertEquals(
            listOf("CR.RG 5617 30% M" to -200_000L, "IMPUESTO DE SELLOS" to 150_000L, "DB.RG 5617 30% ( 10000,00 )" to 250_000L),
            bbva.lines.filter { it.section == TAXES }.map { it.merchant to it.cents },
        )
        assertEquals(TAXES, mercadoPago.line("Impuesto al sello").section)
    }

    @Test
    fun S8_otherAdjustments_keepTheirSign() {
        assertEquals(ADJUSTMENTS to -100_000L, bbva.line("AJUSTE A FAVOR").let { it.section to it.cents })
        assertEquals(ADJUSTMENTS to -900_000L, mercadoPago.line("Reembolso de MERPAGO*ALGO").let { it.section to it.cents })
    }

    @Test
    fun S9_sectionTheAppDoesNotKnow_isStillRead() {
        val statement = read(BBVA_SAMPLE.replace("60:Consumos Luz Prueba", "60:Planes especiales"))
        assertEquals(UNKNOWN, statement.line("SUPER DEL BARRIO").section)
        assertEquals(PURCHASES, statement.line("LIBRERIA SUR 387").section)
        assertEquals(emptyMap<Any, Any>(), statement.differences)
    }

    @Test
    fun S10_installments_areTakenOutOfTheMerchant() {
        assertEquals("3 de 3", bbva.line("MERPAGO*ZAPATERIAPASO").installment)
        assertEquals("3 de 3", mercadoPago.line("Zapatería Paso").installment)
        assertEquals("1 de 3", mercadoPago.line("Reembolso de MERPAGO*ALGO").installment)
        assertNull(bbva.line("CLUB DEL BARRIO 11/2").installment)
    }

    @Test
    fun S11_currency_isTheOneOfTheColumn() {
        assertEquals(USD to 1_000L, bbva.line("GOOGLE *Curso").let { it.currency to it.cents })
        assertEquals(USD to 400L, mercadoPago.line("Curso online").let { it.currency to it.cents })
        assertEquals(1, bbva.lines.count { it.currency == USD && it.section == PURCHASES })
        val paidInPesos = read(BBVA_SAMPLE.replace("LIBRERIA SUR", "LIBRERIA SUR USD 15,00"))
        assertEquals(ARS to 2_000_000L, paidInPesos.line("LIBRERIA SUR 387").let { it.currency to it.cents })
    }

    @Test
    fun S13_datesWithoutYear_areTheLatestOnesUntilTheClosing() {
        assertEquals(LocalDate.of(2027, 1, 5), mercadoPago.closing)
        assertEquals(LocalDate.of(2027, 1, 10), mercadoPago.due)
        assertEquals(LocalDate.of(2027, 2, 5), mercadoPago.nextClosing)
        assertEquals(LocalDate.of(2027, 2, 10), mercadoPago.nextDue)
        assertEquals(LocalDate.of(2026, 12, 26), mercadoPago.line("MERPAGO*FERRETERIA").date)
        assertEquals(LocalDate.of(2027, 1, 2), mercadoPago.line("Curso online").date)
        // After the closing day: it can only be from the year before.
        assertEquals(LocalDate.of(2026, 1, 6), mercadoPago.line("Zapatería Paso").date)
    }

    @Test
    fun S13_statementImportedMonthsLater_keepsItsYear() {
        assertEquals(LocalDate.of(2027, 1, 5), read(MERCADO_PAGO_SAMPLE, LocalDate.of(2027, 12, 1)).closing)
    }

    @Test
    fun S13_closingInDecember_isPaidTheNextYear() {
        val sample = MERCADO_PAGO_SAMPLE.replace("180:5 de enero", "180:28 de diciembre")
        val statement = read(sample)
        assertEquals(LocalDate.of(2026, 12, 28), statement.closing)
        assertEquals(LocalDate.of(2027, 1, 10), statement.due)
    }

    @Test
    fun S14_card_isRecognizedAmongThePaymentMethods() {
        assertEquals("Visa", bbva.cardIn(defaultPaymentMethods)?.name)
        assertEquals("Mastercard", bbva.copy(card = "Mastercard Black").cardIn(defaultPaymentMethods)?.name)
        assertEquals("Tarjeta de Mercado Pago", mercadoPago.cardIn(defaultPaymentMethods)?.name)
        val renamed = listOf(PaymentMethod("La del banco", PaymentKind.CREDIT, StatementFormat.BBVA))
        assertEquals("La del banco", bbva.cardIn(renamed)?.name)
        assertNull(bbva.cardIn(renamed + PaymentMethod("La otra", PaymentKind.CREDIT, StatementFormat.BBVA)))
    }

    @Test
    fun S15_accountAndDocumentNumbers_areLeftOut() {
        assertFalse("0123456789" in bbva.toString())
        assertFalse("12345678" in bbva.toString())
    }

    @Test
    fun otherDocuments_areNotStatements() {
        assertNull(readStatement(linesOf("60:Factura de otra empresa"), today))
        assertNull(readStatement(emptyList(), today))
    }

    @Test
    fun statementWithoutItsDatesOrTotals_isNotGuessed() {
        for (essential in listOf("CIERRE ACTUAL", "SALDO ACTUAL", "SALDO ANTERIOR")) {
            assertThrows(UnreadableStatementException::class.java) { read(BBVA_SAMPLE.replace(essential, "OTRA COSA")) }
        }
    }
}
