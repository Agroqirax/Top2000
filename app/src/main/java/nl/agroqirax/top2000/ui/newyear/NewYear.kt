package nl.agroqirax.top2000.ui.newyear

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.schedule.NewYear
import java.time.Instant
import nl.agroqirax.top2000.ui.components.tabular
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Fireworks go off this long after midnight; what's in the air then still finishes. */
private const val FIREWORKS_MS = 30_000L
private const val FIREWORKS_TAIL_MS = 3_000L

/**
 * The New Year moment at the end of the Top 2000 (see [NewYear]), or null the rest of the year. It
 * follows the broadcast as the listener hears it (see [nl.agroqirax.top2000.core.live.LiveDelay]).
 */
@Composable
fun rememberNewYearStage(): State<NewYear.Stage?> {
    val container = LocalContext.current.container
    val live by container.nowPlaying.liveEdition.collectAsStateWithLifecycle()
    val plays by container.nowPlaying.plays.collectAsStateWithLifecycle()
    val edition = live?.takeIf { NewYear.endsAtMidnight(it.schedule, it.edition.year) }
    // NPO's end of #1, once the miniplayer lists it: it may run a little late.
    val numberOneEnd = edition?.let { e -> plays.firstOrNull { e.resolver.positionOf(it) == 1 }?.end?.times(1000) }
    val test by container.nowPlaying.newYearTest.collectAsStateWithLifecycle()
    val editionYear = edition?.edition?.year
    return produceState<NewYear.Stage?>(null, editionYear, numberOneEnd, test) {
        // A try-out from the debug screen, or the real thing.
        val midnight = test ?: editionYear?.let(NewYear::midnightMillis)
        if (midnight == null) {
            value = null
            return@produceState
        }
        val year = Instant.ofEpochMilli(midnight).atZone(AMSTERDAM).year.let { if (test != null) it + 1 else it }
        val songEnd = numberOneEnd.takeIf { test == null }
        while (true) {
            val heard = container.clock.heardMillis()
            value = NewYear.stageAt(heard, midnight, year, songEnd)
            delay(NewYear.nextChangeMs(heard, midnight))
        }
    }
}

/** Android's "Remove animations": no countdown animation and no fireworks then, just text. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember { mutableStateOf(isReducedMotion(context)) }
    LifecycleResumeEffect(Unit) {
        reduced = isReducedMotion(context)
        onPauseOrDispose { }
    }
    return reduced
}

private fun isReducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * Takes the lyrics' place once #1 is over: the minutes to midnight, the last ten seconds, then
 * the new year. Sized to the space it gets, so it reads from across the room in living-room mode.
 */
