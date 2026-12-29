package com.ladelpueblo.organizada.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.ui.ConfirmDialog
import com.ladelpueblo.organizada.ui.dateText
import com.ladelpueblo.organizada.ui.formatMoney
import com.ladelpueblo.organizada.ui.symbol
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitScreen(
    split: Split,
    result: SaveResult?,
    onChange: (SplitForm) -> Unit,
    onSave: () -> Unit,
    onResultHandled: () -> Unit,
    onClose: () -> Unit,
) {
    val form = split.form
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var discarding by rememberSaveable { mutableStateOf(false) }
    val close = { if (split.hasChanges) discarding = true else onClose() }
    BackHandler(onBack = close)
    val isShort = isShortScreen()

    val failed = stringResource(R.string.entry_failed)
    LaunchedEffect(result) {
        if (result == SaveResult.FAILED) scope.launch { messages.showSnackbar(failed) }
        if (result != null) onResultHandled()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.split_title)) },
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.entry_close))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            if (!isShort) {
                Footer(split, close, onSave, Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp))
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
            Total(split.entry)
            form.parts.forEachIndexed { index, part ->
                Part(
                    split,
                    part,
                    onChange = { onChange(form.change(index, it)) },
                    onRemove = if (form.canRemove) ({ onChange(form.remove(index)) }) else null,
                )
            }
            TextButton(onClick = { onChange(form.add()) }) { Text(stringResource(R.string.split_add)) }
            if (isShort) Footer(split, close, onSave)
        }
    }

    if (discarding) {
        ConfirmDialog(
            question = stringResource(R.string.split_discard_question),
            confirm = stringResource(R.string.entry_discard),
            dismiss = stringResource(R.string.split_keep),
            onDismiss = { discarding = false },
            onConfirm = onClose,
        )
    }
}

@Composable
private fun Total(entry: Entry) = Column {
    val merchant = entry.form.merchant.ifBlank { null }
    SecondaryText(listOfNotNull(merchant, entry.paymentMethod, dateText(entry.date, entry.today)).joinToString(" · "))
    Text(
        formatMoney(entry.form.amount.cents, entry.form.currency),
        style = MaterialTheme.typography.headlineMedium,
    )
}

@Composable
private fun Part(split: Split, part: SplitPart, onChange: (SplitPart) -> Unit, onRemove: (() -> Unit)?) =
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PartCategory(split, part, onChange, Modifier.weight(1f).fillMaxHeight())
                PartAmount(split, part, onChange, Modifier.weight(1f))
            }
            OutlinedTextField(
                value = part.detail,
                onValueChange = { onChange(part.withDetail(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.entry_detail)) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                singleLine = true,
            )
            if (onRemove != null) {
                TextButton(onClick = onRemove, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.split_remove))
                }
            }
        }
    }

@Composable
private fun PartCategory(split: Split, part: SplitPart, onChange: (SplitPart) -> Unit, modifier: Modifier) = Box(modifier) {
    var open by remember { mutableStateOf(false) }
    PickerField(
        stringResource(R.string.entry_category),
        part.category ?: stringResource(R.string.split_choose_category),
    ) { open = true }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        split.entry.categories.forEach { category ->
            DropdownMenuItem(
                text = { Text(category.name) },
                onClick = {
                    open = false
                    onChange(part.copy(category = category.name))
                },
            )
        }
    }
}

@Composable
private fun PartAmount(split: Split, part: SplitPart, onChange: (SplitPart) -> Unit, modifier: Modifier) {
    val entryForm = split.entry.form
    val symbol = symbol(entryForm.currency) + " "
    OutlinedTextField(
        value = part.amount.digits,
        onValueChange = { onChange(split.amountTyped(part, it)) },
        modifier = modifier,
        label = { Text(stringResource(R.string.entry_amount)) },
        prefix = { Text(if (entryForm.amount.negative) "−$symbol" else symbol) },
        visualTransformation = ThousandsTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        singleLine = true,
    )
}

/** What is left to share out stays in sight while typing the amounts. */
@Composable
private fun Footer(split: Split, onCancel: () -> Unit, onSave: () -> Unit, modifier: Modifier = Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Progress(split)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
            Button(onClick = onSave, enabled = split.canSave, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.entry_save))
            }
        }
    }

@Composable
private fun Progress(split: Split) {
    val money = formatMoney(abs(split.missing), split.entry.form.currency)
    Text(
        when {
            split.missing > 0 -> stringResource(R.string.split_missing, money)
            split.missing < 0 -> stringResource(R.string.split_exceeded, money)
            !split.isComplete -> stringResource(R.string.split_incomplete)
            else -> stringResource(R.string.split_matches)
        },
        color = if (split.missing < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}
