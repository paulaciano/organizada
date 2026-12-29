package com.ladelpueblo.organizada.ui.entry

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField as MaterialTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.ui.Choice
import com.ladelpueblo.organizada.ui.ConfirmDialog
import com.ladelpueblo.organizada.ui.dateText
import com.ladelpueblo.organizada.ui.symbol
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.launch

private val SHORT_SCREEN = 480.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(
    entry: Entry,
    result: SaveResult?,
    onChange: (EntryForm) -> Unit,
    onSave: (addAnother: Boolean) -> Unit,
    onSplit: () -> Unit,
    onDelete: () -> Unit,
    onResultHandled: () -> Unit,
    onClose: () -> Unit,
) {
    val form = entry.form
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage = { text: String ->
        messages.currentSnackbarData?.dismiss()
        scope.launch { messages.showSnackbar(text) }
        Unit
    }
    val isShort = isShortScreen()
    val amountFocus = remember { FocusRequester() }
    val detailFocus = remember { FocusRequester() }
    var discarding by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var confirmingSplitDate by rememberSaveable { mutableStateOf(false) }
    // Whether to add another afterwards, while asking about the date.
    var confirmingDate by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val save = { addAnother: Boolean -> if (entry.hasUnlikelyDate) confirmingDate = addAnother else onSave(addAnother) }
    val isNew = entry.original == null
    val close = { if (entry.hasChanges) discarding = true else onClose() }
    BackHandler(onBack = close)

    val saved = stringResource(R.string.entry_saved)
    val failed = stringResource(R.string.entry_failed)
    // Not when the phone is turned halfway through.
    LaunchedEffect(Unit) { if (isNew && form.isBlank) amountFocus.requestFocus() }
    LaunchedEffect(result) {
        when (result) {
            null -> return@LaunchedEffect
            SaveResult.SAVED -> {
                amountFocus.requestFocus()
                showMessage(saved)
            }
            SaveResult.FAILED -> showMessage(failed)
        }
        onResultHandled()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (isNew) R.string.entry_title else R.string.entry_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.entry_close))
                    }
                },
                actions = {
                    if (!isNew) TextButton(onClick = { deleting = true }) { Text(stringResource(R.string.entry_delete)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            if (!isShort) {
                SaveButtons(
                    entry,
                    save,
                    Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TypeSelector(form.type) { onChange(form.withType(it)) }
            AmountField(form, amountFocus, next = detailFocus, onChange)
            SuggestedTextField(entry, TextField.DETAIL, onChange, Modifier.focusRequester(detailFocus))
            SuggestedTextField(entry, TextField.MERCHANT, onChange)
            CategorySection(entry, onChange)
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaymentMethodField(entry, onChange, Modifier.weight(1f).fillMaxHeight())
                DateField(entry, onChange, Modifier.weight(1f).fillMaxHeight())
            }
            ClassAndCurrency(entry, onChange)
            RememberCheckbox(entry, onChange)
            if (entry.canSplit) {
                TextButton(onClick = { if (entry.hasUnlikelyDate) confirmingSplitDate = true else onSplit() }) {
                    Text(stringResource(R.string.split_open))
                }
            }
            if (isShort) SaveButtons(entry, save)
        }
    }

    if (discarding) {
        ConfirmDialog(
            question = stringResource(if (isNew) R.string.entry_discard_question else R.string.entry_discard_changes_question),
            confirm = stringResource(R.string.entry_discard),
            dismiss = stringResource(if (isNew) R.string.entry_keep_editing else R.string.entry_keep_correcting),
            onDismiss = { discarding = false },
            onConfirm = onClose,
        )
    }
    confirmingDate?.let { addAnother ->
        DateQuestion(entry, R.string.entry_save, onDismiss = { confirmingDate = null }) { onSave(addAnother) }
    }
    if (confirmingSplitDate) {
        DateQuestion(entry, R.string.split_continue, onDismiss = { confirmingSplitDate = false }, onConfirm = onSplit)
    }
    if (deleting) {
        ConfirmDialog(
            question = stringResource(R.string.entry_delete_question),
            warning = stringResource(R.string.entry_delete_warning),
            confirm = stringResource(R.string.entry_delete),
            onDismiss = { deleting = false },
            onConfirm = onDelete,
        )
    }
}

/** Lying down, the keyboard leaves room for little more than the field being typed. */
@Composable
fun isShortScreen(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_SCREEN

/** M17 */
@Composable
private fun DateQuestion(entry: Entry, @StringRes confirm: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) = ConfirmDialog(
    question = stringResource(R.string.entry_date_question),
    warning = stringResource(R.string.entry_date_warning, dateText(entry.date, entry.today)),
    confirm = stringResource(confirm),
    dismiss = stringResource(R.string.entry_date_review),
    onDismiss = onDismiss,
    onConfirm = onConfirm,
)

@Composable
private fun SaveButtons(entry: Entry, onSave: (addAnother: Boolean) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (entry.original == null) {
            OutlinedButton(onClick = { onSave(true) }, enabled = entry.canSave, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.entry_save_and_add))
            }
        }
        Button(onClick = { onSave(false) }, enabled = entry.canSave, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.entry_save))
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypeSelector(selected: MovementType, onSelect: (MovementType) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        MovementType.entries.forEachIndexed { index, type ->
            SegmentedButton(
                selected = type == selected,
                onClick = { onSelect(type) },
                shape = SegmentedButtonDefaults.itemShape(index, MovementType.entries.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                icon = {},
            ) { Text(type.label) }
        }
    }
}

