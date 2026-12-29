package com.ladelpueblo.organizada.sync

import android.content.Intent
import com.ladelpueblo.organizada.asRead
import com.ladelpueblo.organizada.data.google.Authorization
import com.ladelpueblo.organizada.data.google.ConsentScreen
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleApiException
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.RuleRow
import com.ladelpueblo.organizada.data.local.Session
import com.ladelpueblo.organizada.data.local.SyncProblem
import com.ladelpueblo.organizada.data.local.SyncStatus
import com.ladelpueblo.organizada.data.local.openLocalDatabase
import com.ladelpueblo.organizada.data.spreadsheet.BudgetCell
import com.ladelpueblo.organizada.data.spreadsheet.BudgetChanges
import com.ladelpueblo.organizada.data.spreadsheet.CellValue
import com.ladelpueblo.organizada.data.spreadsheet.Cells
import com.ladelpueblo.organizada.data.spreadsheet.DataTab
import com.ladelpueblo.organizada.data.spreadsheet.RowChange
import com.ladelpueblo.organizada.data.spreadsheet.SheetTab
import com.ladelpueblo.organizada.data.spreadsheet.SheetTables
import com.ladelpueblo.organizada.data.spreadsheet.TabChanges
import com.ladelpueblo.organizada.data.spreadsheet.budgetTab
import com.ladelpueblo.organizada.data.spreadsheet.categoriesTab
import com.ladelpueblo.organizada.data.spreadsheet.movementsTab
import com.ladelpueblo.organizada.data.spreadsheet.paymentMethodsTab
import com.ladelpueblo.organizada.data.spreadsheet.rulesTab
import com.ladelpueblo.organizada.data.spreadsheet.serialDate
import com.ladelpueblo.organizada.data.spreadsheet.sheetTab
import com.ladelpueblo.organizada.data.spreadsheet.statementsTab
import com.ladelpueblo.organizada.data.spreadsheet.toCells
import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.StatementFormat
import com.ladelpueblo.organizada.domain.budgetKey
import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import com.ladelpueblo.organizada.domain.statement.ImportContext
import com.ladelpueblo.organizada.domain.statement.ImportedStatement
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.domain.statement.StatementLine
import com.ladelpueblo.organizada.domain.statement.StatementSection
import com.ladelpueblo.organizada.movement
import com.ladelpueblo.organizada.with
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private val SESSION = Session("persona@example.com", "planilla")
private val JANUARY = YearMonth.of(2027, 1)
private val NOW = LocalDateTime.of(2027, 1, 20, 10, 0)

@RunWith(RobolectricTestRunner::class)
class SynchronizerTest {
    private val database = openLocalDatabase(RuntimeEnvironment.getApplication())
    private val sheets = FakeSheets()
    private val access = FakeAccess()
    private var ids = 0
    private val synchronizer = Synchronizer(access, sheets, database, now = { NOW }, newId = { "nuevo-${++ids}" })

    @After
    fun tearDown() = database.close()

    @Test
    fun Y2_waitingChanges_areUploaded() = test {
        sheets.add(movement("corregido"), movement("borrado"), movement("intacto"))
        sync()
        save(movement("corregido").copy(cents = 5_200_000))
        database.movements().delete("borrado")
        save(movement("agregado").copy(cents = -1_500_050, detail = "", merchant = "=1+1"))
        assertEquals(SyncResult.DONE, sync())

        assertEquals(listOf("corregido", "intacto", "agregado"), sheets.ids())
        assertEquals(52_000.0, sheets.row("corregido")["Monto"])
        assertEquals(-15_000.5, sheets.row("agregado")["Monto"])
        assertEquals("=1+1", sheets.row("agregado")["Comercio o destinatario"])
        assertEquals(0, database.movements().pendingCount().first())
        assertEquals(setOf("corregido", "intacto", "agregado"), localIds())
    }

    @Test
    fun Y3_sortingAndMovingColumnsByHand_neverChangesAnotherRow() = test {
        sheets.add(movement("a"), movement("b"), movement("c"))
        sync()
        sheets.movements.reverse()
        sheets.header.reverse()
        sheets.header.add(0, "Mis notas")
        sheets.row("b")["Mis notas"] = "no tocar"
        save(movement("b").copy(cents = 100))
        sync()
        assertEquals(listOf("c", "b", "a"), sheets.ids())
        assertEquals(listOf(5_200.0, 1.0, 5_200.0), sheets.movements.map { it["Monto"] })
        assertEquals("no tocar", sheets.row("b")["Mis notas"])
    }

