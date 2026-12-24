package com.ladelpueblo.organizada.ui.entry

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
import com.ladelpueblo.organizada.data.local.MovementRow
import com.ladelpueblo.organizada.data.local.RuleRow
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.normalize
import com.ladelpueblo.organizada.sync.SyncScheduler
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HISTORY_MONTHS = 12L

enum class SaveResult { SAVED, SAVED_AND_CLOSE, FAILED }

class EntryViewModel(
    private val database: LocalDatabase,
    private val scheduler: SyncScheduler,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val logFailure: (Exception) -> Unit = {},
) : ViewModel() {
    // Compose state and not a flow: a text field must see each letter at once.
    var form by mutableStateOf(EntryForm())
        private set

    /** Until the screen handles it. */
    var result by mutableStateOf<SaveResult?>(null)
        private set

    private var saving = false

    /** Null while loading. */
    val catalog: StateFlow<Catalog?> = combine(
        database.sync().categories(),
        database.sync().paymentMethods(),
        database.movements().rules(),
        database.movements().since(now().toLocalDate().minusMonths(HISTORY_MONTHS)),
    ) { categories, methods, rules, history ->
        Catalog(
            categories.map { it.category },
            methods.map { it.method },
            rules.map { it.rule },
            history.map { it.movement },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun open() {
        form = EntryForm()
        result = null
    }

    fun change(form: EntryForm) {
        if (!saving) this.form = form
    }

    fun resultHandled() {
        result = null
    }

    fun entry(catalog: Catalog) = Entry(form, catalog, now().toLocalDate())

    /** Saves [entry], which is what the screen was showing. */
    fun save(entry: Entry, addAnother: Boolean) {
        if (saving || !entry.canSave) return
        saving = true
        viewModelScope.launch {
            result = try {
                // Leaving the app right after the tap must not lose it.
                withContext(NonCancellable) {
                    val rules = rulesToSave(entry).map { RuleRow(it) }
                    database.movements().save(MovementRow(entry.toMovement(UUID.randomUUID().toString(), now())), rules)
                    scheduler.syncSoon()
                }
                form = if (addAnother) entry.form.next() else EntryForm()
                if (addAnother) SaveResult.SAVED else SaveResult.SAVED_AND_CLOSE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailure(e)
                SaveResult.FAILED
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
            rules[key] = offer.copy(rule = current).accept(checkNotNull(entry.category), entry.movementClass)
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
                    logFailure = { container.logFailure("Entry", it) },
                )
            }
        }
    }
}
