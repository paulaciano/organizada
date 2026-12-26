package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Labeled
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementFilter
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.ui.Choice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchBar(text: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    // Its own copy, because the field must see each letter at once.
    var typed by remember { mutableStateOf(text) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val change = { new: String ->
        typed = new
        onChange(new)
    }
    // Not when coming back from correcting one of the results.
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.search_close))
            }
        },
        title = {
            TextField(
                value = typed,
                onValueChange = change,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
            )
        },
        actions = {
            if (typed.isNotEmpty()) {
                IconButton(onClick = {
                    change("")
                    focus.requestFocus()
                }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_clear)) }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Filters(selection: Selection, list: MovementList?, onSelect: ((Selection) -> Selection) -> Unit) {
    val filter = selection.filter
    val withoutCategory = stringResource(R.string.without_category)
    val change = { edit: (MovementFilter) -> MovementFilter -> onSelect { it.copy(filter = edit(it.filter)) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterMenu(
            R.string.filter_category,
            list?.categories.orEmpty(),
            filter.category,
            { it.ifEmpty { withoutCategory } },
        ) { chosen -> change { it.copy(category = chosen) } }
        FilterMenu(R.string.filter_payment_method, list?.paymentMethods.orEmpty(), filter.paymentMethod, { it }) { chosen ->
            change { it.copy(paymentMethod = chosen) }
        }
        FilterMenu(R.string.filter_class, MovementClass.entries, filter.movementClass, Labeled::label) { chosen ->
            change { it.copy(movementClass = chosen) }
        }
        FilterMenu(R.string.filter_origin, Origin.entries, filter.origin, Labeled::label) { chosen ->
            change { it.copy(origin = chosen) }
        }
        FilterMenu(R.string.filter_status, MovementStatus.entries, filter.status, Labeled::label) { chosen ->
            change { it.copy(status = chosen) }
        }
        if (selection.isFiltering || filter.hasChoices) {
            TextButton(onClick = { onSelect { it.clearFilters() } }) { Text(stringResource(R.string.filter_clear)) }
        }
    }
}

@Composable
private fun <T : Any> FilterMenu(
    title: Int,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T?) -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    @Composable
    fun Option(text: String, value: T?) = DropdownMenuItem(
        text = { Text(text) },
        onClick = {
            open = false
            onSelect(value)
        },
    )
    val name = stringResource(title)
    Choice(selected?.let { stringResource(R.string.filter_chosen, name, label(it)) } ?: name, selected = selected != null, opensMenu = true) {
        focusManager.clearFocus()
        open = true
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        Option(stringResource(R.string.filter_any), null)
        options.forEach { Option(label(it), it) }
    }
}