    @Test
    fun Y3_rowsMovedBetweenReadingAndWriting_neverChangeAnotherRow() = test {
        sheets.add(movement("a"), movement("b"), movement("c"))
        sync()
        database.movements().delete("a")
        save(movement("b").copy(cents = 100))
        sheets.afterRead = {
            sheets.afterRead = {}
            sheets.movements.reverse()
            sheets.movements.add(0, movement("d").toCells().toMutableMap())
        }
        sync()
        assertEquals(listOf("d", "c", "b"), sheets.ids())
        assertEquals(listOf(5_200.0, 5_200.0, 1.0), sheets.movements.map { it["Monto"] })
        assertEquals(setOf("b", "c", "d"), localIds())
    }

    @Test
    fun Y3_spreadsheetThatKeepsChanging_isLeftForLater() = test {
        sheets.add(movement("a"), movement("b"))
        sync()
        database.movements().delete("a")
        sheets.writes = 0
        sheets.afterRead = { sheets.movements.reverse() }
        assertEquals(SyncResult.TRY_LATER, sync())
        assertEquals(0, sheets.writes)
        assertEquals(1, database.movements().pendingCount().first())
    }

    @Test
    fun Y4_withoutAWaitingChange_theSpreadsheetWins() = test {
        sheets.add(movement("corregido"), movement("borrado"))
        sync()
        sheets.row("corregido")["Monto"] = 10
        sheets.movements.removeIf { it["ID"] == "borrado" }
        sync()
        assertEquals(listOf("corregido" to 1_000L), local().map { it.id to it.cents })
    }

    @Test
    fun Y4_withAWaitingChange_theAppWins() = test {
        sheets.add(movement("a"))
        sync()
        sheets.row("a")["Monto"] = 10
        save(movement("a").copy(cents = 2_000))
        sync()
        assertEquals(20.0, sheets.row("a")["Monto"])
        assertEquals(2_000L, local().single().cents)
    }

    @Test
    fun Y4_changesMadeDuringTheSync_areKeptAndWait() = test {
        sheets.add(movement("a"), movement("b"))
        save(movement("a").copy(cents = 1_000))
        sheets.afterWrite = {
            save(movement("a").copy(cents = 2_000))
            save(movement("nuevo"))
            database.movements().delete("b")
        }
        sync()
        assertEquals(mapOf("a" to 2_000L, "nuevo" to 520_000L), local().associate { it.id to it.cents })
        assertEquals(3, database.movements().pendingCount().first())

        sheets.afterWrite = {}
        sync()
        assertEquals(listOf("a", "nuevo"), sheets.ids())
        assertEquals(20.0, sheets.row("a")["Monto"])
    }

    @Test
    fun Y5_rowAddedByHand_isCompleted() = test {
        sheets.movements += mutableMapOf(
            "Fecha" to serialDate(LocalDate.of(2027, 1, 8)),
            "Categoría" to "Sueldo",
            "Monto" to 1_850_000,
        )
        sync()
        val added = local().single()
        assertEquals("nuevo-1", added.id)
        assertEquals(YearMonth.of(2027, 1), added.month)
        assertEquals(MovementType.INCOME, added.type)
        assertEquals(185_000_000L, added.cents)
        assertEquals(NOW, added.created)

        val row = sheets.movements.single()
        assertEquals(serialDate(LocalDate.of(2027, 1, 1)), row["Mes"])
        assertEquals(listOf("nuevo-1", "Ingreso", "Variable", "ARS", "Efectivo", "Manual", "OK"),
            listOf("ID", "Tipo", "Clase", "Moneda", "Medio de pago", "Origen", "Estado").map(row::get))
        sheets.writes = 0
        sync()
        assertEquals("a complete row is not written again", 0, sheets.writes)
    }

