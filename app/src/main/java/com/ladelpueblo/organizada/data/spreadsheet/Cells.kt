package com.ladelpueblo.organizada.data.spreadsheet

import java.time.YearMonth

sealed interface CellValue {
    data object Empty : CellValue
    data class Text(val value: String) : CellValue
    data class Number(val value: kotlin.Number) : CellValue
    data class Month(val value: YearMonth) : CellValue

    /** Arguments are separated with `;`: the spreadsheet's Argentine locale uses the comma for decimals. */
    data class Formula(val value: String) : CellValue
}

/** Column letters for a zero-based index: 0 is A, 25 is Z, 26 is AA. */
fun columnLetter(index: Int): String {
    require(index >= 0)
    val last = ('A' + index % 26).toString()
    return if (index < 26) last else columnLetter(index / 26 - 1) + last
}
