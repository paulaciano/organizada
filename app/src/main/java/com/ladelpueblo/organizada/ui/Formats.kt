package com.ladelpueblo.organizada.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")

fun symbol(currency: Currency) = if (currency == Currency.USD) "US$" else "$"

/** As in `−$ 12.500,50`, whatever the phone's language. Pesos without cents do not show them. */
fun formatAmount(movement: Movement): String {
    val sign = when {
        movement.cents < 0 -> "−"
        movement.type == MovementType.INCOME -> "+"
        else -> ""
    }
    val whole = (abs(movement.cents) / 100).toString().reversed().chunked(3).joinToString(".").reversed()
    val cents = abs(movement.cents) % 100
    val decimals = if (cents == 0L && movement.currency == Currency.ARS) "" else ",%02d".format(cents)
    return "$sign${symbol(movement.currency)} $whole$decimals"
}

@Composable
fun dateText(date: LocalDate, today: LocalDate): String = when (date) {
    today -> stringResource(R.string.today)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> date.format(DATE)
}
