package com.ladelpueblo.organizada.domain.statement

/** A word of a PDF, with the horizontal space it takes up in the page. */
data class Word(val text: String, val left: Float, val right: Float)

/** The words at the same height of a page, from left to right. */
data class TextLine(val words: List<Word>) {
    val text = words.joinToString(" ") { it.text }
}
