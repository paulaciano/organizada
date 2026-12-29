package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.fold
import java.time.LocalDate

private val DATE = Regex("(\\d{1,2})-(\\p{L}{3,4})-(\\d{2})")
private val INSTALLMENT = Regex("\\s*\\bC\\.(\\d{1,2})/(\\d{1,2})(?!\\S)")
private const val LINES_AFTER_HEADER = 3

fun isBbva(lines: List<TextLine>) = lines.any { fold(it.text).startsWith("banco bbva argentina") }

/** Mastercard and Visa share one layout. */
fun readBbva(lines: List<TextLine>): Statement {
    val dates = datesAfter(lines, "cierre actual vencimiento actual")
    val otherDates = datesAfter(lines, "cierre anterior vencimiento anterior")
    return Statement(
        format = StatementFormat.BBVA,
        // The rest of the line is the number of the account (S15).
        card = lines.map { it.text }.firstOrNull { " cuenta " in it }?.substringBefore(" cuenta ")
            ?: throw UnreadableStatementException("card"),
        closing = dates.getOrNull(0) ?: throw UnreadableStatementException("closing date"),
        due = dates.getOrNull(1) ?: throw UnreadableStatementException("due date"),
        nextClosing = otherDates.getOrNull(2),
        nextDue = otherDates.getOrNull(3),
        previousBalance = balance(lines, "saldo anterior"),
        balance = balance(lines, "saldo actual"),
        lines = readTables(lines, BbvaTables).map(::classify),
    )
}

private fun dateOf(word: String): LocalDate? {
    val (day, month, year) = DATE.matchEntire(word)?.destructured ?: return null
    return monthNumber(month)?.let { dateOrNull(2000 + year.toInt(), it, day.toInt()) }
}

private fun datesAfter(lines: List<TextLine>, header: String): List<LocalDate> {
    val start = lines.indexOfFirst { fold(it.text).startsWith(header) }
    if (start < 0) return emptyList()
    return lines.drop(start + 1).take(LINES_AFTER_HEADER)
        .map { line -> line.words.mapNotNull { dateOf(it.text) } }
        .firstOrNull { it.size > 1 }.orEmpty()
}

private fun balance(lines: List<TextLine>, name: String) =
    lines.filter { fold(it.text).startsWith(name) }.map(::totalsOf).firstOrNull { it.isNotEmpty() }
        ?: throw UnreadableStatementException(name)

private fun classify(line: StatementLine): StatementLine = when (line.section) {
    StatementSection.PURCHASES -> {
        val marker = INSTALLMENT.find(line.merchant)
        line.copy(
            merchant = line.merchant.replace(INSTALLMENT, ""),
            installment = marker?.destructured?.let { (number, count) -> "${number.toInt()} de ${count.toInt()}" },
        )
    }
    StatementSection.TAXES -> line.copy(merchant = line.merchant.removeSuffix("$").trim())
    StatementSection.PAYMENTS -> when {
        fold(line.merchant).startsWith("su pago") -> line
        line.merchant.startsWith("CR.RG 5617") -> line.copy(section = StatementSection.TAXES)
        else -> line.copy(section = StatementSection.ADJUSTMENTS)
    }
    else -> line
}

private object BbvaTables : TableFormat {
    override fun dateOf(word: String) = com.ladelpueblo.organizada.domain.statement.dateOf(word)

    // The foot of each page.
    override fun isNoise(line: String) = line.startsWith("banco bbva argentina") || line.startsWith("sobre (")

    override fun isSubtotal(line: String) = line.startsWith("total consumos") || line.startsWith("saldo actual")

    override fun isEnd(line: String) = line.startsWith("legales y avisos")

    override fun sectionOf(title: String) = when {
        title.startsWith("sus pagos y ajustes") -> StatementSection.PAYMENTS
        title.startsWith("consumos") -> StatementSection.PURCHASES
        title.startsWith("impuestos, cargos") -> StatementSection.TAXES
        else -> StatementSection.UNKNOWN
    }
}
