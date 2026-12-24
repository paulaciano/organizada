package com.ladelpueblo.organizada.domain

data class Category(val name: String, val group: CategoryGroup, val active: Boolean = true)

data class PaymentMethod(
    val name: String,
    val kind: PaymentKind,
    val statementFormat: StatementFormat? = null,
    val active: Boolean = true,
)

/** What is assumed when nobody said how a movement was paid (Y5). */
fun List<PaymentMethod>.cash(): String? = find { it.active && it.kind == PaymentKind.CASH }?.name

const val TAXES_CATEGORY = "Impuestos y comisiones"

val defaultCategories: List<Category> = listOf(
    CategoryGroup.INCOME to listOf("Sueldo", "Ingresos extras"),
    CategoryGroup.SAVINGS to listOf(
        "Fondo de emergencia",
        "Compra USD",
        "CEDEARs / Inversiones",
        "Compra crypto",
    ),
    CategoryGroup.FIXED to listOf(
        "Alquiler y servicios",
        "Telecomunicaciones",
        "Auto",
        "Salud",
        "Suscripciones",
        TAXES_CATEGORY,
    ),
    CategoryGroup.VARIABLE to listOf(
        "Supermercado",
        "Movilidad",
        "Mascotas",
        "Hogar y jardín",
        "Comer afuera y delivery",
        "Salidas",
        "Indumentaria y cuidado personal",
        "Educación y libros",
        "Regalos",
        "Familia",
        "Donaciones y activismo",
        "Actividad física",
        "Extras",
    ),
).flatMap { (group, names) -> names.map { Category(it, group) } }

val defaultPaymentMethods: List<PaymentMethod> = listOf(
    PaymentMethod("Efectivo", PaymentKind.CASH),
    PaymentMethod("Mercado Pago", PaymentKind.WALLET),
    PaymentMethod("Transferencia del banco", PaymentKind.TRANSFER),
    PaymentMethod("Transferencia de Ualá", PaymentKind.TRANSFER),
    PaymentMethod("Débito del banco", PaymentKind.DEBIT),
    PaymentMethod("Visa", PaymentKind.CREDIT, StatementFormat.BBVA),
    PaymentMethod("Mastercard", PaymentKind.CREDIT, StatementFormat.BBVA),
    PaymentMethod("Tarjeta de Mercado Pago", PaymentKind.CREDIT, StatementFormat.MERCADO_PAGO),
)