    @Test
    fun Y5_rowWithOnlyDateAndAmount_isAnExpenseToReview() = test {
        sheets.movements += mutableMapOf("Fecha" to serialDate(LocalDate.of(2027, 1, 8)), "Monto" to 1_000)
        sync()
        val added = local().single()
        assertEquals(MovementType.EXPENSE to null, added.type to added.category)
        assertEquals(MovementStatus.TO_REVIEW, added.status)
        assertEquals("Gasto", sheets.movements.single()["Tipo"])
        assertEquals(0, status()?.invalidRows)
    }

    @Test
    fun Y6_incomeOrSavingsWithoutACategory_isReported() = test {
        listOf("Ingreso", "Ahorro").forEach { type ->
            sheets.movements += mutableMapOf("Fecha" to serialDate(LocalDate.of(2027, 1, 8)), "Tipo" to type, "Monto" to 1_000)
        }
        sync()
        assertEquals(emptySet<String>(), localIds())
        assertEquals(SyncStatus(invalidRows = 2, detail = "Movimientos, fila 2: falta Categoría\nMovimientos, fila 3: falta Categoría"), status())
    }

    @Test
    fun B7_extraSpaces_areRemovedSoTheFormulasCountTheRow() = test {
        sheets.add(movement("a"))
        sheets.row("a") += mapOf("Categoría" to "Mascotas ", "Moneda" to " ARS")
        sync()
        assertEquals(listOf("Mascotas", "ARS"), listOf("Categoría", "Moneda").map(sheets.row("a")::get))
    }

    @Test
    fun Y5_rowCopiedByHand_isAnotherMovement() = test {
        sheets.add(movement("a"), movement("a"))
        sync()
        assertEquals(listOf("a", "nuevo-1"), sheets.ids())
        assertEquals(setOf("a", "nuevo-1"), localIds())
    }

    @Test
    fun M2_categoryChangedByHand_correctsTheType() = test {
        sheets.add(movement("a"))
        sheets.row("a")["Categoría"] = "Compra USD"
        sync()
        assertEquals(MovementType.SAVINGS, local().single().type)
        assertEquals("Ahorro", sheets.row("a")["Tipo"])
    }

    @Test
    fun M6_dateChangedByHand_movesTheMonth() = test {
        sheets.add(movement("a"))
        sync()
        sheets.row("a")["Fecha"] = serialDate(LocalDate.of(2027, 2, 5))
        sync()
        assertEquals(YearMonth.of(2027, 2), local().single().month)
        assertEquals(serialDate(LocalDate.of(2027, 2, 1)), sheets.row("a")["Mes"])
    }

    @Test
    fun M3_classIsIndependentOfTheGroup() = test {
        sheets.add(movement("a").copy(category = "Salud", movementClass = MovementClass.ONE_OFF))
        sync()
        assertEquals(MovementClass.ONE_OFF, local().single().movementClass)
    }

    @Test
    fun M7_statementLine_keepsTheMonthItIsPaidIn() = test {
        sheets.add(movement("a").copy(month = YearMonth.of(2027, 2), origin = Origin.STATEMENT))
        sync()
        assertEquals(YearMonth.of(2027, 2), local().single().month)
    }

    @Test
    fun M8_withoutCategory_isToReview() = test {
        sheets.add(movement("a"))
        sheets.row("a") -= listOf("Categoría", "Estado")
        sync()
        assertEquals(MovementStatus.TO_REVIEW, local().single().status)
    }

    @Test
    fun M15_withoutClass_itComesFromTheGroup() = test {
        sheets.add(movement("fijo").copy(category = "Salud"), movement("variable"))
        sheets.movements.forEach { it -= "Clase" }
        sync()
        val classes = local().associate { it.id to it.movementClass }
        assertEquals(mapOf("fijo" to MovementClass.FIXED, "variable" to MovementClass.VARIABLE), classes)
    }

