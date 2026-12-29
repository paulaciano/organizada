package com.ladelpueblo.organizada.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementType
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
private val MONTH_NAME = DateTimeFormatter.ofPattern("LLLL", Locale.forLanguageTag("es-AR"))
private val MONTH = DateTimeFormatter.ofPattern("LLLL uuuu", Locale.forLanguageTag("es-AR"))

fun symbol(currency: Currency) = if (currency == Currency.USD) "US$" else "$"

/** As in `−$ 12.500,50`, whatever the phone's language. Pesos without cents do not show them. */
fun formatMoney(cents: Long, currency: Currency): String {
    val sign = if (cents < 0) "−" else ""
    val whole = (abs(cents) / 100).toString().reversed().chunked(3).joinToString(".").reversed()
    val rest = abs(cents) % 100
    val decimals = if (rest == 0L && currency == Currency.ARS) "" else ",%02d".format(rest)
    return "$sign${symbol(currency)} $whole$decimals"
}

/** Income has a plus sign (M4). */
fun formatAmount(movement: Movement): String {
    val sign = if (movement.type == MovementType.INCOME && movement.cents >= 0) "+" else ""
    return sign + formatMoney(movement.cents, movement.currency)
}

fun formatDate(date: LocalDate): String = date.format(DATE)

/** As in `enero`. */
fun monthName(month: YearMonth): String = month.format(MONTH_NAME)

/** As in `Enero 2027`. */
fun formatMonth(month: YearMonth): String = month.format(MONTH).replaceFirstChar { it.uppercase() }

@Composable
fun dateText(date: LocalDate, today: LocalDate): String = when (date) {
    today -> stringResource(R.string.today)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> formatDate(date)
}
