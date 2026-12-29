package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Movement
import java.time.LocalDate

/** What only the user can complete: movements, and rows of the spreadsheet with an invalid value (V1). */
@Composable
fun ReviewContent(
    /** Null while loading. */
    movements: List<Pair<LocalDate, List<Movement>>>?,
    invalidRows: List<String>,
    today: LocalDate,
    listState: LazyListState,
    modifier: Modifier,
    onEdit: (Movement) -> Unit,
    onOpenSpreadsheet: () -> Unit,
    onImport: () -> Unit,
    syncSection: @Composable () -> Unit,
) = LazyColumn(modifier.fillMaxSize(), listState) {
    item(key = "header") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            syncSection()
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.import_statement))
            }
            if (movements?.isEmpty() == true && invalidRows.isEmpty()) {
                Text(stringResource(R.string.review_empty), Modifier.padding(vertical = 16.dp))
            }
        }
    }
    movementDays(movements.orEmpty(), today, onEdit = onEdit)
    if (invalidRows.isNotEmpty()) {
        item(key = "spreadsheet") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.review_in_spreadsheet),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenSpreadsheet) { Text(stringResource(R.string.open_spreadsheet)) }
            }
        }
        items(invalidRows) { row ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(row, Modifier.padding(vertical = 12.dp))
                HorizontalDivider()
            }
        }
    }
}
