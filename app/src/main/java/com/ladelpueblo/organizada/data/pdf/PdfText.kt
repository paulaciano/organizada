package com.ladelpueblo.organizada.data.pdf

import android.content.Context
import com.ladelpueblo.organizada.domain.statement.TextLine
import com.ladelpueblo.organizada.domain.statement.Word
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.InputStream
import java.io.StringWriter
import kotlin.math.abs

/** The lines of a PDF, page by page and from top to bottom. */
fun readPdf(context: Context, pdf: InputStream): List<TextLine> {
    PDFBoxResourceLoader.init(context.applicationContext)
    return PDDocument.load(pdf).use { document -> WordCollector().read(document) }
}

private const val SAME_LINE = 2f

private class PlacedWord(val page: Int, val bottom: Float, val word: Word)

private class WordCollector : PDFTextStripper() {
    private val placed = mutableListOf<PlacedWord>()

    init {
        sortByPosition = true
    }

    fun read(document: PDDocument): List<TextLine> {
        writeText(document, StringWriter())
        val lines = mutableListOf<MutableList<PlacedWord>>()
        placed.sortedWith(compareBy({ it.page }, { it.bottom })).forEach { word ->
            val line = lines.lastOrNull()?.takeIf {
                it.first().page == word.page && abs(it.first().bottom - word.bottom) <= SAME_LINE
            }
            if (line != null) line += word else lines += mutableListOf(word)
        }
        return lines.map { line -> TextLine(line.map { it.word }.sortedBy { it.left }) }
    }

    override fun writeString(text: String, positions: List<TextPosition>) {
        val letters = mutableListOf<TextPosition>()
        for (position in positions) {
            if (position.unicode.isBlank()) place(letters) else letters += position
        }
        place(letters)
    }

    private fun place(letters: MutableList<TextPosition>) {
        if (letters.isEmpty()) return
        val last = letters.last()
        val word = Word(letters.joinToString("") { it.unicode }, letters.first().xDirAdj, last.xDirAdj + last.widthDirAdj)
        placed += PlacedWord(currentPageNo, letters.first().yDirAdj, word)
        letters.clear()
    }
}
