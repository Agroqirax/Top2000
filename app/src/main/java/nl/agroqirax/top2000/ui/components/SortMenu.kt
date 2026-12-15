package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.prefs.ListSort

/**
 * The sort button of a list of songs: the order (ascending or descending) and the groups (per 100,
 * per broadcast hour), shared by all lists. A list that isn't of positions names them its own way
 * ([orderLabels]: ascending, descending; [groupLabels]: not by time, by time).
 */
@Composable
fun SortMenu(
    sort: ListSort,
    onSort: (ListSort) -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    orderLabels: Pair<Int, Int> = R.string.sort_ascending to R.string.sort_descending,
    groupLabels: Pair<Int, Int> = R.string.sort_group_position to R.string.sort_group_time,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        // Filled where it floats over a list rather than sitting in a top bar.
        if (filled) {
            FilledTonalIconButton(onClick = { open = true }) { AppIcon(R.drawable.ic_sort, stringResource(R.string.action_sort)) }
        } else {
            IconButton(onClick = { open = true }) { AppIcon(R.drawable.ic_sort, stringResource(R.string.action_sort)) }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val first = rememberSelectedFocus()
            @Composable
            fun option(label: String, chosen: Boolean, value: ListSort) = DropdownMenuItem(
                text = { Text(label, fontWeight = if (chosen) FontWeight.Bold else null) },
                onClick = { onSort(value); open = false },
                trailingIcon = { if (chosen) AppIcon(R.drawable.ic_check, null) },
            )
            MenuLabel(stringResource(R.string.sort_order))
            // One item that flips the order; the menu stays open so the new order shows.
            DropdownMenuItem(
                text = { Text(stringResource(if (sort.descending) orderLabels.second else orderLabels.first), fontWeight = FontWeight.Bold) },
                onClick = { onSort(sort.copy(descending = !sort.descending)) },
                trailingIcon = { AppIcon(if (sort.descending) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up, null) },
                modifier = Modifier.focusRequester(first),
            )
            HorizontalDivider()
            MenuLabel(stringResource(R.string.sort_group))
            option(stringResource(groupLabels.first), !sort.byTime, sort.copy(byTime = false))
            option(stringResource(groupLabels.second), sort.byTime, sort.copy(byTime = true))
        }
    }
}

@Composable
private fun MenuLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
