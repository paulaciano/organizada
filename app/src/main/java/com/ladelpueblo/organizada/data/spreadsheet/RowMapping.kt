package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Labeled
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.cash
import com.ladelpueblo.organizada.domain.defaultClass
import com.ladelpueblo.organizada.domain.statement.ImportedStatement
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.enums.EnumEntries

/** A value typed by hand that the app cannot use (Y6). */
class InvalidCellException(val column: String) : Exception("Invalid value in $column")

fun Movement.toCells(): Cells = mapOf(
    "ID" to id,
    "Fecha" to serialDate(date),
    "Mes" to serialDate(month.atDay(1)),
    "Tipo" to type.label,
    "Categoría" to category,
    "Clase" to movementClass.label,
    "Detalle" to detail.ifEmpty { null },
    "Comercio o destinatario" to merchant.ifEmpty { null },
    "Monto" to cents / 100.0,
    "Moneda" to currency.label,
    "Medio de pago" to paymentMethod.ifEmpty { null },
    "Cuota" to installment,
    "Origen" to origin.label,
    "Estado" to status.label,
    "Resumen" to statementId,
    "Clave de importación" to importKey,
    "Creado" to serialDateTime(created),
    "Modificado" to serialDateTime(modified),
)

/** Cells a person can leave blank when adding a row by hand are completed like the entry form would (Y5). */
fun SheetRow.toMovement(
    id: String,
    categories: Map<String, Category>,
    paymentMethods: List<PaymentMethod>,
    now: LocalDateTime,
): Movement {
    val category = text("Categoría")?.let { categories[it] ?: throw InvalidCellException("Categoría") }
    val type = category?.group?.type ?: option("Tipo", MovementType.entries) ?: MovementType.EXPENSE
    // It would be added up as an expense.
    if (category == null && type != MovementType.EXPENSE) throw InvalidCellException("Categoría")
    val date = dateTime("Fecha")?.toLocalDate() ?: throw InvalidCellException("Fecha")
    val created = dateTime("Creado") ?: now
    val origin = option("Origen", Origin.entries) ?: Origin.MANUAL
    val paymentMethod = text("Medio de pago") ?: if (origin == Origin.MANUAL) paymentMethods.cash() else null
    return Movement(
        id = id,
        date = date,
        // Only a statement line can count in another month (M6, M7).
        month = dateTime("Mes")?.takeIf { origin == Origin.STATEMENT }?.let(YearMonth::from) ?: YearMonth.from(date),
        type = type,
        category = category?.name,
        movementClass = option("Clase", MovementClass.entries) ?: defaultClass(category?.group),
        detail = text("Detalle").orEmpty(),
        merchant = text("Comercio o destinatario").orEmpty(),
        cents = cents("Monto"),
        currency = option("Moneda", Currency.entries) ?: Currency.ARS,
        paymentMethod = paymentMethod.orEmpty().also { name ->
            if (name.isNotEmpty() && paymentMethods.none { it.name == name }) throw InvalidCellException("Medio de pago")
        },
        origin = origin,
        status = option("Estado", MovementStatus.entries)
            ?: if (category == null) MovementStatus.TO_REVIEW else MovementStatus.OK,
        created = created,
        modified = dateTime("Modificado") ?: created,
        installment = text("Cuota"),
        statementId = text("Resumen"),
        importKey = text("Clave de importación"),
    )
}

/** What the row lacks to say the same as [movement], so the spreadsheet's formulas count it too (B7). */
fun SheetRow.missingCells(movement: Movement): Cells = movement.toCells().filter { (column, value) ->
    val current = cells[column]
    when (column) {
        "ID", "Tipo" -> current != value
        "Mes" -> (current as? Number)?.toDouble() != (value as Long).toDouble()
        // The formulas do not ignore extra spaces around a name.
        else -> (current == null && value != null) || (current is String && current != value && current.trim() == value)
    }
}

fun Rule.toCells(): Cells = mapOf(
    "Patrón" to pattern,
    "Categoría" to category,
    "Clase" to movementClass?.label,
    "Qué suele ser" to usualDetail.ifEmpty { null },
    "Veces usada" to timesUsed,
    "Última vez" to lastUsed?.let(::serialDate),
)

