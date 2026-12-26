package com.ladelpueblo.organizada.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ladelpueblo.organizada.R
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.ui.dateText
import com.ladelpueblo.organizada.ui.formatAmount
import java.time.LocalDate

internal fun LazyListScope.movementDays(
    days: List<Pair<LocalDate, List<Movement>>>,
    today: LocalDate,
    showsMerchant: Boolean = false,
    showsCategory: Boolean = true,
    onEdit: (Movement) -> Unit,
) = days.forEach { (date, ofThatDay) ->
    item(key = date.toString()) {
        Text(
            dateText(date, today),
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                .semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(ofThatDay, key = { it.id }) { MovementItem(it, showsMerchant, showsCategory) { onEdit(it) } }
}

@Composable
private fun MovementItem(
    movement: Movement,
    showsMerchant: Boolean,
    showsCategory: Boolean,
    onClick: () -> Unit,
) {
    val category = movement.category ?: stringResource(R.string.without_category)
    val title = movement.detail.ifBlank { movement.merchant }.ifBlank { category }
    val subtitle = listOf(
        if (showsMerchant) movement.merchant else "",
        if (showsCategory) category else "",
        movement.paymentMethod,
    ).filter { it.isNotBlank() && it != title }
    Column(Modifier.clickable(onClickLabel = stringResource(R.string.entry_edit_title), onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatAmount(movement),
                style = MaterialTheme.typography.bodyLarge,
                color = if (movement.type == MovementType.INCOME && movement.cents > 0) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    }
}
