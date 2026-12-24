package com.ladelpueblo.organizada.domain

import java.io.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

data class Movement(
    val id: String,
    val date: LocalDate,
    /** The month it counts in, which for card statements is not the month of [date] (M6, M7). */
    val month: YearMonth,
    val type: MovementType,
    val category: String?,
    val movementClass: MovementClass,
    val detail: String,
    val merchant: String,
    /** Negative for refunds (M4). */
    val cents: Long,
    val currency: Currency,
    val paymentMethod: String,
    val origin: Origin,
    val status: MovementStatus,
    val created: LocalDateTime,
    val modified: LocalDateTime,
    val installment: String? = null,
    val statementId: String? = null,
    val importKey: String? = null,
) : Serializable