    @Test
    fun Y6_invalidValues_areReportedAndLeftAlone() = test {
        val wrong = listOf<Pair<String, Any>>(
            "Categoría" to "No existe",
            "Medio de pago" to "Trueque",
            "Monto" to "mil",
            "Fecha" to "ayer",
            "Fecha" to 20_270_105,
            "Moneda" to "EUR",
        )
        sheets.add(movement("bien"))
        wrong.forEachIndexed { index, (column, value) ->
            sheets.add(movement("mal-$index"))
            sheets.row("mal-$index")[column] = value
        }
        val before = sheets.movements.map { it.toMap() }
        sync()
        assertEquals(setOf("bien"), localIds())
        val reported = listOf(
            "Movimientos, fila 3: Categoría “No existe”",
            "Movimientos, fila 4: Medio de pago “Trueque”",
            "Movimientos, fila 5: Monto “mil”",
            "Movimientos, fila 6: Fecha “ayer”",
            "Movimientos, fila 7: Fecha “20270105”",
            "Movimientos, fila 8: Moneda “EUR”",
        )
        assertEquals(reported, status()?.invalidRowList)
        assertEquals(before, sheets.movements.map { it.toMap() })
    }

    @Test
    fun Y6_longInvalidValue_takesUpASingleLine() = test {
        sheets.add(movement("mal"))
        sheets.row("mal")["Categoría"] = "No\nexiste " + "x".repeat(100)
        sync()
        assertEquals(listOf("Movimientos, fila 2: Categoría “No existe ${"x".repeat(30)}”"), status()?.invalidRowList)
    }

    @Test
    fun Y6_valueThatStopsBeingValid_keepsTheLastGoodVersion() = test {
        sheets.add(movement("a"), movement("b"))
        sync()
        sheets.row("a")["Categoría"] = "Mascota"
        sync()
        assertEquals(setOf("a", "b"), localIds())
        assertEquals("Mascotas", local().first { it.id == "a" }.category)
        assertEquals(1, status()?.invalidRows)

        sheets.movements.removeAt(0)
        sync()
        assertEquals("deleted by hand", setOf("b"), localIds())
    }

    @Test
    fun allFields_surviveTheRoundTrip() = test {
        val original = movement("a").copy(
            currency = Currency.USD,
            cents = 1_199,
            merchant = "Streaming Ejemplo",
            installment = "3 de 3",
            statementId = "visa",
            importKey = "clave",
        )
        save(original)
        sync()
        database.session().deleteEverything()
        database.session().save(SESSION)
        sync()
        assertEquals(listOf(original), local())
    }

    @Test
    fun Y7_listsAreRead_inTheirOrder() = test {
        sync()
        assertEquals(defaultCategories, database.sync().categories().first().map { it.category })
        assertTrue(database.sync().categories().first().all { it.hasBudgetRow })
        assertEquals(defaultPaymentMethods, database.sync().paymentMethods().first().map { it.method })
    }

    @Test
    fun Y9_uploadWhoseAnswerWasLost_isNotDuplicated() = test {
        save(movement("a"))
        sheets.afterWrite = { throw IOException() }
        assertEquals(SyncResult.TRY_LATER, sync())
        assertEquals(1, database.movements().pendingCount().first())

        sheets.afterWrite = {}
        assertEquals(SyncResult.DONE, sync())
        assertEquals(listOf("a"), sheets.ids())
        assertEquals(0, database.movements().pendingCount().first())
    }

    @Test
    fun Y9_syncsAtTheSameTime_doNotDuplicate() = test {
        save(movement("a"))
        listOf(async { sync() }, async { sync() }).awaitAll()
        assertEquals(listOf("a"), sheets.ids())
    }

    @Test
    fun Y1_withoutConnection_changesWait() = test {
        save(movement("a"))
        access.authorize = { throw IOException() }
        assertEquals(SyncResult.TRY_LATER, sync())
        access.authorize = { throw GoogleApiException(503) }
        assertEquals(SyncResult.TRY_LATER, sync())
        assertEquals(1, database.movements().pendingCount().first())
        assertNull(status())
    }

    @Test
    fun A9_spreadsheetInTheTrash_isReportedAndNothingIsLost() = test {
        sheets.add(movement("a"))
        sync()
        save(movement("b"))
        sheets.exists = false
        sync()
        assertEquals(SyncProblem.SPREADSHEET_MISSING, status()?.problem)
        assertEquals(setOf("a", "b"), localIds())

        sheets.exists = true
        sync()
        assertNull(status()?.problem)
        assertEquals(listOf("a", "b"), sheets.ids())
    }

