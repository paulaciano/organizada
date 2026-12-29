package com.ladelpueblo.organizada.ui.entry

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ladelpueblo.organizada.OrganizadaApp
import com.ladelpueblo.organizada.data.local.LocalDatabase
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.RuleRow
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.normalize
import com.ladelpueblo.organizada.sync.SyncScheduler
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HISTORY_MONTHS = 12L
private const val DRAFT = "draft"

/** What to tell while the form stays open. */
enum class SaveResult { SAVED, FAILED }

class EntryViewModel(
    private val database: LocalDatabase,
    private val scheduler: SyncScheduler,
    savedState: SavedStateHandle,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val logFailure: (Exception) -> Unit = {},
) : ViewModel() {
    // Compose state and not a flow: a text field must see each letter at once.
    var form by mutableStateOf(EntryForm())
        private set

    var isOpen by mutableStateOf(false)
        private set

    /** The parts, while splitting the movement being corrected (M13). */
    var split by mutableStateOf<SplitForm?>(null)
        private set

    private var original by mutableStateOf<Movement?>(null)

    /** Until the screen handles it. */
    var result by mutableStateOf<SaveResult?>(null)
        private set

    private var saving = false

    init {
        savedState.get<Bundle>(DRAFT)?.getByteArray(DRAFT)?.let(Draft::from)?.let {
            original = it.original
            form = it.form
            split = it.split
            isOpen = true
        }
        savedState.setSavedStateProvider(DRAFT) {
            Bundle().apply { if (isOpen) putByteArray(DRAFT, Draft(form, original, split).toBytes()) }
        }
    }

    /** Null while loading. */
    val catalog: StateFlow<Catalog?> = combine(
        database.sync().categories(),
        database.sync().paymentMethods(),
        database.movements().rules(),
        database.movements().since(now().toLocalDate().minusMonths(HISTORY_MONTHS)),
        database.movements().uncategorized(),
    ) { categories, methods, rules, history, uncategorized ->
        Catalog(
            categories.map { it.category },
            methods.map { it.method },
            rules.map { it.rule },
            history.map { it.movement },
            uncategorized.map { it.movement },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** With a [movement], to correct it. */
    fun open(movement: Movement? = null) {
        original = movement
        form = movement?.toForm() ?: EntryForm()
        split = null
        result = null
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    fun change(form: EntryForm) {
        if (!saving) this.form = form
    }

    /** Null goes back to the correction, as it was left. */
    fun changeSplit(split: SplitForm?) {
        if (!saving) this.split = split
    }

    fun resultHandled() {
        result = null
    }

    fun entry(catalog: Catalog) = Entry(form, catalog, now().toLocalDate(), original)

    /** Saves [entry], which is what the screen was showing. */
    fun save(entry: Entry, addAnother: Boolean) {
        // A second tap may come after the first one was saved and before the screen shows it.
        if (!entry.canSave || !isOpen || entry.form != form) return
        write {
            val rules = rulesToSave(entry).map { RuleRow(it) }
            database.movements().save(
                MovementRow(entry.toMovement(UUID.randomUUID().toString(), now())),
                rules,
                entry.alsoCompleted.associateWith { entry.complete(it, now()) },
            )
            if (addAnother) {
                form = entry.form.next()
                result = SaveResult.SAVED
            } else {
                close()
            }
        }
    }

    /** No rule is used, created or changed: the parts say nothing about the merchant as a whole (M12). */
    fun save(split: Split) {
        if (!split.canSave || !isOpen || split.form != this.split) return
        write {
            val parts = split.toMovements({ UUID.randomUUID().toString() }, now())
            database.movements().save(parts.map(::MovementRow))
            close()
        }
    }

    /** The movement being corrected. The screen has already asked (M11). */
    fun delete() {
        val id = original?.id ?: return
        write {
            database.movements().delete(id)
            close()
        }
    }

    private fun write(block: suspend () -> Unit) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                // Leaving the app right after the tap must not lose it.
                withContext(NonCancellable) {
                    block()
                    scheduler.syncSoon()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailure(e)
                result = SaveResult.FAILED
            } finally {
                saving = false
            }
        }
    }

    /** Read again, because a sync may have just brought changes to them from the spreadsheet. */
    private suspend fun rulesToSave(entry: Entry): List<Rule> {
        val rules = mutableMapOf<String, Rule>()
        entry.usedRule?.let { used ->
            saved(used.key)?.let { rules[used.key] = it.usedOn(now().toLocalDate()) }
        }
        val offer = entry.offer
        if (offer != null && entry.remembers) {
            val key = offer.rule?.key ?: normalize(offer.text)
            val current = rules[key] ?: saved(key) ?: offer.rule
            rules[key] = offer.copy(rule = current).accept(checkNotNull(entry.category), entry.classToRemember)
        }
        return rules.values.toList()
    }

    private suspend fun saved(key: String) = database.movements().ruleByKey(key)?.rule

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (checkNotNull(this[APPLICATION_KEY]) as OrganizadaApp).container
                EntryViewModel(
                    container.database,
                    container.syncScheduler,
                    createSavedStateHandle(),
                    logFailure = { container.logFailure("Entry", it) },
                )
            }
        }
    }
}
