package nl.agroqirax.top2000.ui.list

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.TimeFormat

/** The time until the Top 2000 starts, at the top of the list outside the broadcast. */
@Composable
internal fun CountdownCard(countdown: Countdown, modifier: Modifier = Modifier) {
    val target = countdown.target
    // Ticks every second on its own, on the second, so the rest of the screen needn't.
    val clock = LocalContext.current.container.clock
    var seconds by remember(target) { mutableLongStateOf(target - clock.now()) }
    LaunchedEffect(target) {
        while (true) {
            seconds = target - clock.now()
            delay(1_000 - System.currentTimeMillis() % 1_000)
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(
                if (countdown.year != null) stringResource(R.string.live_starts_in, countdown.year) else stringResource(R.string.live_next_broadcast),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                countdownText(seconds),
                // Tabular digits: the text doesn't jitter as the seconds change.
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
            Text(
                if (countdown.year != null) stringResource(R.string.live_starts_at, TimeFormat.dayTime(target)) else stringResource(R.string.live_next_broadcast_caption),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** "19 d 23:12:05", or "23:12:05" on the last day. */
@Composable
private fun countdownText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val clock = String.format(Locale.ROOT, "%02d:%02d:%02d", s % 86_400 / 3_600, s % 3_600 / 60, s % 60)
    val days = s / 86_400
    return if (days > 0) stringResource(R.string.countdown_days, days, clock) else clock
}
