// The replacement only works with fields that own their text, and here the form does.
@file:Suppress("DEPRECATION")

package com.ladelpueblo.organizada.ui.entry

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.io.Serializable
import kotlin.math.abs

private const val MAX_WHOLE_DIGITS = 12

/** An amount being typed. [digits] has no thousands separators, and its decimal mark as it was typed. */
data class Amount(val digits: String = "", val negative: Boolean = false) : Serializable {
    val cents: Long
        get() {
            val whole = digits.takeWhile(Char::isDigit).ifEmpty { "0" }.toLong()
            val decimals = digits.dropWhile(Char::isDigit).drop(1).padEnd(2, '0').toLong()
            return (whole * 100 + decimals) * if (negative) -1 else 1
        }

    /** The sign is never part of the text, so one in [text] was just typed or pasted (M4). */
    fun typed(text: String) = Amount(
        digits = text.fold("", ::append),
        negative = if (text.any { it == '-' || it == '−' }) !negative else negative,
    )

    fun flipped() = copy(negative = !negative)

    companion object {
        fun of(cents: Long): Amount {
            val decimals = abs(cents) % 100
            val whole = (abs(cents) / 100).toString()
            return Amount(if (decimals == 0L) whole else whole + ",%02d".format(decimals), negative = cents < 0)
        }
    }
}

/** Many keyboards have only one of `.` and `,`, so both start the decimals. */
private fun append(digits: String, char: Char): String {
    val mark = digits.indexOfFirst { !it.isDigit() }
    return when {
        char == '.' || char == ',' -> if (mark >= 0) digits else digits.ifEmpty { "0" } + char
        char !in '0'..'9' -> digits
        mark < 0 -> if (digits.length == MAX_WHOLE_DIGITS) digits else (digits + char).trimStart('0').ifEmpty { "0" }
        digits.length - mark <= 2 -> digits + char
        // With a third digit after it, the point was separating thousands: 12.500.
        digits[mark] == '.' && mark + 3 <= MAX_WHOLE_DIGITS ->
            (digits.removeRange(mark, mark + 1) + char).trimStart('0').ifEmpty { "0" }
        else -> digits
    }
}

/** 12500.5 is shown as 12.500,5. */
object ThousandsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val whole = text.text.takeWhile(Char::isDigit).length
        // Position on screen of each cursor position in the text.
        val positions = mutableListOf(0)
        val shown = StringBuilder()
        text.text.forEachIndexed { index, char ->
            if (index in 1 until whole && (whole - index) % 3 == 0) shown.append('.')
            shown.append(if (index == whole) ',' else char)
            positions += shown.length
        }
        return TransformedText(
            AnnotatedString(shown.toString()),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = positions[offset]
                override fun transformedToOriginal(offset: Int) = positions.indexOfFirst { it >= offset }
            },
        )
    }
}