/** A rule that cannot be understood is not applied (R8). */
fun SheetRow.toRule(categories: Map<String, Category>): Rule {
    val rule = Rule(
        pattern = text("Patrón").orEmpty(),
        category = text("Categoría")?.also { if (it !in categories) throw InvalidCellException("Categoría") },
        movementClass = option("Clase", MovementClass.entries),
        usualDetail = text("Qué suele ser").orEmpty(),
        timesUsed = (cells["Veces usada"] as? Number)?.toInt() ?: 0,
        lastUsed = dateTime("Última vez")?.toLocalDate(),
    )
    if (rule.key.isEmpty()) throw InvalidCellException("Patrón")
    return rule
}

fun ImportedStatement.toCells(): Cells = mapOf(
    "ID" to id,
    "Tarjeta" to card,
    "Cierre" to serialDate(closing),
    "Vencimiento" to serialDate(due),
    "Próximo cierre" to nextClosing?.let(::serialDate),
    "Próximo vencimiento" to nextDue?.let(::serialDate),
    "Total ARS" to centsArs / 100.0,
    "Total USD" to centsUsd / 100.0,
    "Cantidad de movimientos" to lineCount,
    "Importado el" to serialDateTime(importedAt),
    "Nombre del archivo" to fileName.ifEmpty { null },
)

fun SheetRow.toStatement(now: LocalDateTime): ImportedStatement {
    fun required(column: String) = text(column) ?: throw InvalidCellException(column)
    fun date(column: String) = dateTime(column)?.toLocalDate()
    fun total(column: String) = if (cells[column] == null) 0 else cents(column)
    return ImportedStatement(
        id = required("ID"),
        card = required("Tarjeta"),
        closing = date("Cierre") ?: throw InvalidCellException("Cierre"),
        due = date("Vencimiento") ?: throw InvalidCellException("Vencimiento"),
        nextClosing = date("Próximo cierre"),
        nextDue = date("Próximo vencimiento"),
        centsArs = total("Total ARS"),
        centsUsd = total("Total USD"),
        lineCount = (cells["Cantidad de movimientos"] as? Number)?.toInt() ?: 0,
        importedAt = dateTime("Importado el") ?: now,
        fileName = text("Nombre del archivo").orEmpty(),
    )
}

fun SheetRow.toCategory(): Category? {
    val name = text("Nombre") ?: return null
    return Category(name, option("Grupo", CategoryGroup.entries) ?: throw InvalidCellException("Grupo"), text("Activa") != NO)
}

fun SheetRow.toPaymentMethod(): PaymentMethod? {
    val name = text("Nombre") ?: return null
    return PaymentMethod(
        name,
        option("Tipo", PaymentKind.entries) ?: throw InvalidCellException("Tipo"),
        option("Formato de resumen", StatementFormat.entries),
        text("Activo") != NO,
    )
}

/** Something typed as text can arrive as a number, for example a shop called "1810". */
fun SheetRow.text(column: String): String? = when (val value = cells[column]) {
    null -> null
    is Number -> BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    else -> value.toString().trim().ifEmpty { null }
}

private fun <T> SheetRow.option(column: String, options: EnumEntries<T>): T? where T : Enum<T>, T : Labeled {
    val text = text(column) ?: return null
    return options.find { it.label == text } ?: throw InvalidCellException(column)
}

// From 1900 to 2173: anything else is a number typed in a date cell.
private val DATE_SERIALS = 2.0..100_000.0

private fun SheetRow.dateTime(column: String): LocalDateTime? {
    val value = cells[column] ?: return null
    val serial = (value as? Number)?.toDouble()?.takeIf { it in DATE_SERIALS } ?: throw InvalidCellException(column)
    return dateTimeOf(serial)
}

private fun SheetRow.cents(column: String): Long {
    val amount = cells[column] as? Number ?: throw InvalidCellException(column)
    return try {
        BigDecimal(amount.toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    } catch (_: ArithmeticException) {
        throw InvalidCellException(column)
    }
}
