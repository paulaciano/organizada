package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.CategoryGroup
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Labeled
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.StatementFormat

enum class ColumnFormat { TEXT, INTEGER, AMOUNT, DATE, MONTH, DATE_TIME }

sealed interface Options {
    data class Fixed(val values: List<String>) : Options

    /** The options are the names listed in the first column of another tab. */
    data class NamesFrom(val tab: String) : Options
}

data class Column(
    val name: String,
    val format: ColumnFormat = ColumnFormat.TEXT,
    val options: Options? = null,
    val note: String? = null,
)

/** A tab with a header row and one row per record. The first column is the key. */
data class DataTab(
    val name: String,
    val columns: List<Column>,
    val rows: List<List<CellValue>> = emptyList(),
    val warnsOnEdit: Boolean = true,
    /** Rows the tab starts with, header included. */
    val capacity: Int = 1_000,
) {
    /** An absolute reference to a whole column, for example `Movimientos!$I:$I`. */
    fun columnReference(column: String): String {
        val index = columns.indexOfFirst { it.name == column }
        require(index >= 0) { "No column $column in $name" }
        val letter = columnLetter(index)
        return "$name!$$letter:$$letter"
    }
}

const val YES = "Sí"
const val NO = "No"

internal const val CATEGORIES = "Categorías"
private const val PAYMENT_METHODS = "Medios de pago"

private fun options(values: List<Labeled>) = Options.Fixed(values.map { it.label })
private val yesOrNo = Options.Fixed(listOf(YES, NO))
private fun yesOrNo(value: Boolean) = CellValue.Text(if (value) YES else NO)

val movementsTab = DataTab(
    name = "Movimientos",
    columns = listOf(
        Column("ID"),
        Column("Fecha", ColumnFormat.DATE),
        Column("Mes", ColumnFormat.MONTH),
        Column("Tipo", options = options(MovementType.entries)),
        Column("Categoría", options = Options.NamesFrom(CATEGORIES)),
        Column("Clase", options = options(MovementClass.entries)),
        Column("Detalle"),
        Column("Comercio o destinatario"),
        Column("Monto", ColumnFormat.AMOUNT),
        Column("Moneda", options = options(Currency.entries)),
        Column("Medio de pago", options = Options.NamesFrom(PAYMENT_METHODS)),
        Column("Cuota"),
        Column("Origen", options = options(Origin.entries)),
        Column("Estado", options = options(MovementStatus.entries)),
        Column("Resumen"),
        Column("Clave de importación"),
        Column("Creado", ColumnFormat.DATE_TIME),
        Column("Modificado", ColumnFormat.DATE_TIME),
    ),
    capacity = 5_000,
)

val rulesTab = DataTab(
    name = "Reglas",
    columns = listOf(
        Column("Patrón", note = "El comercio o la persona, como aparece en el resumen o como lo escribís. Por ejemplo: libreria."),
        Column(
            "Categoría",
            options = Options.NamesFrom(CATEGORIES),
            note = "La categoría que se asigna. Si la dejás vacía, el movimiento va a A revisar.",
        ),
        Column("Clase", options = options(MovementClass.entries), note = "Fijo, Variable, Puntual o Cuota."),
        Column("Qué suele ser", note = "Opcional. Se propone como detalle del movimiento."),
        Column("Veces usada", ColumnFormat.INTEGER, note = "La completa la app."),
        Column("Última vez", ColumnFormat.DATE, note = "La completa la app."),
    ),
    warnsOnEdit = false,
)

val statementsTab = DataTab(
    name = "Resúmenes",
    columns = listOf(
        Column("ID"),
        Column("Tarjeta", options = Options.NamesFrom(PAYMENT_METHODS)),
        Column("Cierre", ColumnFormat.DATE),
        Column("Vencimiento", ColumnFormat.DATE),
        Column("Próximo cierre", ColumnFormat.DATE),
        Column("Próximo vencimiento", ColumnFormat.DATE),
        Column("Total ARS", ColumnFormat.AMOUNT),
        Column("Total USD", ColumnFormat.AMOUNT),
        Column("Cantidad de movimientos", ColumnFormat.INTEGER),
        Column("Importado el", ColumnFormat.DATE_TIME),
        Column("Nombre del archivo"),
    ),
)

fun categoriesTab(categories: List<Category>) = DataTab(
    name = CATEGORIES,
    columns = listOf(
        Column("Nombre"),
        Column("Grupo", options = options(CategoryGroup.entries)),
        Column("Orden", ColumnFormat.INTEGER),
        Column("Activa", options = yesOrNo),
    ),
    rows = categories.mapIndexed { index, category ->
        listOf(
            CellValue.Text(category.name),
            CellValue.Text(category.group.label),
            CellValue.Number(index + 1),
            yesOrNo(category.active),
        )
    },
)

fun paymentMethodsTab(methods: List<PaymentMethod>) = DataTab(
    name = PAYMENT_METHODS,
    columns = listOf(
        Column("Nombre"),
        Column("Tipo", options = options(PaymentKind.entries)),
        Column("Formato de resumen", options = options(StatementFormat.entries)),
        Column("Activo", options = yesOrNo),
    ),
    rows = methods.map { method ->
        listOf(
            CellValue.Text(method.name),
            CellValue.Text(method.kind.label),
            method.statementFormat?.let { CellValue.Text(it.label) } ?: CellValue.Empty,
            yesOrNo(method.active),
        )
    },
)
