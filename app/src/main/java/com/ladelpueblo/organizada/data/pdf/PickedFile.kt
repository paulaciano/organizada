package com.ladelpueblo.organizada.data.pdf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PickedFile(val name: String, val content: StatementFile)

/** @throws Exception if the app that has the file does not hand it over. */
suspend fun readPickedFile(context: Context, uri: Uri, today: LocalDate): PickedFile = withContext(Dispatchers.IO) {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    val pdf = context.contentResolver.openInputStream(uri) ?: throw IOException("The file cannot be opened")
    PickedFile(name.orEmpty(), pdf.use { readStatementFile(context, it, today) })
}
