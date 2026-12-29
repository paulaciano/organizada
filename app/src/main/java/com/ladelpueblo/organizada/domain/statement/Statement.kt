package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.fold
import java.time.LocalDate

enum class StatementSection {
    /** Payments of the statement before, which are not movements (S5). */
    PAYMENTS,
    PURCHASES,
    TAXES,
    ADJUSTMENTS,
    UNKNOWN,
}

data class StatementLine(
    val section: StatementSection,
    val date: LocalDate,
    val merchant: String,
    val cents: Long,
    val currency: Currency,
    /** As in `3 de 3`. */
    val installment: String? = null,
    /** The number that identifies the purchase in the statement. */
    val coupon: String? = null,
)

/** A credit card statement, as read from its PDF. */
data class Statement(
    val format: StatementFormat,
    /** As the PDF calls it, for example "Visa Signature". */
    val card: String,
    val closing: LocalDate,
    val due: LocalDate,
    val nextClosing: LocalDate?,
    val nextDue: LocalDate?,
    val previousBalance: Map<Currency, Long>,
    val balance: Map<Currency, Long>,
    val lines: List<StatementLine>,
) {
    val movements = lines.filter { it.section != StatementSection.PAYMENTS }
    val ignored = lines.filter { it.section == StatementSection.PAYMENTS }

    /** What the statement adds up to beyond what was read, in the currencies where it does not match (S4). */
    val differences: Map<Currency, Long> = Currency.entries.associateWith { currency ->
        (balance[currency] ?: 0) - (previousBalance[currency] ?: 0) -
            lines.filter { it.currency == currency }.sumOf { it.cents }
    }.filterValues { it != 0L }

    /** The payment method this statement seems to belong to (S14). */
    fun cardIn(methods: List<PaymentMethod>): PaymentMethod? {
        val candidates = methods.filter {
            it.active && it.kind == PaymentKind.CREDIT && it.statementFormat == format
        }
        val words = fold(card).split(" ")
        return candidates.firstOrNull { method -> fold(method.name).split(" ").first() == words.first() }
            ?: candidates.singleOrNull()
    }
}

/** It looks like a supported statement, but something essential is missing from it. */
class UnreadableStatementException(missing: String) : Exception("The statement has no $missing")

/** The statement in the text of a PDF, or null if its format is not supported. */
fun readStatement(lines: List<TextLine>, today: LocalDate): Statement? = when {
    isBbva(lines) -> readBbva(lines)
    isMercadoPago(lines) -> readMercadoPago(lines, today)
    else -> null
}
