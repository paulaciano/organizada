package com.ladelpueblo.organizada

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

fun movement(id: String) = Movement(
    id = id,
    date = LocalDate.of(2027, 1, 5),
    month = YearMonth.of(2027, 1),
    type = MovementType.EXPENSE,
    category = "Mascotas",
    movementClass = MovementClass.VARIABLE,
    detail = "Comida mascotas",
    merchant = "",
    cents = 520_000,
    currency = Currency.ARS,
    paymentMethod = "Efectivo",
    origin = Origin.MANUAL,
    status = MovementStatus.OK,
    created = LocalDateTime.of(2027, 1, 5, 12, 30, 15),
    modified = LocalDateTime.of(2027, 1, 5, 12, 30, 15),
)