    @Test
    fun A7_accessLost_isReported() = test {
        access.authorize = { Authorization.ConsentNeeded(object : ConsentScreen {}) }
        sync()
        assertEquals(SyncProblem.ACCESS_LOST, status()?.problem)
        assertEquals(listOf(SESSION.email), access.asked)
    }

    @Test
    fun rejectedToken_isDiscardedAndRequestedOnce() = test {
        sheets.add(movement("a"))
        sheets.acceptedToken = "new"
        access.authorize = { Authorization.Granted(if (access.discarded.isEmpty()) "old" else "new") }
        sync()
        assertEquals(setOf("a"), localIds())

        sheets.acceptedToken = "none"
        sync()
        assertEquals(SyncProblem.ACCESS_LOST, status()?.problem)
    }

    @Test
    fun removedColumn_isReportedWithoutWriting() = test {
        sheets.add(movement("a"))
        sheets.header.remove("Monto")
        save(movement("b"))
        sync()
        assertEquals(SyncStatus(SyncProblem.SPREADSHEET_CHANGED, "Movimientos, Monto"), status())
        assertEquals(0, sheets.writes)
    }

    @Test
    fun Y8_signingOutDuringASync_leavesNothing() = test {
        sheets.add(movement("a"))
        save(movement("b"))
        sheets.afterWrite = { database.session().deleteEverything() }
        sync()
        assertTrue(local().isEmpty())
        assertNull(status())
        assertTrue(database.sync().categories().first().isEmpty())
    }

    @Test
    fun R8_rulesTypedByHand_areRead() = test {
        sheets.rules += mutableMapOf("Patrón" to "Súper del barrio", "Categoría" to "Supermercado", "Clase" to "Variable")
        sheets.rules += mutableMapOf("Patrón" to "transferencia", "Qué suele ser" to "Preguntar")
        sync()
        val expected = setOf(
            Rule("Súper del barrio", "Supermercado", MovementClass.VARIABLE),
            Rule("transferencia", null, null, "Preguntar"),
        )
        assertEquals(expected, rules())
        assertEquals("nothing to complete", 0, sheets.writes)

        sheets.rules.removeAt(0)
        sync()
        assertEquals(setOf("transferencia"), rules().map { it.pattern }.toSet())
    }

    @Test
    fun R8_rulesWithUnknownValues_areReportedAndNotApplied() = test {
        sheets.rules += mutableMapOf("Patrón" to "uno", "Categoría" to "No existe")
        sheets.rules += mutableMapOf("Patrón" to "dos", "Clase" to "Raro")
        sheets.rules += mutableMapOf("Patrón" to "1810", "Categoría" to "Salidas")
        sync()
        assertEquals(emptySet<Rule>(), rules())
        assertEquals(3, status()?.invalidRows)
        assertEquals("Reglas, fila 2: Categoría “No existe”", status()?.invalidRowList?.first())
    }

    @Test
    fun R9_savedRule_updatesTheRowWithTheSamePattern() = test {
        sheets.rules += mutableMapOf("Patrón" to "SÚPER  del barrio", "Categoría" to "Extras")
        sheets.rules += mutableMapOf("Patrón" to "super del barrio", "Categoría" to "Regalos")
        sync()
        assertEquals("the first row counts", listOf("Extras"), rules().map { it.category })

        val day = LocalDate.of(2027, 1, 5)
        val changed = Rule("súper del barrio", "Supermercado", MovementClass.VARIABLE).usedOn(day)
        val created = Rule("Comida mascotas", "Mascotas", MovementClass.VARIABLE)
        database.movements().save(MovementRow(movement("a")), listOf(RuleRow(changed)))
        database.movements().save(MovementRow(movement("b")), listOf(RuleRow(created)))
        assertEquals("only movements are counted", 2, database.movements().pendingCount().first())
        sync()
        assertEquals(listOf("Supermercado", "Regalos", "Mascotas"), sheets.rules.map { it["Categoría"] })
        assertEquals(1, sheets.rules[0]["Veces usada"])
        assertEquals(serialDate(day), sheets.rules[0]["Última vez"])
        assertEquals("in the same batch as the movements", 1, sheets.writes)
        assertEquals(setOf(changed, created), rules())
        assertTrue(database.movements().pendingChanges().isEmpty())
    }

