package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.fold
import java.time.LocalDate

private const val DAY = "(\\d{1,2}) de (\\p{L}+)"
private val PERIOD = Regex("cierre (actual|proximo) $DAY vencimiento (?:actual|proximo) $DAY")
private val DATE = Regex("(\\d{1,2})/(\\p{L}{3,4})")
private const val YEARS_TO_LOOK_AT = 8

fun isMercadoPago(lines: List<TextLine>): Boolean {
    val text = lines.map { fold(it.text) }
    return text.any { "mercado pago" in it || "mercadolibre s.r.l." in it } && text.any { PERIOD.containsMatchIn(it) }
}

/** Its dates have no year, so they are worked out from the day it is imported (S13). */
fun readMercadoPago(lines: List<TextLine>, today: LocalDate): Statement {
    val periods = lines.mapNotNull { PERIOD.find(fold(it.text))?.groupValues }.associateBy { it[1] }
    val current = periods["actual"] ?: throw UnreadableStatementException("closing date")
    val closing = lastUntil(today, current[2], current[3]) ?: throw UnreadableStatementException("closing date")
    val due = firstFrom(closing, current[4], current[5]) ?: throw UnreadableStatementException("due date")
    val next = periods["proximo"]
    val nextClosing = next?.let { firstFrom(closing.plusDays(1), it[2], it[3]) }
    return Statement(
        format = StatementFormat.MERCADO_PAGO,
        card = "Tarjeta de crédito",
        closing = closing,
        due = due,
        nextClosing = nextClosing,
        nextDue = nextClosing?.let { firstFrom(it, next[4], next[5]) },
        previousBalance = total(lines, "saldo del periodo anterior") ?: emptyMap(),
        balance = total(lines, "total a pagar") ?: throw UnreadableStatementException("total"),
        lines = readTables(lines, MercadoPagoTables(closing)),
    )
}

private fun total(lines: List<TextLine>, name: String): Map<Currency, Long>? =
    lines.filter { fold(it.text).startsWith("$name ") }.map(::totalsOf).firstOrNull { it.isNotEmpty() }

private fun lastUntil(limit: LocalDate, day: String, month: String): LocalDate? {
    val number = monthNumber(month) ?: return null
    return (0 until YEARS_TO_LOOK_AT)
        .firstNotNullOfOrNull { dateOrNull(limit.year - it, number, day.toInt())?.takeIf { date -> date <= limit } }
}

private fun firstFrom(start: LocalDate, day: String, month: String): LocalDate? {
    val number = monthNumber(month) ?: return null
    return (0 until YEARS_TO_LOOK_AT)
        .firstNotNullOfOrNull { dateOrNull(start.year + it, number, day.toInt())?.takeIf { date -> date >= start } }
}

private class MercadoPagoTables(private val closing: LocalDate) : TableFormat {
    override fun dateOf(word: String): LocalDate? {
        val (day, month) = DATE.matchEntire(word)?.destructured ?: return null
        return lastUntil(closing, day, month)
    }

    override fun isNoise(line: String) = line.startsWith("con tarjeta") || line == "detalle de movimientos"

    override fun isSubtotal(line: String) = line.startsWith("subtotal")

    override fun isEnd(line: String) = line.startsWith("informacion adicional")

    override fun sectionOf(title: String) = when {
        // How the previous balance was reached, which is already in the balance.
        title.startsWith("composicion del saldo") -> null
        title.startsWith("consumos") -> StatementSection.PURCHASES
        title.startsWith("impuestos") -> StatementSection.TAXES
        title.startsWith("pagos anticipados") -> StatementSection.PAYMENTS
        title.startsWith("ajustes y devoluciones") -> StatementSection.ADJUSTMENTS
        else -> StatementSection.UNKNOWN
    }
}
