package dev.spainclaro.tanoshi.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spainclaro.tanoshi.R
import dev.spainclaro.tanoshi.server.RunState
import dev.spainclaro.tanoshi.server.ServerSnapshot
import dev.spainclaro.tanoshi.ui.theme.TanoshiStatusColors
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Status readout: a small mono eyebrow, a large serif lifecycle word and a
 * three-column instrument strip. Flat card with a hairline, no glass or glow.
 */
@Composable
fun ServerStatusCard(
    snapshot: ServerSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(snapshot.startedAtMillis) {
        if (snapshot.state != RunState.RUNNING || snapshot.startedAtMillis == null) {
            return@LaunchedEffect
        }
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val uptimeText = if (snapshot.state == RunState.RUNNING && snapshot.startedAtMillis != null) {
        formatUptime((nowMillis - snapshot.startedAtMillis).coerceAtLeast(0L))
    } else {
        stringResource(R.string.status_value_none)
    }
    val statusColor = snapshot.state.statusColor()
    val pulseTransition = rememberInfiniteTransition(label = "serverPulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "serverPulseProgress",
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(statusColor, CircleShape),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = stringResource(R.string.status_eyebrow).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(6.dp))
                    if (snapshot.state == RunState.RUNNING || snapshot.state == RunState.STOPPED) {
                        StatusPulse(
                            running = snapshot.state == RunState.RUNNING,
                            color = statusColor,
                            contentDescription = snapshot.state.displayLabel(),
                            progress = pulseProgress,
                        )
                    } else {
                        Text(
                            text = snapshot.state.displayLabel(),
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.status_pid).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = snapshot.pid?.toString() ?: stringResource(R.string.status_value_none),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        color = colors.onSurface,
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusMetric(
                    label = stringResource(R.string.status_port),
                    value = snapshot.port.toString(),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .size(width = 1.dp, height = 34.dp)
                        .background(colors.outlineVariant),
                )
                StatusMetric(
                    label = stringResource(R.string.status_bind),
                    value = snapshot.bindAddress.ifBlank { stringResource(R.string.status_value_none) },
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .size(width = 1.dp, height = 34.dp)
                        .background(colors.outlineVariant),
                )
                StatusMetric(
                    label = stringResource(R.string.status_uptime),
                    value = uptimeText,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Heart-monitor style heartbeat trace without any monitor chrome.
 * Running: full trace with a bright sweep moving across it.
 * Stopped: a flat line.
 */
@Composable
private fun StatusPulse(
    running: Boolean,
    color: Color,
    contentDescription: String,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .size(width = 124.dp, height = 42.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val w = size.width
        val h = size.height
        val mid = h * 0.58f
        if (!running) {
            drawLine(
                color = color,
                start = Offset(0f, mid),
                end = Offset(w, mid),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            return@Canvas
        }

        val trace = Path().apply {
            moveTo(0f, mid)
            lineTo(w * 0.18f, mid)
            lineTo(w * 0.24f, h * 0.50f)
            lineTo(w * 0.30f, h * 0.72f)
            lineTo(w * 0.38f, h * 0.12f)
            lineTo(w * 0.46f, h * 0.90f)
            lineTo(w * 0.53f, mid)
            lineTo(w * 0.64f, mid)
            lineTo(w * 0.68f, h * 0.46f)
            lineTo(w * 0.73f, h * 0.68f)
            lineTo(w * 0.80f, mid)
            lineTo(w, mid)
        }
        val measure = PathMeasure()
        measure.setPath(trace, false)
        val length = measure.length.coerceAtLeast(1f)
        val dash = length * 0.30f
        val gap = length
        val phase = -progress * (dash + gap)

        drawPath(
            path = trace,
            color = color.copy(alpha = 0.25f),
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
        drawPath(
            path = trace,
            color = color,
            style = Stroke(
                width = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), phase),
            ),
        )
    }
}

@Composable
private fun StatusMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun RunState.displayLabel(): String = stringResource(
    when (this) {
        RunState.STOPPED -> R.string.status_stopped
        RunState.STARTING -> R.string.status_starting
        RunState.RUNNING -> R.string.status_running
        RunState.STOPPING -> R.string.status_stopping
        RunState.ERROR -> R.string.status_error
    },
)

internal fun RunState.statusColor(): Color = when (this) {
    RunState.STOPPED -> TanoshiStatusColors.Stopped
    RunState.STARTING -> TanoshiStatusColors.Starting
    RunState.RUNNING -> TanoshiStatusColors.Running
    RunState.STOPPING -> TanoshiStatusColors.Stopping
    RunState.ERROR -> TanoshiStatusColors.Error
}

private fun formatUptime(millis: Long): String {
    val totalSeconds = millis / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
        minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
        else -> String.format(Locale.US, "%ds", seconds)
    }
}
