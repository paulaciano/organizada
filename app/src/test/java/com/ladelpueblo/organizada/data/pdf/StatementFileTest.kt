package com.ladelpueblo.organizada.data.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ladelpueblo.organizada.domain.statement.BBVA_SAMPLE
import com.ladelpueblo.organizada.domain.statement.MERCADO_PAGO_SAMPLE
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.linesOf
import com.ladelpueblo.organizada.domain.statement.placed
import com.ladelpueblo.organizada.domain.statement.readStatement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatementFileTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2027, 1, 15)

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    /** Every page has [LINES_PER_PAGE] lines, so the longer statements take up two. */
    private fun pdf(sample: String, password: String? = null): ByteArray = PDDocument().use { document ->
        sample.trimIndent().lines().filter { it.isNotBlank() }.chunked(LINES_PER_PAGE).forEach { lines ->
            val page = PDPage(PDRectangle.A4).also(document::addPage)
            PDPageContentStream(document, page).use { content ->
                lines.forEachIndexed { i, line ->
                    placed(line).forEach { piece ->
                        content.beginText()
                        // A letter of Courier is 0.6 times as wide as its size.
                        content.setFont(PDType1Font.COURIER, 4 / 0.6f)
                        content.newLineAtOffset(piece.left, 800f - i * 14)
                        content.showText(piece.text)
                        content.endText()
                    }
                }
            }
        }
        password?.let { document.protect(StandardProtectionPolicy("owner", it, AccessPermission())) }
        ByteArrayOutputStream().also(document::save).toByteArray()
    }

    private fun read(pdf: ByteArray) = readStatementFile(context, pdf.inputStream(), today)
    private fun expected(sample: String): Statement = readStatement(linesOf(sample), today)!!

    @Test
    fun pdf_isReadWithItsColumns() {
        assertEquals(StatementFile.Read(expected(BBVA_SAMPLE)), read(pdf(BBVA_SAMPLE)))
        assertEquals(StatementFile.Read(expected(MERCADO_PAGO_SAMPLE)), read(pdf(MERCADO_PAGO_SAMPLE)))
    }

    @Test
    fun pdfWithPassword_isReportedAsProtected() {
        assertEquals(StatementFile.Protected, read(pdf(BBVA_SAMPLE, password = "secret")))
    }

    @Test
    fun pdfThatOpensWithoutAPassword_isReadEvenIfEncrypted() {
        assertEquals(StatementFile.Read(expected(BBVA_SAMPLE)), read(pdf(BBVA_SAMPLE, password = "")))
    }

    @Test
    fun otherFiles_areReported() {
        assertEquals(StatementFile.NotSupported, read(pdf("60:Factura de otra empresa")))
        assertEquals(StatementFile.Unreadable, read(pdf(BBVA_SAMPLE.replace("SALDO ANTERIOR", "OTRA COSA"))))
        assertEquals(StatementFile.NotAPdf, read("no es un PDF".toByteArray()))
        assertEquals(StatementFile.NotAPdf, read(ByteArray(0)))
        // PdfBox opens a damaged file with what is left of it.
        assertEquals(StatementFile.NotSupported, read(pdf(BBVA_SAMPLE).copyOf(300)))
    }

    private companion object {
        const val LINES_PER_PAGE = 30
    }
}
