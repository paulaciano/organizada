package com.ladelpueblo.organizada.data.google

import com.ladelpueblo.organizada.data.spreadsheet.Variant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SpreadsheetSearchTest {
    @Test
    fun A2_searchesByMarkerIgnoringTheTrash() = assertEquals(
        "appProperties has { key='organizada' and value='finanzas' } and " +
            "appProperties has { key='variante' and value='real' } and trashed=false",
        searchQuery(Kind.SPREADSHEET, Variant.REAL),
    )

    @Test
    fun A3_eachVariantOnlyFindsItsOwnFiles() {
        Kind.entries.forEach { kind ->
            assertNotEquals(searchQuery(kind, Variant.REAL), searchQuery(kind, Variant.DEVELOPMENT))
        }
        assertNotEquals(Variant.REAL.folder, Variant.DEVELOPMENT.folder)
    }
}