@Composable
private fun AmountField(
    form: EntryForm,
    focus: FocusRequester,
    next: FocusRequester,
    onChange: (EntryForm) -> Unit,
) = Column {
    val description = stringResource(R.string.entry_amount)
    val refund = stringResource(R.string.entry_refund)
    val symbol = symbol(form.currency) + " "
    val style = MaterialTheme.typography.displaySmall
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MaterialTextField(
            value = form.amount.digits,
            onValueChange = { onChange(form.copy(amount = form.amount.typed(it))) },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                // Without this, "next" on the keyboard would stop at the refund button.
                .focusProperties { this.next = next }
                .semantics { contentDescription = description },
            textStyle = style,
            prefix = { Text(if (form.amount.negative) "−$symbol" else symbol, style = style) },
            placeholder = { Text("0", style = style) },
            visualTransformation = ThousandsTransformation,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
        )
        OutlinedIconToggleButton(
            checked = form.amount.negative,
            onCheckedChange = { onChange(form.copy(amount = form.amount.flipped())) },
            modifier = Modifier.size(48.dp).semantics { contentDescription = refund },
        ) { Text("+/−") }
    }
    if (form.amount.negative) SecondaryText(stringResource(R.string.entry_refund_hint))
}

@Composable
private fun SuggestedTextField(
    entry: Entry,
    field: TextField,
    onChange: (EntryForm) -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = entry.form
    val isDetail = field == TextField.DETAIL
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Column {
        OutlinedTextField(
            value = if (isDetail) form.detail else form.merchant,
            onValueChange = { onChange(if (isDetail) form.withDetail(it) else form.withMerchant(it)) },
            modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            label = { Text(stringResource(if (isDetail) R.string.entry_detail else R.string.entry_merchant)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = if (isDetail) ImeAction.Next else ImeAction.Done,
            ),
            singleLine = true,
        )
        val suggestions = if (focused) entry.suggestions(field) else emptyList()
        if (suggestions.isNotEmpty()) {
            ElevatedCard(Modifier.fillMaxWidth()) {
                suggestions.forEachIndexed { index, suggestion ->
                    if (index > 0) HorizontalDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onChange(form.choose(field, suggestion))
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(suggestion.text)
                        suggestion.category?.let { SecondaryText(it) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(entry: Entry, onChange: (EntryForm) -> Unit) = Column {
    var showingAll by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val all = entry.categories
    SecondaryText(stringResource(R.string.entry_category))
    if (all.isEmpty()) Text(stringResource(R.string.entry_no_categories))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        entry.visibleCategories.forEach { name ->
            Choice(name, selected = name == entry.category) {
                focusManager.clearFocus()
                onChange(entry.form.withCategory(name))
            }
        }
        if (all.size > entry.visibleCategories.size) {
            TextButton(onClick = {
                focusManager.clearFocus()
                showingAll = true
            }) { Text(stringResource(R.string.entry_all_categories)) }
        }
    }
    if (showingAll) {
        AllCategories(entry, onDismiss = { showingAll = false }) {
            showingAll = false
            onChange(entry.form.withCategory(it))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AllCategories(entry: Entry, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entry.categories.groupBy { it.group }.forEach { (group, categories) ->
                Text(
                    group.label,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach {
                        Choice(it.name, selected = it.name == entry.category) { onSelect(it.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentMethodField(entry: Entry, onChange: (EntryForm) -> Unit, modifier: Modifier) = Box(modifier) {
    var open by remember { mutableStateOf(false) }
    PickerField(stringResource(R.string.entry_payment_method), entry.paymentMethod.orEmpty()) { open = true }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        entry.paymentMethods.forEach { name ->
            DropdownMenuItem(
                text = { Text(name) },
                onClick = {
                    open = false
                    onChange(entry.form.copy(paymentMethod = name))
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(entry: Entry, onChange: (EntryForm) -> Unit, modifier: Modifier) = Box(modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(stringResource(R.string.entry_date), dateText(entry.date, entry.today)) { open = true }
    if (open) {
        // The picker works with midnight in UTC, whatever the phone's time zone.
        val picker = rememberDatePickerState(entry.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    picker.selectedDateMillis?.let {
                        onChange(entry.form.copy(date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()))
                    }
                }) { Text(stringResource(R.string.accept)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(picker) }
    }
}

@Composable
fun PickerField(label: String, value: String, onClick: () -> Unit) {
    val focusManager = LocalFocusManager.current
    OutlinedCard(
        onClick = {
            focusManager.clearFocus()
            onClick()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            SecondaryText(label)
            Text(value)
        }
    }
}

@Composable
private fun ClassAndCurrency(entry: Entry, onChange: (EntryForm) -> Unit) = Column {
    var open by rememberSaveable { mutableStateOf(false) }
    val form = entry.form
    Row(verticalAlignment = Alignment.CenterVertically) {
        SecondaryText("${entry.movementClass.label} · ${currencyName(form.currency)}", Modifier.weight(1f))
        TextButton(onClick = { open = !open }) {
            Text(stringResource(if (open) R.string.entry_hide_more else R.string.entry_more))
        }
    }
    if (open) {
        ChipRow(MovementClass.entries, entry.movementClass, { it.label }) { onChange(form.withClass(it)) }
        ChipRow(Currency.entries, form.currency, { currencyName(it) }) { onChange(form.copy(currency = it)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach {
            Choice(label(it), selected = it == selected) { onSelect(it) }
        }
    }

@Composable
private fun RememberCheckbox(entry: Entry, onChange: (EntryForm) -> Unit) {
    val offer = entry.offer ?: return
    val text = offer.rule?.let { stringResource(R.string.entry_change_rule, it.pattern) }
        ?: stringResource(R.string.entry_remember, offer.text)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .toggleable(entry.remembers, role = Role.Checkbox) { onChange(entry.form.copy(remember = it)) }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = entry.remembers, onCheckedChange = null)
            Column {
                Text(text)
                val others = entry.alsoCompleted.size
                if (others > 0) SecondaryText(pluralStringResource(R.plurals.entry_also_completes, others, others))
            }
        }
    }
}

@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier = modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun currencyName(currency: Currency) =
    stringResource(if (currency == Currency.USD) R.string.currency_usd else R.string.currency_ars)