    @Test
    fun Y4_ruleSavedDuringTheSync_isKept() = test {
        sheets.rules += mutableMapOf("Patrón" to "mate", "Categoría" to "Extras")
        save(movement("a"))
        val changed = Rule("mate", "Regalos", MovementClass.VARIABLE)
        sheets.afterWrite = { database.movements().save(MovementRow(movement("b")), listOf(RuleRow(changed))) }
        sync()
        assertEquals(setOf(changed), rules())
    }

    @Test
    fun B3_budgetsGoBothWays() = test {
        sheets.type("Auto", JANUARY, 1_000)
        sync()
        assertEquals(100_000L, budget("Auto", JANUARY))
        assertNull("the default one is not stored", budget("Auto", JANUARY.plusMonths(1)))

        database.budgets().save(Budget(JANUARY, "Auto", 250_050))
        assertEquals(1, database.movements().pendingCount().first())
        sync()
        assertEquals(2_500.5, sheets.budgetCell("Auto", JANUARY).value)
        assertEquals(250_050L, budget("Auto", JANUARY))
        assertEquals(0, database.movements().pendingCount().first())

        database.budgets().save(Budget(JANUARY.plusMonths(1), "Auto", 100))
        sync()
        database.budgets().reset(JANUARY.plusMonths(1), "Auto")
        sync()
        assertTrue(sheets.budgetCell("Auto", JANUARY.plusMonths(1)).hasDefaultBudget)
        assertNull(budget("Auto", JANUARY.plusMonths(1)))
    }

    @Test
    fun B3_categoriesWithoutARowInPresupuesto_areMarked() = test {
        val row = checkNotNull(sheets.budget.rowOf("Auto"))
        sheets.budget = sheets.budget.with(row, 0, BudgetCell("Otra", "Otra"))
        sync()
        assertEquals(listOf("Auto"), database.sync().categories().first().filter { !it.hasBudgetRow }.map { it.category.name })
    }

    @Test
    fun B10_budgetChangedDuringTheSync_isKept() = test {
        database.budgets().save(Budget(JANUARY, "Auto", 100))
        sheets.afterWrite = {
            sheets.afterWrite = {}
            database.budgets().save(Budget(JANUARY, "Auto", 200))
            database.budgets().save(Budget(JANUARY, "Salidas", 300))
        }
        sync()
        assertEquals(listOf(200L, 300L), listOf(budget("Auto", JANUARY), budget("Salidas", JANUARY)))
        assertEquals(2, database.movements().pendingCount().first())
    }

    @Test
    fun Y6_invalidBudget_isReportedAndTheLastGoodOneIsKept() = test {
        sheets.type("Auto", JANUARY, 1_000)
        sync()
        sheets.type("Auto", JANUARY, "mucho")
        sync()
        assertEquals(1, status()?.invalidRows)
        assertEquals(100_000L, budget("Auto", JANUARY))
    }

