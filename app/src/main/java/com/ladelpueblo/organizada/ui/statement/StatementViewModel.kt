package com.ladelpueblo.organizada.ui.statement

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ladelpueblo.organizada.OrganizadaApp
import com.ladelpueblo.organizada.data.local.LocalDatabase
import com.ladelpueblo.organizada.data.local.RuleRow
import com.ladelpueblo.organizada.data.pdf.PickedFile
import com.ladelpueblo.organizada.data.pdf.StatementFile
import com.ladelpueblo.organizada.data.pdf.readPickedFile
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.statement.ImportContext
import com.ladelpueblo.organizada.domain.statement.Statement
import com.ladelpueblo.organizada.domain.statement.StatementImport
import com.ladelpueblo.organizada.sync.SyncScheduler
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ImportProblem { PROTECTED, NOT_SUPPORTED, UNREADABLE, NOT_A_PDF, CANNOT_OPEN }

sealed interface ImportState {
    data object Closed : ImportState
    data object Reading : ImportState
    data class Failed(val problem: ImportProblem) : ImportState
    class Preview(
        val statement: Statement,
        val cards: List<String>,
        /** Null until there is a card. */
        val import: StatementImport?,
    ) : ImportState
}

class StatementViewModel(
    private val database: LocalDatabase,
    private val scheduler: SyncScheduler,
    private val read: suspend (Uri) -> PickedFile,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val logFailure: (Exception) -> Unit = {},
) : ViewModel() {
    private sealed interface Step {
        data class Showing(val state: ImportState) : Step
        data class Checking(
            val statement: Statement,
            val fileName: String,
            /** Null for the one the statement seems to belong to (S14). */
            val card: String? = null,
            val answers: Map<String, Boolean> = emptyMap(),
        ) : Step
    }

    private class Known(val context: ImportContext, val methods: List<PaymentMethod>)

    private val step = MutableStateFlow<Step>(Step.Showing(ImportState.Closed))
    private var reading: Job? = null
    private var saving = false

    var saveFailed by mutableStateOf(false)
        private set

    private val known: Flow<Known> = combine(
        database.sync().categories(),
        database.sync().paymentMethods(),
        database.movements().rules(),
        database.movements().all(),
        database.movements().statements(),
    ) { categories, methods, rules, movements, statements ->
        Known(
            ImportContext(
                categories.map { it.category },
                rules.map { it.rule },
                movements.map { it.movement },
                statements.map { it.statement },
            ),
            methods.map { it.method },
        )
    }

    val state: StateFlow<ImportState> = combine(step, known) { step, known ->
        when (step) {
            is Step.Showing -> step.state
            is Step.Checking -> preview(step, known)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, ImportState.Closed)

    private fun preview(step: Step.Checking, known: Known): ImportState.Preview {
        val cards = known.methods.filter { it.active && it.kind == PaymentKind.CREDIT }.map { it.name }
        val card = step.card ?: step.statement.cardIn(known.methods)?.name
        val import = card?.let {
            StatementImport(step.statement, it, step.fileName, known.context, step.answers, now()) { UUID.randomUUID().toString() }
        }
        return ImportState.Preview(step.statement, cards, import)
    }

    fun open(uri: Uri) {
        reading?.cancel()
        saveFailed = false
        step.value = Step.Showing(ImportState.Reading)
        reading = viewModelScope.launch {
            step.value = try {
                val file = read(uri)
                when (val content = file.content) {
                    is StatementFile.Read -> Step.Checking(content.statement, file.name)
                    StatementFile.Protected -> failed(ImportProblem.PROTECTED)
                    StatementFile.NotSupported -> failed(ImportProblem.NOT_SUPPORTED)
                    StatementFile.Unreadable -> failed(ImportProblem.UNREADABLE)
                    StatementFile.NotAPdf -> failed(ImportProblem.NOT_A_PDF)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailure(e)
                failed(ImportProblem.CANNOT_OPEN)
            }
        }
    }

    private fun failed(problem: ImportProblem) = Step.Showing(ImportState.Failed(problem))

    fun close() {
        reading?.cancel()
        step.value = Step.Showing(ImportState.Closed)
    }

    fun chooseCard(name: String) = check { it.copy(card = name, answers = emptyMap()) }

    /** S18 */
    fun answer(manualId: String, isSame: Boolean) = check { it.copy(answers = it.answers + (manualId to isSame)) }

    private fun check(change: (Step.Checking) -> Step.Checking) {
        if (!saving) step.update { if (it is Step.Checking) change(it) else it }
    }

    /** Saves [import], which is what the screen was showing. */
    fun save(import: StatementImport) {
        if (saving || !import.canSave) return
        saving = true
        saveFailed = false
        viewModelScope.launch {
            try {
                // Leaving the app right after the tap must not lose it.
                withContext(NonCancellable) {
                    database.movements().save(import, rulesToSave(import))
                    scheduler.syncSoon()
                }
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailure(e)
                saveFailed = true
            } finally {
                saving = false
            }
        }
    }

    /** Read again, because a sync may have just brought changes to them from the spreadsheet. */
    private suspend fun rulesToSave(import: StatementImport): List<RuleRow> {
        val times = import.usedRules.groupingBy { it.key }.eachCount()
        val today: LocalDate = now().toLocalDate()
        return database.movements().rules().first().mapNotNull { row ->
            times[row.key]?.let { RuleRow(row.rule.usedOn(today, times = it)) }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as OrganizadaApp
                StatementViewModel(
                    app.container.database,
                    app.container.syncScheduler,
                    read = { readPickedFile(app, it, LocalDate.now()) },
                    logFailure = { app.container.logFailure("Import", it) },
                )
            }
        }
    }
}
