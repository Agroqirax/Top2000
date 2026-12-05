package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import nl.agroqirax.top2000.R

/** Top-bar title that doubles as an edition picker. */
@Composable
fun YearPicker(year: Int?, years: List<Int>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(
                if (year == null) stringResource(R.string.app_name) else stringResource(R.string.list_title_year, year),
                style = MaterialTheme.typography.titleLarge,
            )
            AppIcon(R.drawable.ic_expand_more, stringResource(R.string.action_choose_edition))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            years.forEach { y ->
                DropdownMenuItem(
                    text = { Text(y.toString(), fontWeight = if (y == year) FontWeight.Bold else null) },
                    onClick = { onSelect(y); open = false },
                )
            }
        }
    }
}
