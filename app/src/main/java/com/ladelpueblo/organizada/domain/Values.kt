package com.ladelpueblo.organizada.domain

/** A value with a fixed set of options. [label] is the text the user reads in the app and the spreadsheet. */
interface Labeled {
    val label: String
}

enum class MovementType(override val label: String) : Labeled {
    EXPENSE("Gasto"),
    INCOME("Ingreso"),
    SAVINGS("Ahorro"),
}

enum class MovementClass(override val label: String) : Labeled {
    FIXED("Fijo"),
    VARIABLE("Variable"),
    ONE_OFF("Puntual"),
    INSTALLMENT("Cuota"),
}

enum class CategoryGroup(override val label: String, val type: MovementType) : Labeled {
    INCOME("Ingresos", MovementType.INCOME),
    SAVINGS("Ahorro", MovementType.SAVINGS),
    FIXED("Fijos", MovementType.EXPENSE),
    VARIABLE("Variables", MovementType.EXPENSE),
}

/** What is proposed when no rule says otherwise (M15). */
fun defaultClass(group: CategoryGroup?): MovementClass =
    if (group == CategoryGroup.FIXED) MovementClass.FIXED else MovementClass.VARIABLE

enum class Currency(override val label: String) : Labeled {
    ARS("ARS"),
    USD("USD"),
}

enum class Origin(override val label: String) : Labeled {
    MANUAL("Manual"),
    STATEMENT("Resumen"),
}

enum class MovementStatus(override val label: String) : Labeled {
    OK("OK"),
    TO_REVIEW("A revisar"),
}

enum class PaymentKind(override val label: String) : Labeled {
    CASH("Efectivo"),
    TRANSFER("Transferencia"),
    QR("QR"),
    DEBIT("Débito"),
    WALLET("Billetera"),
    CREDIT("Crédito"),
}

enum class StatementFormat(override val label: String) : Labeled {
    BBVA("BBVA"),
    MERCADO_PAGO("Mercado Pago"),
}
