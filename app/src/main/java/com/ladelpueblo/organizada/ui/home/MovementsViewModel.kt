package com.ladelpueblo.organizada.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ladelpueblo.organizada.OrganizadaApp
import com.ladelpueblo.organizada.data.local.LocalDatabase
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementFilter
import com.ladelpueblo.organizada.domain.SearchableMovement
import com.ladelpueblo.organizada.domain.Total
import com.ladelpueblo.organizada.domain.totals
import java.text.Collator
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** What the user chose to see. */
data class Selection(
    val month: YearMonth,
    val filter: MovementFilter = MovementFilter(),
    val isSearching: Boolean = false,
    val isFiltering: Boolean = false,
) {
    // The filters in use stay in sight.
    fun closeSearch() =
        copy(filter = filter.copy(text = ""), isSearching = false, isFiltering = isFiltering || filter.hasChoices)

    fun clearFilters() = copy(filter = filter.withoutChoices(), isFiltering = false)
}

class MovementList(
    /** From the latest day to the earliest (M18). */
    val days: List<Pair<LocalDate, List<Movement>>>,
    val totals: List<Total>,
    val isFiltered: Boolean,
    /** The ones used in some movement, of any month. */
    val categories: List<String>,
    val paymentMethods: List<String>,
    /** Whether there are movements at all, listed or not. */
    val hasMovements: Boolean,
) {
    val count: Int = days.sumOf { (_, movements) -> movements.size }
}

class MovementsViewModel(database: LocalDatabase, today: LocalDate = LocalDate.now()) : ViewModel() {
    private var currentMonth = YearMonth.from(today)
    private val selected = MutableStateFlow(Selection(currentMonth))
    val selection: StateFlow<Selection> = selected.asStateFlow()

    /** Null while loading. */
    val list: StateFlow<MovementList?> = combine(
        database.movements().all().map { rows -> Candidates(rows.map { SearchableMovement(it.movement) }) },
        selected,
    ) { candidates, selection -> candidates.list(selection) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun select(change: (Selection) -> Selection) = selected.update(change)

    /** When a month starts with the app open, the list moves on with it, unless the user was looking at another. */
    fun dayChanged(today: LocalDate) {
        val month = YearMonth.from(today)
        selected.update { if (it.month == currentMonth) it.copy(month = month) else it }
        currentMonth = month
    }

    fun reset() {
        selected.value = Selection(currentMonth)
    }

    private class Candidates(private val all: List<SearchableMovement>) {
        private val categories = names { it.category.orEmpty() }
        private val paymentMethods = names { it.paymentMethod }.filter { it.isNotEmpty() }

        fun list(selection: Selection): MovementList {
            val listed = all.filter { selection.filter.accepts(it, selection.month) }.map { it.movement }
            return MovementList(
                days = listed.groupBy { it.date }.toList(),
                totals = totals(listed),
                isFiltered = selection.filter.hasText || selection.filter.hasChoices,
                categories = categories,
                paymentMethods = paymentMethods,
                hasMovements = all.isNotEmpty(),
            )
        }

        private fun names(name: (Movement) -> String): List<String> =
            all.map { name(it.movement) }.distinct().sortedWith(Collator.getInstance(Locale.forLanguageTag("es-AR")))
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { MovementsViewModel((checkNotNull(this[APPLICATION_KEY]) as OrganizadaApp).container.database) }
        }
    }
}
