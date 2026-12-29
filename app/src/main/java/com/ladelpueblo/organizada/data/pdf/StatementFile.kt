package com.ladelpueblo.organizada.data.pdf

import android.content.Context
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.UnreadableStatementException
import com.ladelpueblo.organizada.domain.statement.readStatement
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate

sealed interface StatementFile {
    data class Read(val statement: Statement) : StatementFile

    /** The PDF asks for a password. */
    data object Protected : StatementFile

    /** Another bank, or something that is not a statement. */
    data object NotSupported : StatementFile

    /** A supported bank, but its statement has changed too much to be understood. */
    data object Unreadable : StatementFile

    data object NotAPdf : StatementFile
}

/** Reads a statement without storing it. Its content never goes into an error or a log (S15). */
fun readStatementFile(context: Context, pdf: InputStream, today: LocalDate): StatementFile = try {
    readStatement(readPdf(context, pdf), today)?.let(StatementFile::Read) ?: StatementFile.NotSupported
} catch (_: InvalidPasswordException) {
    StatementFile.Protected
} catch (_: UnreadableStatementException) {
    StatementFile.Unreadable
} catch (_: IOException) {
    StatementFile.NotAPdf
} catch (_: RuntimeException) {
    // What PdfBox throws with some damaged files.
    StatementFile.NotAPdf
} catch (_: LinkageError) {
    // Encrypted with a certificate, which needs a library the app does not include.
    StatementFile.Protected
}
