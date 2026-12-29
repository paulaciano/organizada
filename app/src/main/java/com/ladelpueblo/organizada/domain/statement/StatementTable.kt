package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.fold
import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs

private val AMOUNT = Regex("-?\\d{1,3}(\\.\\d{3})*,\\d{2}")
private val SYMBOL = Regex("-?(US)?\\$")
private val USD_TEXT = Regex("\\bUSD\\s+\\d[\\d.]*,\\d{2}")
private val PERSONAL_NUMBER = Regex("(?<!\\S)\\d{7,}(?!\\S)")
private val SPACES = Regex("\\s+")
private const val COLUMN_MARGIN = 4f

private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** From a name or its abbreviation (S13). */
fun monthNumber(name: String): Int? {
    val start = fold(name).take(3)
    return if (start == "set") 9 else (MONTHS.indexOf(start) + 1).takeIf { it > 0 }
}

fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? =
    try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }

private fun centsOf(amount: String) = amount.filter { it.isDigit() || it == '-' }.toLong()

/** The amounts in pesos and dollars at the end of a line of totals. */
fun totalsOf(line: TextLine): Map<Currency, Long> {
    val amounts = line.words.mapIndexedNotNull { i, word -> amountAt(line.words, i)?.let { word to it } }
    return amounts.map { it.second }.zip(Currency.entries) { cents, currency -> currency to cents }.toMap()
}

/** An amount may have its sign in the symbol before it, as in `-$ 93.300,00`. */
private fun amountAt(words: List<Word>, index: Int): Long? {
    val word = words[index].text
    if (!AMOUNT.matches(word)) return null
    val isNegative = words.getOrNull(index - 1)?.text?.let { SYMBOL.matches(it) && it.startsWith("-") } == true
    return if (isNegative) -centsOf(word) else centsOf(word)
}

/** Where each column of a table is, from its header. */
private class Columns(private val header: TextLine) {
    private fun word(name: String) = header.words.firstOrNull { fold(it.text) == name }

    private val pesos = word("pesos")
    private val dollars = word("dolares")
    val installment = word("cuota")?.left
    val coupon = (word("nro.") ?: word("operacion"))?.left

    /** Amounts are aligned to the right: the column is the one that ends closest (S11). */
    fun currencyOf(amount: Word): Currency {
        if (pesos == null || dollars == null) return Currency.ARS
        return if (abs(amount.right - dollars.right) < abs(amount.right - pesos.right)) Currency.USD else Currency.ARS
    }
}

/** What changes from one format to another in the tables of a statement. */
interface TableFormat {
    fun dateOf(word: String): LocalDate?

    /** Lines that may appear in the middle of a table, or between its title and its header. */
    fun isNoise(line: String): Boolean

    fun isSubtotal(line: String): Boolean

    /** Null if its lines are not part of the balance of this statement. */
    fun sectionOf(title: String): StatementSection?

    fun isEnd(line: String): Boolean
}

/** Reads every table of the statement. All of them have a title, a header with the columns, and a line per operation. */
fun readTables(lines: List<TextLine>, format: TableFormat): List<StatementLine> {
    val result = mutableListOf<StatementLine>()
    var columns: Columns? = null
    var section: StatementSection? = null
    var title: String? = null
    for (line in lines) {
        val text = fold(line.text)
        when {
            format.isEnd(text) -> columns = null
            text.startsWith("fecha descripcion") -> {
                columns = Columns(line)
                // Without a title in between, it is the same table on another page.
                title?.let { section = format.sectionOf(it) }
                title = null
            }
            format.isNoise(text) || format.isSubtotal(text) -> Unit
            else -> {
                val operation = columns?.let { operationOf(line, it, format) }
                if (operation == null) title = text else section?.let { result += operation.copy(section = it) }
            }
        }
    }
    return result.filter { it.cents != 0L }
}

private fun operationOf(line: TextLine, columns: Columns, format: TableFormat): StatementLine? {
    val words = line.words
    val date = format.dateOf(words.first().text) ?: return null
    val cents = amountAt(words, words.lastIndex) ?: return null
    val middle = words.subList(1, words.lastIndex).dropLastWhile { SYMBOL.matches(it.text) }
    fun Word.isPast(column: Float?) = column != null && left >= column - COLUMN_MARGIN
    val coupon = middle.filter { it.isPast(columns.coupon) }
    val installment = middle.filter { it.isPast(columns.installment) && it !in coupon }
    val description = middle.filter { it !in coupon && it !in installment }.joinToString(" ") { it.text }
    return StatementLine(
        section = StatementSection.UNKNOWN,
        date = date,
        merchant = description.replace(USD_TEXT, " ").replace(PERSONAL_NUMBER, " ").replace(SPACES, " ").trim(),
        cents = cents,
        currency = columns.currencyOf(words.last()),
        installment = installment.joinToString(" ") { it.text }.ifEmpty { null },
        coupon = coupon.joinToString(" ") { it.text }.ifEmpty { null },
    )
}