    private val visa = ImportedStatement(
        "Visa 2026-12-30", "Visa", LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 8), LocalDate.of(2027, 1, 28), null,
        centsArs = 15_100_050, centsUsd = 1_000, lineCount = 1, importedAt = NOW, fileName = "=resumen.pdf",
    )

    private suspend fun statements() = database.movements().statements().first().map { it.statement }

    @Test
    fun Y2_importedStatement_isUploadedOnceWithItsMovements() = test {
        val line = StatementLine(StatementSection.PURCHASES, LocalDate.of(2026, 12, 5), "Librería Sur", 100, Currency.ARS)
        val statement = Statement(
            StatementFormat.BBVA, "Visa", visa.closing, visa.due, null, null, emptyMap(), mapOf(Currency.ARS to 100L), listOf(line),
        )
        val import = StatementImport(statement, "Visa", "resumen.pdf", ImportContext(), emptyMap(), NOW) { "linea" }
        database.movements().save(import, emptyList())
        assertEquals("only movements are counted", 1, database.movements().pendingCount().first())
        sync()
        sync()
        assertEquals(listOf("linea"), sheets.ids())
        assertEquals(listOf<Any?>("Visa 2026-12-30", "Visa", 1.0), sheets.statements.single().let { listOf(it["ID"], it["Tarjeta"], it["Total ARS"]) })
        assertEquals(listOf(import.record), statements())
        assertEquals(emptyList<Any>(), database.movements().pendingChanges())
    }

    @Test
    fun Y7_statementsOfTheSpreadsheet_areReadAndForgottenIfDeleted() = test {
        sheets.statements += visa.toCells().toMutableMap()
        sync()
        assertEquals(listOf(visa), statements())
        sheets.statements.clear()
        sync()
        assertEquals(emptyList<Any>(), statements())
    }

    @Test
    fun Y6_statementWithoutItsClosing_isReported() = test {
        sheets.statements += visa.toCells().toMutableMap().apply { this["Cierre"] = null }
        sync()
        assertEquals(listOf("Resúmenes, fila 2: falta Cierre"), status()?.invalidRowList)
    }

    @Test
    fun Y3_budgetTabThatChangesBetweenReadingAndWriting_isReadAgain() = test {
        sync()
        database.budgets().save(Budget(JANUARY, "Auto", 100))
        sheets.afterReadBudget = {
            sheets.afterReadBudget = {}
            sheets.budget = sheets.budget.copy(rows = sheets.budget.rows.toMutableList().apply { add(2, listOf(BudgetCell("nota", "nota"))) })
        }
        sync()
        assertEquals(1.0, sheets.budgetCell("Auto", JANUARY).value)
        assertEquals("the row that took its place", "nota", sheets.budget.rows[2].first().value)
        assertEquals(1, sheets.budget.rows[2].size)
    }

    @Test
    fun B1_monthsOfTheMovements_areAdded_exceptFarAwayOnes() = test {
        fun inMonth(id: String, date: LocalDate) = movement(id).copy(date = date, month = YearMonth.from(date))
        sheets.add(inMonth("read", LocalDate.of(2026, 12, 30)), inMonth("mistyped", LocalDate.of(2062, 1, 5)))
        save(inMonth("waiting", LocalDate.of(2028, 1, 5)))
        sync()
        val changes = checkNotNull(sheets.lastBudget)
        assertEquals(listOf(YearMonth.of(2026, 12)), changes.earlier)
        assertEquals(listOf(YearMonth.of(2028, 1)), changes.later)
    }

    @Test
    fun B1_monthOfABudgetChangedInTheApp_isAdded() = test {
        database.budgets().save(Budget(YearMonth.of(2028, 1), "Auto", 100))
        sync()
        assertEquals(listOf(YearMonth.of(2028, 1)), checkNotNull(sheets.lastBudget).later)
    }

    @Test
    fun B7_zerosOfTheMonthsAddedBefore_areKnownRightAway() = test {
        val december = LocalDate.of(2026, 12, 30)
        sheets.add(movement("a").copy(date = december, month = YearMonth.from(december)))
        sync()
        assertEquals(0L, budget("Mascotas", YearMonth.from(december)))
    }

    @Test
    fun Y8_anotherAccountDuringASync_neverWritesOnTheOldSpreadsheet() = test {
        save(movement("a"))
        sheets.afterReadBudget = { runBlocking { database.session().save(Session("otra@example.com", "otra")) } }
        sync()
        assertEquals(0, sheets.writes)
        assertEquals(1, database.movements().pendingCount().first())
    }

    private suspend fun budget(category: String, month: YearMonth) =
        database.budgets().byKey(budgetKey(month, category))?.budget?.cents

    private suspend fun rules() = database.movements().rules().first().map { it.rule }.toSet()

    private fun test(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = runTest {
        database.session().save(SESSION)
        block()
    }

    private suspend fun sync() = synchronizer.sync()
    private suspend fun save(movement: com.ladelpueblo.organizada.domain.Movement) =
        database.movements().save(MovementRow(movement))
    private suspend fun local() = database.movements().since(LocalDate.of(2000, 1, 1)).first().map { it.movement }
    private suspend fun localIds() = local().map { it.id }.toSet()
    private suspend fun status() = database.sync().status().first()
}

private class FakeAccess : GoogleAccess {
    val asked = mutableListOf<String?>()
    val discarded = mutableListOf<String>()
    var authorize: () -> Authorization = { Authorization.Granted("token") }