@Composable
fun NewYearPanel(stage: NewYear.Stage, livingRoom: Boolean, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val label = if (livingRoom) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
    BoxWithConstraints(modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        // A share of the space, as text that ignores the font scale: it has to fit.
        fun size(ofHeight: Float, ofWidth: Float): TextUnit = with(density) { minOf(maxHeight * ofHeight, maxWidth * ofWidth).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (stage) {
                is NewYear.Stage.Waiting -> {
                    Text(
                        stringResource(R.string.new_year_countdown, stage.year),
                        style = label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Big(clock(stage.remainingMs), size(0.3f, 0.28f))
                }
                is NewYear.Stage.Final -> {
                    val fontSize = size(0.6f, 0.6f)
                    if (reduced) {
                        Big(stage.count.toString(), fontSize)
                    } else {
                        AnimatedContent(
                            targetState = stage.count,
                            // Grows into place; the old one fades out a little bigger. At most 1.15 times
                            // the size, which still fits: the number fills only 60% of the width.
                            transitionSpec = {
                                (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith
                                    (scaleOut(targetScale = 1.15f) + fadeOut()) using SizeTransform(clip = false)
                            },
                            // Centred: the outgoing 10 is wider than the 9 the box shrinks to, and would
                            // otherwise hang off its right edge (the default is TopStart).
                            contentAlignment = Alignment.Center,
                            label = "count",
                        ) { Big(it.toString(), fontSize) }
                    }
                }
                is NewYear.Stage.Celebrate -> {
                    Text(
                        stringResource(R.string.new_year_happy),
                        style = if (livingRoom) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Big(stage.year.toString(), size(0.4f, 0.32f), MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun Big(text: String, fontSize: TextUnit, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text,
        style = MaterialTheme.typography.displayLarge.tabular(),
        fontSize = fontSize,
        lineHeight = 1.1.em,
        fontWeight = FontWeight.Black,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

/** "2:41": minutes and seconds left, rounded up (it says 0:01 until midnight). */
private fun clock(remainingMs: Long): String {
    val s = (remainingMs + 999) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * Fireworks over the whole app for [FIREWORKS_MS] after midnight. They take no touches: the app
 * underneath works as usual. Not with reduced motion.
 */
@Composable
fun NewYearFireworks(modifier: Modifier = Modifier) {
    val stage by rememberNewYearStage()
    val since = (stage as? NewYear.Stage.Celebrate)?.sinceMs ?: return
    if (rememberReducedMotion() || since >= FIREWORKS_MS + FIREWORKS_TAIL_MS) return
    val palette = listOf(
        Color(0xFFFFC94A), Color(0xFFFF5A5F), Color(0xFFFFF4E0), Color(0xFF7FD4FF),
        MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
    )
    Fireworks(spawning = since < FIREWORKS_MS, palette = palette, modifier = modifier.fillMaxSize())
}

@Composable
private fun Fireworks(spawning: Boolean, palette: List<Color>, modifier: Modifier) {
    val sim = remember { FireworksSim(Random.Default) }
    var frame by remember { mutableLongStateOf(0L) }
    val spark = with(LocalDensity.current) { 2.dp.toPx() }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { t ->
                sim.step(((t - last) / 1e9f).coerceAtMost(0.05f))
                last = t
                frame = t
            }
        }
    }
    sim.spawning = spawning
    sim.palette = palette
    Canvas(modifier) {
        frame // redraw every frame
        sim.size(size.width, size.height)
        sim.draw(this, spark)
    }
}

private class FireworksSim(private val random: Random) {
    private class Rocket(var x: Float, var y: Float, val vy: Float, val burstAt: Float, val color: Color)

    private class Spark(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var px: Float, var py: Float, var life: Float, val maxLife: Float, val color: Color,
    )

    var spawning = true
    var palette: List<Color> = listOf(Color.White)
    private var w = 0f
    private var h = 0f
    private val rockets = ArrayList<Rocket>()
    private val sparks = ArrayList<Spark>()
    private var untilNext = 0.2f

    fun size(width: Float, height: Float) {
        w = width
        h = height
    }

    /** The scale of everything: bursts stay small next to the screen. */
    private val unit get() = min(w, h)

    fun step(dt: Float) {
        if (w == 0f) return
        if (spawning) {
            untilNext -= dt
            if (untilNext <= 0f) {
                launch()
                untilNext = 0.45f + random.nextFloat() * 0.8f
            }
        }
        val it = rockets.iterator()
        while (it.hasNext()) {
            val r = it.next()
            r.y += r.vy * dt
            if (r.y <= r.burstAt) {
                burst(r.x, r.y, r.color)
                it.remove()
            }
        }
        val gravity = unit * 0.28f
        val drag = 1f - 1.7f * dt
        val s = sparks.iterator()
        while (s.hasNext()) {
            val p = s.next()
            p.px = p.x
            p.py = p.y
            p.vx *= drag
            p.vy = p.vy * drag + gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt
            if (p.life <= 0f) s.remove()
        }
    }

    private fun launch() {
        val x = w * (0.12f + random.nextFloat() * 0.76f)
        val burstAt = h * (0.12f + random.nextFloat() * 0.38f)
        val flight = 0.8f + random.nextFloat() * 0.4f
        rockets += Rocket(x, h + unit * 0.02f, -(h - burstAt) / flight, burstAt, palette.random(random))
    }

    private fun burst(x: Float, y: Float, color: Color) {
        val count = 36 + random.nextInt(20)
        val speed = unit * (0.3f + random.nextFloat() * 0.12f)
        val second = palette.random(random)
        repeat(count) { i ->
            val angle = (i + random.nextFloat() * 0.5f) / count * 2 * Math.PI.toFloat()
            val v = speed * (0.75f + random.nextFloat() * 0.25f)
            val life = 1.1f + random.nextFloat() * 0.6f
            sparks += Spark(x, y, cos(angle) * v, sin(angle) * v, x, y, life, life, if (i % 4 == 0) second else color)
        }
    }

    fun draw(scope: DrawScope, spark: Float) = with(scope) {
        for (r in rockets) {
            drawLine(r.color.copy(alpha = 0.5f), Offset(r.x, r.y), Offset(r.x, r.y + unit * 0.05f), spark, StrokeCap.Round)
            drawCircle(r.color, spark * 1.2f, Offset(r.x, r.y))
        }
        for (p in sparks) {
            val alpha = (p.life / p.maxLife).coerceIn(0f, 1f).pow(1.3f)
            val c = p.color.copy(alpha = alpha)
            // A short streak: from a little way back along its path.
            val tail = Offset(p.x - (p.x - p.px) * 4f, p.y - (p.y - p.py) * 4f)
            drawLine(c, tail, Offset(p.x, p.y), spark, StrokeCap.Round)
        }
    }
}
