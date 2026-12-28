package nl.agroqirax.top2000.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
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
            // Just the year where the buttons beside it leave no room for more.
            val title = if (year == null) stringResource(R.string.app_name) else stringResource(R.string.list_title_year, year)
            FitText(title, year?.toString() ?: title, MaterialTheme.typography.titleLarge, Modifier.weight(1f, fill = false))
            AppIcon(R.drawable.ic_expand_more, stringResource(R.string.action_choose_edition))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val selected = rememberSelectedFocus()
            years.forEach { y ->
                DropdownMenuItem(
                    text = { Text(y.toString(), fontWeight = if (y == year) FontWeight.Bold else null) },
                    onClick = { onSelect(y); open = false },
                    modifier = if (y == year) Modifier.focusRequester(selected) else Modifier,
                )
            }
        }
    }
}

/**
 * For the chosen item of a menu: focused as the menu opens, so the remote starts there (and it's
 * scrolled into view). Otherwise focus went to the first item in view, and the menu remembers its
 * scroll: it opened a few years off from the one picked. Call inside the menu's content.
 */
@Composable
fun rememberSelectedFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(requester) {
        // A frame first: the menu's window has to be up to take focus.
        withFrameNanos { }
        requester.tryRequestFocus()
    }
    return requester
}

/** Focuses what this is on, if that's on screen (it throws when it isn't). */
fun FocusRequester.tryRequestFocus() {
    try {
        requestFocus()
    } catch (_: IllegalStateException) {
        // Gone, or not there yet: focus stays where it is.
    }
}