    override suspend fun authorize(email: String?): Authorization {
        asked += email
        return authorize.invoke()
    }
    override suspend fun finishConsent(result: Intent?) = error("Not used")
    override suspend fun discardToken(token: String) { discarded += token }
    override suspend fun revoke(email: String) = error("Not used")
}

/** Keeps the movements as rows and applies the changes by position, like the real spreadsheet. */
private class FakeSheets : SheetTables {
    val header: MutableList<String> = movementsTab.columns.map { it.name }.toMutableList()
    val movements = mutableListOf<MutableMap<String, Any?>>()
    val rules = mutableListOf<MutableMap<String, Any?>>()
    var exists = true
    var acceptedToken: String? = null
    private val ruleHeader = rulesTab.columns.map { it.name }
    val statements = mutableListOf<MutableMap<String, Any?>>()
    private val statementHeader = statementsTab.columns.map { it.name }
    var writes = 0
    var afterWrite: suspend () -> Unit = {}
    var budget = budgetTab(defaultCategories, JANUARY).asRead()
    var lastBudget: BudgetChanges? = null

    fun budgetCell(category: String, month: YearMonth) =
        budget.cell(checkNotNull(budget.rowOf(category)), budget.months.getValue(month))

    fun type(category: String, month: YearMonth, value: Any) {
        budget = budget.with(checkNotNull(budget.rowOf(category)), budget.months.getValue(month), BudgetCell(value, value))
    }
    var afterRead: () -> Unit = {}
    var afterReadBudget: () -> Unit = {}

    fun add(vararg added: com.ladelpueblo.organizada.domain.Movement) = added.forEach { movements += it.toCells().toMutableMap() }
    fun ids() = movements.map { it["ID"] }
    fun row(id: String) = movements.first { it["ID"] == id }

    override suspend fun exists(token: String, spreadsheetId: String): Boolean {
        if (acceptedToken != null && token != acceptedToken) throw GoogleApiException(401)
        return exists
    }

    override suspend fun read(token: String, spreadsheetId: String, tabs: List<DataTab>): List<SheetTab> {
        val values = listOf(header.toList()) + movements.map { row -> header.map(row::get) }
        yield()
        return tabs.mapIndexed { index, tab ->
            when (tab.name) {
                "Movimientos" -> sheetTab(tab, index, values)
                "Reglas" -> sheetTab(tab, index, listOf(ruleHeader) + rules.map { row -> ruleHeader.map(row::get) })
                "Resúmenes" ->
                    sheetTab(tab, index, listOf(statementHeader) + statements.map { row -> statementHeader.map(row::get) })
                "Categorías" -> sheetTab(tab, index, initialValues(categoriesTab(defaultCategories)))
                else -> sheetTab(tab, index, initialValues(paymentMethodsTab(defaultPaymentMethods)))
            }
        }.also { afterRead() }
    }

    override suspend fun readBudget(token: String, spreadsheetId: String) = budget.also { afterReadBudget() }

    override suspend fun write(token: String, spreadsheetId: String, changes: List<TabChanges>, budget: BudgetChanges) {
        writes++
        lastBudget = budget
        // Adding columns is tested on its own.
        if (!budget.addsMonths) {
            budget.cells.forEach { (at, value) -> this.budget = this.budget.with(at.row, at.column, value.asRead()) }
        }
        changes.forEach {
            val target = when (it.tab.name) {
                "Reglas" -> rules
                "Resúmenes" -> statements
                else -> movements
            }
            apply(target, it.rows)
        }
        afterWrite()
    }

    private fun apply(target: MutableList<MutableMap<String, Any?>>, changes: List<RowChange>) {
        val rows = target.toList()
        changes.forEach { change ->
            when (change) {
                is RowChange.Update -> rows[change.index - 1].putAll(change.cells)
                is RowChange.Append -> target += change.cells.toMutableMap()
                is RowChange.Delete -> target.removeIf { it === rows[change.index - 1] }
            }
        }
    }

    private fun initialValues(tab: DataTab): List<List<Any?>> = listOf(tab.columns.map { it.name }) + tab.rows.map { row ->
        row.map { cell ->
            when (cell) {
                is CellValue.Text -> cell.value
                is CellValue.Number -> cell.value
                else -> ""
            }
        }
    }
}
