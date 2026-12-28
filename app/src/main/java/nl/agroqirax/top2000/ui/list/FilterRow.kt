package nl.agroqirax.top2000.ui.list

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.ui.components.AppIcon

/**
 * The filter chips, the same over the list and in the searches: favourites, on or off, and of the
 * others one at a time, which tapping it again lets go of. [firstEdition]: nothing can have
 * dropped out of that one. [leading]: what comes before them in the row.
 */
@Composable
fun FilterRow(
    filters: Filters,
    firstEdition: Boolean,
    onChange: (Filters) -> Unit,
    modifier: Modifier = Modifier,
    leading: LazyListScope.() -> Unit = {},
) {
    // Centred: a chip is drawn in the middle of its taller touch area, a divider isn't.
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        leading()
        item {
            Chip(
                filters.favorites,
                R.string.filter_favorites,
                if (filters.favorites) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
            ) { onChange(filters.copy(favorites = !filters.favorites)) }
        }
        items(ListFilter.entries.filter { it != ListFilter.DROPOUTS || !firstEdition }) { f ->
            Chip(filters.list == f, filterLabel(f), filterIcon(f)) { onChange(filters.copy(list = f.takeIf { it != filters.list })) }
        }
    }
}

/** "All": lit without any filters, and clears them all. */
@Composable
fun AllChip(filters: Filters, onChange: (Filters) -> Unit) {
    Chip(!filters.active, R.string.filter_all, R.drawable.ic_list) { onChange(Filters()) }
}

@Composable
private fun Chip(selected: Boolean, @StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { AppIcon(icon, null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
}

private fun filterIcon(f: ListFilter): Int = when (f) {
    ListFilter.NEW -> R.drawable.ic_new
    ListFilter.REENTRIES -> R.drawable.ic_replay
    ListFilter.RISERS -> R.drawable.ic_trending_up
    ListFilter.FALLERS -> R.drawable.ic_trending_down
    ListFilter.UNCHANGED -> R.drawable.ic_trending_flat
    ListFilter.DROPOUTS -> R.drawable.ic_dropped_out
}

private fun filterLabel(f: ListFilter): Int = when (f) {
    ListFilter.NEW -> R.string.filter_new
    ListFilter.REENTRIES -> R.string.filter_reentries
    ListFilter.RISERS -> R.string.filter_risers
    ListFilter.FALLERS -> R.string.filter_fallers
    ListFilter.UNCHANGED -> R.string.filter_unchanged
    ListFilter.DROPOUTS -> R.string.filter_dropouts
}
